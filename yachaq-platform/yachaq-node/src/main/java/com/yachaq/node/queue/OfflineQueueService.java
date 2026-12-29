package com.yachaq.node.queue;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Offline Queue Service for queuing operations to survive restarts.
 * Provides contract/plan queuing, P2P transfer resumability, and automatic processing.
 *
 * Security: Queue entries are encrypted at rest with AES-256-GCM.
 * The encryption key must be supplied (or set in YACHAQ_QUEUE_KEY).
 * There is no generated or default key.
 *
 * Performance: Queue operations are O(1) for enqueue, O(n) for processing.
 *
 * Validates: Requirements 360.1, 360.2, 360.3
 */
public class OfflineQueueService {

    private static final ObjectMapper MAPPER = new ObjectMapper().registerModule(new JavaTimeModule());
    private static final String ENCRYPTION_ALGORITHM = "AES/GCM/NoPadding";
    private static final int GCM_TAG_LENGTH = 128;
    private static final int GCM_IV_LENGTH = 12;

    private final Path queueDirectory;
    private final SecretKey encryptionKey;
    private final Map<OperationType, OperationHandler> handlers;
    private final SecureRandom secureRandom = new SecureRandom();
    private final ConcurrentLinkedQueue<QueueEntry> memoryQueue = new ConcurrentLinkedQueue<>();
    private final Map<String, QueueEntry> entryIndex = new ConcurrentHashMap<>();
    private final AtomicBoolean isOnline = new AtomicBoolean(false);
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();

    // Configuration
    private static final int MAX_RETRY_ATTEMPTS = 3;
    private static final long RETRY_DELAY_MS = 5000;
    private static final String QUEUE_FILE = "offline_queue.dat";

    public OfflineQueueService(Path queueDirectory) {
        this(queueDirectory, loadKeyFromEnvironment(), Map.of());
    }

    public OfflineQueueService(Path queueDirectory, SecretKey encryptionKey) {
        this(queueDirectory, encryptionKey, Map.of());
    }

    public OfflineQueueService(Path queueDirectory,
                               SecretKey encryptionKey,
                               Map<OperationType, OperationHandler> handlers) {
        if (queueDirectory == null) {
            throw new IllegalArgumentException("Queue directory is required");
        }
        if (encryptionKey == null) {
            throw new IllegalArgumentException("Queue encryption key is required");
        }
        this.queueDirectory = queueDirectory;
        this.encryptionKey = encryptionKey;
        this.handlers = handlers != null ? Map.copyOf(handlers) : Map.of();
        loadPersistedQueue();
        startProcessingScheduler();
    }

    private static SecretKey loadKeyFromEnvironment() {
        String encoded = System.getenv("YACHAQ_QUEUE_KEY");
        if (encoded == null || encoded.isBlank()) {
            throw new IllegalStateException(
                    "YACHAQ_QUEUE_KEY is required (base64-encoded 32-byte AES key)");
        }
        return decodeKey(encoded);
    }

    public static SecretKey decodeKey(String base64Key) {
        try {
            byte[] keyBytes = Base64.getDecoder().decode(base64Key.trim());
            if (keyBytes.length != 32) {
                throw new IllegalArgumentException("Queue key must be 32 bytes");
            }
            return new SecretKeySpec(keyBytes, "AES");
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("YACHAQ_QUEUE_KEY must be base64 of 32 bytes", e);
        }
    }

    // ==================== Task 108.1: Contract/Plan Queue ====================

    /**
     * Enqueues an operation to survive restarts.
     * Requirement 360.1: Queue operations to survive restarts.
     */
    public EnqueueResult enqueue(QueueOperation operation) {
        Objects.requireNonNull(operation, "Operation cannot be null");

        String entryId = UUID.randomUUID().toString();
        QueueEntry entry = new QueueEntry(
                entryId,
                operation.type(),
                operation.payload(),
                operation.priority(),
                QueueEntryStatus.PENDING,
                0,
                Instant.now(),
                null,
                null
        );

        memoryQueue.add(entry);
        entryIndex.put(entryId, entry);
        persistQueue();

        return new EnqueueResult(true, entryId, "Operation queued successfully");
    }

    /**
     * Gets queue status.
     */
    public QueueStatus getQueueStatus() {
        int pending = 0, processing = 0, failed = 0, completed = 0;

        for (QueueEntry entry : entryIndex.values()) {
            switch (entry.status()) {
                case PENDING -> pending++;
                case PROCESSING -> processing++;
                case FAILED -> failed++;
                case COMPLETED -> completed++;
            }
        }

        return new QueueStatus(
                memoryQueue.size(),
                pending,
                processing,
                failed,
                completed,
                isOnline.get()
        );
    }

    /**
     * Gets a specific queue entry.
     */
    public Optional<QueueEntry> getEntry(String entryId) {
        return Optional.ofNullable(entryIndex.get(entryId));
    }

    // ==================== Task 108.2: P2P Transfer Resumability ====================

    /**
     * Enqueues a P2P transfer with resumability support.
     * Requirement 360.2: Support resume for poor networks.
     */
    public EnqueueResult enqueueTransfer(TransferOperation transfer) {
        Objects.requireNonNull(transfer, "Transfer cannot be null");

        String entryId = UUID.randomUUID().toString();

        // Create transfer-specific payload with chunk tracking
        Map<String, Object> payload = new HashMap<>();
        payload.put("capsuleId", transfer.capsuleId());
        payload.put("targetEndpoint", transfer.targetEndpoint());
        payload.put("totalChunks", transfer.totalChunks());
        payload.put("completedChunks", transfer.completedChunks());
        payload.put("chunkHashes", transfer.chunkHashes());
        payload.put("resumeToken", transfer.resumeToken());

        QueueEntry entry = new QueueEntry(
                entryId,
                OperationType.P2P_TRANSFER,
                payload,
                Priority.HIGH,
                QueueEntryStatus.PENDING,
                0,
                Instant.now(),
                null,
                null
        );

        memoryQueue.add(entry);
        entryIndex.put(entryId, entry);
        persistQueue();

        return new EnqueueResult(true, entryId, "Transfer queued with resumability");
    }

    /**
     * Updates transfer progress.
     */
    public UpdateResult updateTransferProgress(String entryId, int completedChunks, String resumeToken) {
        QueueEntry entry = entryIndex.get(entryId);
        if (entry == null) {
            return new UpdateResult(false, "Entry not found");
        }

        if (entry.type() != OperationType.P2P_TRANSFER) {
            return new UpdateResult(false, "Entry is not a transfer");
        }

        @SuppressWarnings("unchecked")
        Map<String, Object> payload = new HashMap<>((Map<String, Object>) entry.payload());
        payload.put("completedChunks", completedChunks);
        payload.put("resumeToken", resumeToken);

        QueueEntry updated = new QueueEntry(
                entry.id(),
                entry.type(),
                payload,
                entry.priority(),
                entry.status(),
                entry.retryCount(),
                entry.createdAt(),
                Instant.now(),
                entry.error()
        );

        entryIndex.put(entryId, updated);
        persistQueue();

        return new UpdateResult(true, "Progress updated");
    }

    // ==================== Task 108.3: Automatic Processing ====================

    /**
     * Sets online status and triggers processing.
     * Requirement 360.3: Process queued operations on reconnect.
     */
    public void setOnline(boolean online) {
        boolean wasOffline = !isOnline.getAndSet(online);
        if (online && wasOffline) {
            processQueue();
        }
    }

    /**
     * Processes queued operations.
     */
    public ProcessingResult processQueue() {
        if (!isOnline.get()) {
            return new ProcessingResult(0, 0, "Offline - processing deferred");
        }

        int processed = 0;
        int failed = 0;

        List<QueueEntry> toProcess = new ArrayList<>();
        QueueEntry entry;
        while ((entry = memoryQueue.poll()) != null) {
            toProcess.add(entry);
        }

        // Sort by priority
        toProcess.sort(Comparator.comparing(QueueEntry::priority));

        for (QueueEntry e : toProcess) {
            if (e.status() == QueueEntryStatus.COMPLETED) {
                continue;
            }

            try {
                // Mark as processing
                QueueEntry processing = updateStatus(e, QueueEntryStatus.PROCESSING);
                entryIndex.put(e.id(), processing);

                // Process based on type
                boolean success = processEntry(processing);

                if (success) {
                    QueueEntry completed = updateStatus(processing, QueueEntryStatus.COMPLETED);
                    entryIndex.put(e.id(), completed);
                    processed++;
                } else {
                    handleFailure(processing);
                    failed++;
                }
            } catch (Exception ex) {
                QueueEntry failedEntry = updateStatus(e, QueueEntryStatus.FAILED);
                failedEntry = new QueueEntry(
                        failedEntry.id(), failedEntry.type(), failedEntry.payload(),
                        failedEntry.priority(), failedEntry.status(), failedEntry.retryCount() + 1,
                        failedEntry.createdAt(), Instant.now(), ex.getMessage()
                );
                entryIndex.put(e.id(), failedEntry);
                failed++;
            }
        }

        persistQueue();
        return new ProcessingResult(processed, failed, "Processing complete");
    }

    /**
     * Dispatches to a registered handler. Fails closed when no handler exists.
     */
    private boolean processEntry(QueueEntry entry) {
        OperationHandler handler = handlers.get(entry.type());
        if (handler == null) {
            return false;
        }
        return handler.process(entry);
    }

    private void handleFailure(QueueEntry entry) {
        if (entry.retryCount() < MAX_RETRY_ATTEMPTS) {
            // Re-queue for retry
            QueueEntry retry = new QueueEntry(
                    entry.id(), entry.type(), entry.payload(), entry.priority(),
                    QueueEntryStatus.PENDING, entry.retryCount() + 1,
                    entry.createdAt(), Instant.now(), entry.error()
            );
            memoryQueue.add(retry);
            entryIndex.put(entry.id(), retry);
        } else {
            // Mark as permanently failed
            QueueEntry failed = updateStatus(entry, QueueEntryStatus.FAILED);
            entryIndex.put(entry.id(), failed);
        }
    }

    private QueueEntry updateStatus(QueueEntry entry, QueueEntryStatus status) {
        return new QueueEntry(
                entry.id(), entry.type(), entry.payload(), entry.priority(),
                status, entry.retryCount(), entry.createdAt(), Instant.now(), entry.error()
        );
    }

    private void startProcessingScheduler() {
        scheduler.scheduleWithFixedDelay(() -> {
            if (isOnline.get() && !memoryQueue.isEmpty()) {
                processQueue();
            }
        }, RETRY_DELAY_MS, RETRY_DELAY_MS, TimeUnit.MILLISECONDS);
    }

    private void persistQueue() {
        try {
            Files.createDirectories(queueDirectory);
            Path queueFile = queueDirectory.resolve(QUEUE_FILE);

            byte[] plaintext = MAPPER.writeValueAsBytes(new ArrayList<>(entryIndex.values()));
            byte[] iv = new byte[GCM_IV_LENGTH];
            secureRandom.nextBytes(iv);

            Cipher cipher = Cipher.getInstance(ENCRYPTION_ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, encryptionKey,
                    new GCMParameterSpec(GCM_TAG_LENGTH, iv));
            byte[] ciphertext = cipher.doFinal(plaintext);

            byte[] combined = ByteBuffer.allocate(iv.length + ciphertext.length)
                    .put(iv)
                    .put(ciphertext)
                    .array();

            Path tempFile = queueDirectory.resolve(QUEUE_FILE + ".tmp");
            Files.write(tempFile, combined, StandardOpenOption.CREATE,
                    StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
            Files.move(tempFile, queueFile, StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to persist offline queue", e);
        }
    }

    private void loadPersistedQueue() {
        Path queueFile = queueDirectory.resolve(QUEUE_FILE);
        if (!Files.exists(queueFile)) {
            return;
        }
        try {
            byte[] combined = Files.readAllBytes(queueFile);
            if (combined.length <= GCM_IV_LENGTH) {
                throw new IllegalStateException("Corrupt offline queue file");
            }
            byte[] iv = Arrays.copyOfRange(combined, 0, GCM_IV_LENGTH);
            byte[] ciphertext = Arrays.copyOfRange(combined, GCM_IV_LENGTH, combined.length);

            Cipher cipher = Cipher.getInstance(ENCRYPTION_ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE, encryptionKey,
                    new GCMParameterSpec(GCM_TAG_LENGTH, iv));
            byte[] plaintext = cipher.doFinal(ciphertext);

            List<QueueEntry> entries = MAPPER.readValue(
                    plaintext, new TypeReference<List<QueueEntry>>() {});
            for (QueueEntry entry : entries) {
                if (entry.status() != QueueEntryStatus.COMPLETED) {
                    memoryQueue.add(entry);
                }
                entryIndex.put(entry.id(), entry);
            }
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load offline queue", e);
        }
    }

    public void shutdown() {
        scheduler.shutdown();
        persistQueue();
    }

    // ==================== Inner Types ====================

    /**
     * Handler for one queue operation type.
     */
    @FunctionalInterface
    public interface OperationHandler {
        boolean process(QueueEntry entry);
    }

    public enum OperationType {
        CONTRACT_SIGN,
        PLAN_EXECUTE,
        P2P_TRANSFER,
        CAPSULE_UPLOAD
    }

    public enum Priority {
        LOW, NORMAL, HIGH, CRITICAL
    }

    public enum QueueEntryStatus {
        PENDING, PROCESSING, COMPLETED, FAILED
    }

    public record QueueOperation(
            OperationType type,
            Object payload,
            Priority priority
    ) {}

    public record QueueEntry(
            String id,
            OperationType type,
            Object payload,
            Priority priority,
            QueueEntryStatus status,
            int retryCount,
            Instant createdAt,
            Instant updatedAt,
            String error
    ) {}

    public record TransferOperation(
            String capsuleId,
            String targetEndpoint,
            int totalChunks,
            int completedChunks,
            List<String> chunkHashes,
            String resumeToken
    ) {}

    public record EnqueueResult(boolean success, String entryId, String message) {}
    public record UpdateResult(boolean success, String message) {}
    public record ProcessingResult(int processed, int failed, String message) {}

    public record QueueStatus(
            int queueSize,
            int pending,
            int processing,
            int failed,
            int completed,
            boolean isOnline
    ) {}
}

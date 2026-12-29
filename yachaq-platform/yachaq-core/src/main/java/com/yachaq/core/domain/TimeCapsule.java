package com.yachaq.core.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

/**
 * Represents an encrypted, time-limited data delivery container.
 * A Time Capsule holds an encrypted payload that can only be accessed after a
 * certain time or event, and which is subject to automatic deletion after its
 * Time-To-Live (TTL) expires. This mechanism is used for deferred data delivery
 * and enforcing data retention policies.
 *
 * <p>Property 13: Time Capsule TTL Enforcement</p>
 * <p>Validates: Requirements 206.2</p>
 */
@Entity
@Table(name = "time_capsules")
public class TimeCapsule {

    /**
     * The unique identifier for the time capsule.
     */
    @Id
    private UUID id;

    /**
     * The ID of the {@link Request} this capsule is associated with.
     */
    @Column(name = "request_id", nullable = false)
    private UUID requestId;

    /**
     * The ID of the {@link ConsentContract} that authorizes this capsule's data.
     */
    @Column(name = "consent_contract_id", nullable = false)
    private UUID consentContractId;

    /**
     * A cryptographic hash of the manifest of fields contained within the encrypted payload.
     * This allows for verification of the payload's contents without decrypting it.
     */
    @Column(name = "field_manifest_hash", nullable = false)
    private String fieldManifestHash;

    /**
     * The actual data payload, encrypted.
     */
    @Column(name = "encrypted_payload", columnDefinition = "BYTEA")
    private byte[] encryptedPayload;

    /**
     * The identifier of the encryption key used to encrypt the payload. This key would
     * typically be managed by a Key Management Service (KMS).
     */
    @Column(name = "encryption_key_id", nullable = false)
    private String encryptionKeyId;

    /**
     * The Time-To-Live for this capsule. The capsule's data cannot be accessed after
     * this timestamp and is subject to deletion.
     */
    @Column(name = "ttl", nullable = false)
    private Instant ttl;

    /**
     * A unique, single-use number (nonce) to prevent replay attacks involving this capsule.
     */
    @Column(name = "nonce", nullable = false, unique = true)
    private String nonce;

    /**
     * The current lifecycle status of the time capsule.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private CapsuleStatus status;

    /**
     * The timestamp when the capsule was created.
     */
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /**
     * The timestamp when the capsule's payload was delivered to the requester.
     */
    @Column(name = "delivered_at")
    private Instant deliveredAt;

    /**
     * The timestamp when the capsule was cryptographically and physically deleted.
     */
    @Column(name = "deleted_at")
    private Instant deletedAt;

    /**
     * The ID of the {@link AuditReceipt} that confirms the successful deletion of this capsule.
     */
    @Column(name = "deletion_receipt_id")
    private UUID deletionReceiptId;

    /**
     * Defines the lifecycle status of a TimeCapsule.
     */
    public enum CapsuleStatus {
        /** The capsule has been created and is holding encrypted data. */
        CREATED,
        /** The capsule's payload has been successfully delivered to the requester. */
        DELIVERED,
        /** The capsule's TTL has passed, and it is pending deletion. */
        EXPIRED,
        /** The capsule has been securely deleted. */
        DELETED
    }

    /**
     * Default constructor. Initializes the capsule with a new UUID, a creation timestamp,
     * a CREATED status, and a unique nonce.
     */
    public TimeCapsule() {
        this.id = UUID.randomUUID();
        this.createdAt = Instant.now();
        this.status = CapsuleStatus.CREATED;
        this.nonce = UUID.randomUUID().toString();
    }

    /**
     * Checks if the capsule's Time-To-Live (TTL) has expired.
     * @return true if the current time is after the TTL, false otherwise.
     */
    public boolean isExpired() {
        return Instant.now().isAfter(ttl);
    }

    /**
     * Checks if the capsule is due for deletion.
     * Per Property 13, this is defined as 1 hour after the TTL has expired.
     * @return true if the capsule should be deleted, false otherwise.
     */
    public boolean shouldBeDeleted() {
        return Instant.now().isAfter(ttl.plusSeconds(3600));
    }

    //<editor-fold desc="Getters and Setters">
    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getRequestId() { return requestId; }
    public void setRequestId(UUID requestId) { this.requestId = requestId; }



    public UUID getConsentContractId() { return consentContractId; }
    public void setConsentContractId(UUID consentContractId) { this.consentContractId = consentContractId; }

    public String getFieldManifestHash() { return fieldManifestHash; }
    public void setFieldManifestHash(String fieldManifestHash) { this.fieldManifestHash = fieldManifestHash; }

    public byte[] getEncryptedPayload() { return encryptedPayload; }
    public void setEncryptedPayload(byte[] encryptedPayload) { this.encryptedPayload = encryptedPayload; }

    public String getEncryptionKeyId() { return encryptionKeyId; }
    public void setEncryptionKeyId(String encryptionKeyId) { this.encryptionKeyId = encryptionKeyId; }

    public Instant getTtl() { return ttl; }
    public void setTtl(Instant ttl) { this.ttl = ttl; }

    /**
     * Alias for {@link #getTtl()}, providing a more intuitive name for the expiration time.
     * @return The expiration timestamp.
     */
    public Instant getExpiresAt() { return ttl; }

    public String getNonce() { return nonce; }
    public void setNonce(String nonce) { this.nonce = nonce; }

    public CapsuleStatus getStatus() { return status; }
    public void setStatus(CapsuleStatus status) { this.status = status; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getDeliveredAt() { return deliveredAt; }
    public void setDeliveredAt(Instant deliveredAt) { this.deliveredAt = deliveredAt; }

    public Instant getDeletedAt() { return deletedAt; }
    public void setDeletedAt(Instant deletedAt) { this.deletedAt = deletedAt; }

    public UUID getDeletionReceiptId() { return deletionReceiptId; }
    public void setDeletionReceiptId(UUID deletionReceiptId) { this.deletionReceiptId = deletionReceiptId; }
    //</editor-fold>
}

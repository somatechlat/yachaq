package com.yachaq.api.attestation;

import com.yachaq.api.audit.AuditService;
import com.yachaq.core.domain.Device;
import com.yachaq.core.domain.DeviceAttestation;
import com.yachaq.core.domain.DeviceAttestation.Platform;
import com.yachaq.core.domain.DeviceAttestation.AttestationType;
import com.yachaq.core.domain.DeviceAttestation.TrustLevel;
import com.yachaq.core.domain.DeviceAttestation.AttestationStatus;
import com.yachaq.core.repository.DeviceAttestationRepository;
import com.yachaq.core.repository.DeviceRepository;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.RemoteJWKSet;
import com.nimbusds.jose.proc.JWSVerificationKeySelector;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.nimbusds.jwt.proc.ConfigurableJWTProcessor;
import com.nimbusds.jwt.proc.DefaultJWTClaimsVerifier;
import com.nimbusds.jwt.proc.DefaultJWTProcessor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Service for device attestation collection and verification.
 * Integrates SafetyNet (Android), DeviceCheck (iOS), and TPM attestation.
 * 
 * Validates: Requirements 217.1, 217.2, 217.3, 217.4, 217.5
 * Property 22: Device Attestation Collection
 */
@Service
public class DeviceAttestationService {

    private static final Logger log = LoggerFactory.getLogger(DeviceAttestationService.class);
    private static final int NONCE_LENGTH = 32;
    private static final long ATTESTATION_VALIDITY_HOURS = 24;

    private final DeviceAttestationRepository attestationRepository;
    private final DeviceRepository deviceRepository;
    private final AuditService auditService;
    private final SecureRandom secureRandom;
    private final String playIntegrityJwksUri;
    private final String playIntegrityIssuer;
    private final String playIntegrityAudience;

    public DeviceAttestationService(
            DeviceAttestationRepository attestationRepository,
            DeviceRepository deviceRepository,
            AuditService auditService,
            @Value("${yachaq.attestation.play-integrity.jwks-uri:}") String playIntegrityJwksUri,
            @Value("${yachaq.attestation.play-integrity.issuer:https://playintegrity.googleapis.com/}") String playIntegrityIssuer,
            @Value("${yachaq.attestation.play-integrity.audience:}") String playIntegrityAudience) {
        this.attestationRepository = attestationRepository;
        this.deviceRepository = deviceRepository;
        this.auditService = auditService;
        this.playIntegrityJwksUri = playIntegrityJwksUri;
        this.playIntegrityIssuer = playIntegrityIssuer;
        this.playIntegrityAudience = playIntegrityAudience;
        this.secureRandom = new SecureRandom();
    }

    /**
     * Generates a nonce for attestation challenge.
     * Nonce is used for replay protection.
     */
    public String generateNonce() {
        byte[] nonceBytes = new byte[NONCE_LENGTH];
        secureRandom.nextBytes(nonceBytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(nonceBytes);
    }

    /**
     * Collects attestation from device.
     * Property 22: Attestation data collected and stored with device record.
     * 
     * @param deviceId Device to attest
     * @param dsId Authenticated DS that must own the device
     * @param platform Device platform (ANDROID, IOS, DESKTOP)
     * @param attestationProof Raw attestation proof from platform API
     * @param nonce Challenge nonce used in attestation
     * @return Created attestation record
     */
    @Transactional
    public DeviceAttestation collectAttestation(
            UUID deviceId,
            UUID dsId,
            Platform platform,
            String attestationProof,
            String nonce) {
        
        Device device = requireOwnedDevice(deviceId, dsId);

        if (nonce == null || nonce.isBlank()) {
            throw new IllegalArgumentException("Attestation nonce is required");
        }

        // Replay protection: check nonce hasn't been used
        if (attestationRepository.existsByNonce(nonce)) {
            throw new AttestationReplayException("Nonce already used - possible replay attack");
        }

        AttestationType attestationType = determineAttestationType(platform);
        String attestationHash = sha256(attestationProof);

        DeviceAttestation attestation = DeviceAttestation.create(
                deviceId,
                platform,
                attestationType,
                attestationProof,
                attestationHash,
                nonce
        );

        attestation = attestationRepository.save(attestation);

        log.info("Collected attestation for device {} with type {}", 
                deviceId, attestationType);

        return attestation;
    }

    /**
     * Verifies attestation proof and updates trust level.
     * Requirements 217.4, 217.5: Verify proofs and flag failed devices.
     * 
     * @param attestationId Attestation to verify
     * @return Verified attestation with trust level
     */
    @Transactional
    public DeviceAttestation verifyAttestation(UUID attestationId, UUID dsId) {
        DeviceAttestation attestation = attestationRepository.findById(attestationId)
                .orElseThrow(() -> new AttestationNotFoundException(
                        "Attestation not found: " + attestationId));

        Device device = requireOwnedDevice(attestation.getDeviceId(), dsId);

        if (attestation.getStatus() == AttestationStatus.VERIFIED) {
            return attestation;
        }

        try {
            VerificationResult result = performVerification(attestation);
            
            if (result.success()) {
                Instant expiresAt = Instant.now().plus(ATTESTATION_VALIDITY_HOURS, ChronoUnit.HOURS);
                attestation.verify(result.trustLevel(), expiresAt);
                device.verifyAttestation();
                
                log.info("Attestation verified for device {} with trust level {}", 
                        device.getId(), result.trustLevel());
            } else {
                attestation.fail(result.failureReason());
                device.failAttestation();
                
                log.warn("Attestation failed for device {}: {}", 
                        device.getId(), result.failureReason());
            }

            deviceRepository.save(device);
            DeviceAttestation savedAttestation = attestationRepository.save(attestation);

            // Generate audit receipt
            auditService.appendReceipt(
                    com.yachaq.core.domain.AuditReceipt.EventType.DEVICE_ATTESTATION,
                    device.getDsId(),
                    com.yachaq.core.domain.AuditReceipt.ActorType.DS,
                    device.getId(),
                    "DEVICE",
                    sha256("attestation_status=" + savedAttestation.getStatus() + 
                           ",trust_level=" + savedAttestation.getTrustLevel())
            );

            return savedAttestation;

        } catch (Exception e) {
            log.error("Attestation verification error for device {}", 
                    attestation.getDeviceId(), e);
            attestation.fail("Verification error: " + e.getMessage());
            device.failAttestation();
            deviceRepository.save(device);
            return attestationRepository.save(attestation);
        }
    }

    /**
     * Gets current attestation status for a device owned by the DS.
     */
    public AttestationStatusResult getAttestationStatus(UUID deviceId, UUID dsId) {
        Device device = requireOwnedDevice(deviceId, dsId);

        Optional<DeviceAttestation> latestAttestation = 
                attestationRepository.findLatestValidAttestation(deviceId, Instant.now());

        if (latestAttestation.isPresent()) {
            DeviceAttestation att = latestAttestation.get();
            return new AttestationStatusResult(
                    device.getAttestationStatus(),
                    att.getTrustLevel(),
                    att.getExpiresAt(),
                    att.getVerifiedAt(),
                    null
            );
        }

        return new AttestationStatusResult(
                device.getAttestationStatus(),
                TrustLevel.UNVERIFIED,
                null,
                null,
                "No valid attestation found"
        );
    }

    /**
     * Triggers re-attestation for a device.
     * Returns a new nonce for the attestation challenge.
     */
    @Transactional
    public String refreshAttestation(UUID deviceId, UUID dsId) {
        Device device = requireOwnedDevice(deviceId, dsId);

        // Reset device attestation status to pending
        device.failAttestation(); // Sets to FAILED, will be PENDING after new attestation
        deviceRepository.save(device);

        log.info("Triggered re-attestation for device {}", deviceId);

        return generateNonce();
    }

    /**
     * Performs platform-specific attestation verification.
     */
    /**
     * Performs platform-specific attestation verification.
     * Every path fails closed when the verifier is not configured.
     */
    private VerificationResult performVerification(DeviceAttestation attestation) {
        return switch (attestation.getAttestationType()) {
            case SAFETYNET -> verifySafetyNet(attestation);
            case DEVICECHECK -> new VerificationResult(false, TrustLevel.UNVERIFIED,
                    "Apple DeviceCheck verification is not configured");
            case TPM -> new VerificationResult(false, TrustLevel.UNVERIFIED,
                    "TPM verification is not configured");
            case NONE -> new VerificationResult(false, TrustLevel.UNVERIFIED,
                    "No attestation type supplied");
        };
    }

    /**
     * Verifies a Play Integrity / SafetyNet attestation token.
     * Checks the signature against the configured JWKS, then checks issuer,
     * audience, expiration, nonce and device integrity verdicts.
     */
    private VerificationResult verifySafetyNet(DeviceAttestation attestation) {
        if (playIntegrityJwksUri == null || playIntegrityJwksUri.isBlank()
                || playIntegrityAudience == null || playIntegrityAudience.isBlank()) {
            return new VerificationResult(false, TrustLevel.UNVERIFIED,
                    "Play Integrity verification is not configured");
        }

        String proof = attestation.getAttestationProof();
        if (proof == null || proof.isBlank()) {
            return new VerificationResult(false, TrustLevel.UNVERIFIED,
                    "Missing Play Integrity proof");
        }

        try {
            SignedJWT jwt = SignedJWT.parse(proof);
            ConfigurableJWTProcessor<SecurityContext> processor = new DefaultJWTProcessor<>();
            JWKSource<SecurityContext> keySource = new RemoteJWKSet<>(new URL(playIntegrityJwksUri));
            processor.setJWSKeySelector(new JWSVerificationKeySelector<>(JWSAlgorithm.RS256, keySource));

            JWTClaimsSet expected = new JWTClaimsSet.Builder()
                    .issuer(playIntegrityIssuer)
                    .audience(playIntegrityAudience)
                    .build();
            processor.setJWTClaimsSetVerifier(
                    new DefaultJWTClaimsVerifier<>(expected, Set.of("sub", "exp", "nonce")));

            JWTClaimsSet claims = processor.process(jwt, null);

            String nonce = claims.getStringClaim("nonce");
            if (nonce == null || !MessageDigest.isEqual(
                    nonce.getBytes(StandardCharsets.UTF_8),
                    attestation.getNonce().getBytes(StandardCharsets.UTF_8))) {
                return new VerificationResult(false, TrustLevel.UNVERIFIED,
                        "Nonce mismatch in Play Integrity proof");
            }

            TrustLevel trustLevel = evaluatePlayIntegrityVerdict(claims);
            if (trustLevel == null) {
                return new VerificationResult(false, TrustLevel.UNVERIFIED,
                        "Device integrity verdict not met");
            }

            return new VerificationResult(true, trustLevel, null);
        } catch (Exception e) {
            log.warn("Play Integrity verification failed: {}", e.getMessage());
            return new VerificationResult(false, TrustLevel.UNVERIFIED,
                    "Play Integrity verification failed");
        }
    }

    /**
     * Reads the device integrity verdict from verified claims.
     * Returns null when integrity is not proven.
     */
    @SuppressWarnings("unchecked")
    private TrustLevel evaluatePlayIntegrityVerdict(JWTClaimsSet claims) {
        Object deviceIntegrity = claims.getClaim("deviceIntegrity");
        if (deviceIntegrity instanceof Map<?, ?> map) {
            Object verdicts = map.get("deviceRecognitionVerdict");
            if (verdicts instanceof List<?> list) {
                if (list.contains("MEETS_STRONG_INTEGRITY")) {
                    return TrustLevel.HIGH;
                }
                if (list.contains("MEETS_DEVICE_INTEGRITY")) {
                    return TrustLevel.MEDIUM;
                }
            }
            return null;
        }

        // Legacy SafetyNet claims
        Object ctsProfileMatch = claims.getClaim("ctsProfileMatch");
        Object basicIntegrity = claims.getClaim("basicIntegrity");
        if (Boolean.TRUE.equals(ctsProfileMatch) && Boolean.TRUE.equals(basicIntegrity)) {
            Object evaluationType = claims.getClaim("evaluationType");
            return "HARDWARE_BACKED".equals(evaluationType) ? TrustLevel.HIGH : TrustLevel.MEDIUM;
        }
        return null;
    }

    /**
     * Loads a device and requires the authenticated DS to own it.
     */
    private Device requireOwnedDevice(UUID deviceId, UUID dsId) {
        Device device = deviceRepository.findById(deviceId)
                .orElseThrow(() -> new DeviceNotFoundException("Device not found: " + deviceId));
        if (dsId == null || !dsId.equals(device.getDsId())) {
            throw new UnauthorizedAttestationAccessException(
                    "Not authorized to access this device");
        }
        return device;
    }

    private AttestationType determineAttestationType(Platform platform) {
        return switch (platform) {
            case ANDROID -> AttestationType.SAFETYNET;
            case IOS -> AttestationType.DEVICECHECK;
            case DESKTOP -> AttestationType.TPM;
        };
    }

    private String sha256(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 not available", e);
        }
    }

    // Result records
    public record VerificationResult(
            boolean success,
            TrustLevel trustLevel,
            String failureReason
    ) {}

    public record AttestationStatusResult(
            Device.AttestationStatus deviceStatus,
            TrustLevel trustLevel,
            Instant expiresAt,
            Instant verifiedAt,
            String message
    ) {}

    // Exceptions
    public static class DeviceNotFoundException extends RuntimeException {
        public DeviceNotFoundException(String message) { super(message); }
    }

    public static class AttestationNotFoundException extends RuntimeException {
        public AttestationNotFoundException(String message) { super(message); }
    }

    public static class AttestationReplayException extends RuntimeException {
        public AttestationReplayException(String message) { super(message); }
    }

    public static class UnauthorizedAttestationAccessException extends RuntimeException {
        public UnauthorizedAttestationAccessException(String message) { super(message); }
    }
}

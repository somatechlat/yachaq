package com.yachaq.api.attestation;

import com.yachaq.api.security.JwtAuthenticationFilter.AuthenticatedPrincipal;
import com.yachaq.core.domain.DeviceAttestation;
import com.yachaq.core.domain.DeviceAttestation.Platform;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/**
 * REST controller for device attestation operations.
 * Device operations require the authenticated DS to own the device.
 *
 * Validates: Requirements 217.1, 217.2, 217.3, 217.4, 217.5
 */
@RestController
@RequestMapping("/api/v1/attestation")
public class DeviceAttestationController {

    private final DeviceAttestationService attestationService;

    public DeviceAttestationController(DeviceAttestationService attestationService) {
        this.attestationService = attestationService;
    }

    /**
     * Generate a nonce for attestation challenge.
     * Client uses this nonce when requesting attestation from platform API.
     */
    @PostMapping("/nonce")
    public ResponseEntity<NonceResponse> generateNonce() {
        String nonce = attestationService.generateNonce();
        return ResponseEntity.ok(new NonceResponse(nonce));
    }

    /**
     * Submit attestation proof for collection.
     * Requirements 217.1, 217.2: Collect SafetyNet/DeviceCheck attestation.
     */
    @PostMapping("/collect")
    public ResponseEntity<AttestationResponse> collectAttestation(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @Valid @RequestBody CollectAttestationRequest request) {

        DeviceAttestation attestation = attestationService.collectAttestation(
                request.deviceId(),
                principal.dsId(),
                request.platform(),
                request.attestationProof(),
                request.nonce()
        );

        return ResponseEntity.ok(AttestationResponse.from(attestation));
    }

    /**
     * Verify a pending attestation.
     * Requirements 217.4, 217.5: Verify proofs and flag failed devices.
     */
    @PostMapping("/{attestationId}/verify")
    public ResponseEntity<AttestationResponse> verifyAttestation(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @PathVariable UUID attestationId) {

        DeviceAttestation attestation =
                attestationService.verifyAttestation(attestationId, principal.dsId());
        return ResponseEntity.ok(AttestationResponse.from(attestation));
    }

    /**
     * Get current attestation status for a device.
     */
    @GetMapping("/device/{deviceId}/status")
    public ResponseEntity<DeviceAttestationService.AttestationStatusResult> getStatus(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @PathVariable UUID deviceId) {

        var status = attestationService.getAttestationStatus(deviceId, principal.dsId());
        return ResponseEntity.ok(status);
    }

    /**
     * Trigger re-attestation for a device.
     * Returns a new nonce for the attestation challenge.
     */
    @PostMapping("/device/{deviceId}/refresh")
    public ResponseEntity<NonceResponse> refreshAttestation(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @PathVariable UUID deviceId) {

        String nonce = attestationService.refreshAttestation(deviceId, principal.dsId());
        return ResponseEntity.ok(new NonceResponse(nonce));
    }

    // Request/Response DTOs
    public record NonceResponse(String nonce) {}

    public record CollectAttestationRequest(
            @NotNull UUID deviceId,
            @NotNull Platform platform,
            @NotBlank String attestationProof,
            @NotBlank String nonce
    ) {}

    public record AttestationResponse(
            UUID id,
            UUID deviceId,
            Platform platform,
            DeviceAttestation.AttestationType attestationType,
            DeviceAttestation.TrustLevel trustLevel,
            DeviceAttestation.AttestationStatus status,
            String failureReason
    ) {
        public static AttestationResponse from(DeviceAttestation attestation) {
            return new AttestationResponse(
                    attestation.getId(),
                    attestation.getDeviceId(),
                    attestation.getPlatform(),
                    attestation.getAttestationType(),
                    attestation.getTrustLevel(),
                    attestation.getStatus(),
                    attestation.getFailureReason()
            );
        }
    }

    // Exception handlers
    @ExceptionHandler(DeviceAttestationService.UnauthorizedAttestationAccessException.class)
    public ResponseEntity<ErrorResponse> handleAccessDenied(
            DeviceAttestationService.UnauthorizedAttestationAccessException e) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(new ErrorResponse("ATTEST_003", e.getMessage()));
    }

    @ExceptionHandler({
            DeviceAttestationService.DeviceNotFoundException.class,
            DeviceAttestationService.AttestationNotFoundException.class
    })
    public ResponseEntity<ErrorResponse> handleNotFound(RuntimeException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ErrorResponse("ATTEST_001", e.getMessage()));
    }

    @ExceptionHandler({
            DeviceAttestationService.AttestationReplayException.class,
            IllegalArgumentException.class
    })
    public ResponseEntity<ErrorResponse> handleBadRequest(RuntimeException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ErrorResponse("ATTEST_002", e.getMessage()));
    }

    public record ErrorResponse(String code, String message) {}
}

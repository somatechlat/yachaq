package com.yachaq.core.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

/**
 * Represents a cryptographically signed execution plan that specifies what data
 * may be accessed and what computations may be performed. The signature ensures
 * the integrity and authenticity of the plan, preventing tampering between its
 * creation and execution.
 *
 * <p>Property 15: Query Plan Signature Verification</p>
 * <p>Validates: Requirements 216.1, 216.2</p>
 */
@Entity
@Table(name = "query_plans")
public class QueryPlan {

    /**
     * The unique identifier for the query plan.
     */
    @Id
    private UUID id;

    /**
     * The ID of the original {@link Request} this plan is based on.
     */
    @Column(name = "request_id", nullable = false)
    private UUID requestId;

    /**
     * The ID of the {@link ConsentContract} that authorizes this plan.
     */
    @Column(name = "consent_contract_id", nullable = false)
    private UUID consentContractId;

    /**
     * A hash of the data scope from the consent contract, for integrity checking.
     */
    @Column(name = "scope_hash", nullable = false)
    private String scopeHash;

    /**
     * A JSON array of allowed data transformation function names.
     */
    @Column(name = "allowed_transforms", columnDefinition = "TEXT")
    private String allowedTransforms;

    /**
     * A JSON array of output restrictions (e.g., "AGGREGATE_ONLY").
     */
    @Column(name = "output_restrictions", columnDefinition = "TEXT")
    private String outputRestrictions;

    /**
     * A JSON array of specific data fields permitted for access, inherited from the consent contract.
     * <p>Property 17: Field-Level Access Enforcement</p>
     * <p>Validates: Requirements 219.1, 219.2</p>
     */
    @Column(name = "permitted_fields", columnDefinition = "TEXT")
    private String permittedFields;

    /**
     * The financial compensation offered for executing this query plan.
     */
    @Column(name = "compensation", nullable = false, precision = 19, scale = 4)
    private BigDecimal compensation;

    /**
     * The Time-To-Live for this plan. The plan cannot be executed after this timestamp.
     */
    @Column(name = "ttl", nullable = false)
    private Instant ttl;

    /**
     * The Base64-encoded digital signature of the plan's signable payload.
     */
    @Column(name = "signature", nullable = false, length = 512)
    private String signature;

    /**
     * The timestamp when the plan was signed.
     */
    @Column(name = "signed_at", nullable = false)
    private Instant signedAt;

    /**
     * An identifier for the cryptographic key used to sign the plan.
     */
    @Column(name = "signing_key_id", nullable = false)
    private String signingKeyId;

    /**
     * The current lifecycle status of the query plan.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private PlanStatus status;

    /**
     * The timestamp when the plan was created.
     */
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /**
     * The timestamp when the plan was executed, if applicable.
     */
    @Column(name = "executed_at")
    private Instant executedAt;

    /**
     * Defines the lifecycle status of a QueryPlan.
     */
    public enum PlanStatus {
        /** The plan has been created but not yet signed. */
        PENDING,
        /** The plan has been cryptographically signed and is ready for dispatch. */
        SIGNED,
        /** The plan has been dispatched to devices for execution. */
        DISPATCHED,
        /** The plan has been successfully executed. */
        EXECUTED,
        /** The plan's TTL has passed, and it can no longer be executed. */
        EXPIRED,
        /** The plan was rejected, for example, due to a failed verification. */
        REJECTED
    }

    /**
     * Default constructor. Initializes the plan with a new UUID, a creation timestamp,
     * and a PENDING status.
     */
    public QueryPlan() {
        this.id = UUID.randomUUID();
        this.createdAt = Instant.now();
        this.status = PlanStatus.PENDING;
    }

    /**
     * Checks if the plan's Time-To-Live (TTL) has expired.
     * @return true if the current time is after the TTL, false otherwise.
     */
    public boolean isExpired() {
        return Instant.now().isAfter(ttl);
    }

    /**
     * Checks if the plan is in a valid state for execution.
     * @return true if the plan is signed and not expired, false otherwise.
     */
    public boolean isValidForExecution() {
        return status == PlanStatus.SIGNED && !isExpired();
    }

    /**
     * Generates the canonical, order-dependent string representation of the query plan's
     * core fields. This specific string format is what gets cryptographically signed and verified,
     * ensuring that any change to these fields will invalidate the signature.
     *
     * <p>Requirements 216.3, 216.4, 216.5</p>
     *
     * @return A pipe-delimited string of the plan's essential properties.
     */
    public String getSignablePayload() {
        StringBuilder sb = new StringBuilder();
        sb.append("id=").append(id != null ? id.toString() : "");
        sb.append("|requestId=").append(requestId != null ? requestId.toString() : "");
        sb.append("|consentContractId=").append(consentContractId != null ? consentContractId.toString() : "");
        sb.append("|scopeHash=").append(scopeHash != null ? scopeHash : "");
        sb.append("|allowedTransforms=").append(allowedTransforms != null ? allowedTransforms : "");
        sb.append("|outputRestrictions=").append(outputRestrictions != null ? outputRestrictions : "");
        sb.append("|permittedFields=").append(permittedFields != null ? permittedFields : "");
        sb.append("|compensation=").append(compensation != null ? compensation.toPlainString() : "");
        sb.append("|ttl=").append(ttl != null ? ttl.toString() : "");
        return sb.toString();
    }

    /**
     * Signs the query plan using the provided private key and updates its status to SIGNED.
     * The signature is generated over the canonical payload from {@link #getSignablePayload()}.
     *
     * <p>Requirements 216.1: Sign query plans with platform key</p>
     *
     * @param privateKey The private key used for signing (e.g., SHA256withRSA).
     * @param keyId An identifier for the corresponding public key, to be used for verification.
     * @throws SignatureException if the signing process fails due to cryptographic errors.
     * @throws IllegalArgumentException if the key or keyId is null or blank.
     * @throws IllegalStateException if the plan is already signed.
     */
    public void sign(PrivateKey privateKey, String keyId) throws SignatureException {
        if (privateKey == null) {
            throw new IllegalArgumentException("Private key cannot be null");
        }
        if (keyId == null || keyId.isBlank()) {
            throw new IllegalArgumentException("Key ID cannot be null or blank");
        }
        if (status == PlanStatus.SIGNED) {
            throw new IllegalStateException("Query plan is already signed");
        }

        try {
            Signature sig = Signature.getInstance("SHA256withRSA");
            sig.initSign(privateKey);
            sig.update(getSignablePayload().getBytes(StandardCharsets.UTF_8));
            byte[] signatureBytes = sig.sign();
            
            this.signature = Base64.getEncoder().encodeToString(signatureBytes);
            this.signingKeyId = keyId;
            this.signedAt = Instant.now();
            this.status = PlanStatus.SIGNED;
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new SignatureException("Failed to sign query plan: " + e.getMessage(), e);
        }
    }

    /**
     * Verifies the integrity and authenticity of the query plan by checking its digital signature.
     * The verification is performed on the canonical payload against the stored signature
     * using the provided public key.
     *
     * <p>Requirements 216.2, 216.6, 216.8: Verify signature before execution</p>
     *
     * @param publicKey The public key corresponding to the private key used for signing.
     * @return A {@link VerificationResult} indicating whether the signature is valid and a reason for failure.
     */
    public VerificationResult verify(PublicKey publicKey) {
        if (publicKey == null) {
            return new VerificationResult(false, "Public key cannot be null");
        }
        if (signature == null || signature.isBlank()) {
            return new VerificationResult(false, "Query plan is not signed");
        }
        if (isExpired()) {
            return new VerificationResult(false, "Query plan has expired");
        }

        try {
            Signature sig = Signature.getInstance("SHA256withRSA");
            sig.initVerify(publicKey);
            sig.update(getSignablePayload().getBytes(StandardCharsets.UTF_8));
            byte[] signatureBytes = Base64.getDecoder().decode(signature);
            
            boolean valid = sig.verify(signatureBytes);
            if (valid) {
                return new VerificationResult(true, null);
            } else {
                return new VerificationResult(false, "Signature verification failed - possible tampering");
            }
        } catch (NoSuchAlgorithmException | InvalidKeyException | java.security.SignatureException e) {
            return new VerificationResult(false, "Verification error: " + e.getMessage());
        } catch (IllegalArgumentException e) {
            return new VerificationResult(false, "Invalid signature format: " + e.getMessage());
        }
    }

    /**
     * Marks the plan as REJECTED, typically after a failed verification.
     * @param reason A description of why the plan was rejected (for logging/auditing).
     */
    public void reject(String reason) {
        this.status = PlanStatus.REJECTED;
    }

    /**
     * Marks the plan as EXECUTED.
     * @throws IllegalStateException if the plan is not in a SIGNED or DISPATCHED state.
     */
    public void markExecuted() {
        if (status != PlanStatus.SIGNED && status != PlanStatus.DISPATCHED) {
            throw new IllegalStateException("Cannot execute plan in status: " + status);
        }
        this.status = PlanStatus.EXECUTED;
        this.executedAt = Instant.now();
    }

    /**
     * Marks the plan as DISPATCHED to devices.
     * @throws IllegalStateException if the plan is not in a SIGNED state.
     */
    public void markDispatched() {
        if (status != PlanStatus.SIGNED) {
            throw new IllegalStateException("Cannot dispatch plan in status: " + status);
        }
        this.status = PlanStatus.DISPATCHED;
    }

    /**
     * A record to encapsulate the result of a signature verification.
     * @param valid true if the signature is valid, false otherwise.
     * @param failureReason A message explaining why verification failed, if applicable.
     */
    public record VerificationResult(boolean valid, String failureReason) {
        /**
_        * Convenience method to check the validity.
         * @return true if the signature is valid.
         */
        public boolean isValid() { return valid; }
    }

    //<editor-fold desc="Getters and Setters">
    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getRequestId() { return requestId; }
    public void setRequestId(UUID requestId) { this.requestId = requestId; }

    public UUID getConsentContractId() { return consentContractId; }
    public void setConsentContractId(UUID consentContractId) { this.consentContractId = consentContractId; }

    public String getScopeHash() { return scopeHash; }
    public void setScopeHash(String scopeHash) { this.scopeHash = scopeHash; }

    public String getAllowedTransforms() { return allowedTransforms; }
    public void setAllowedTransforms(String allowedTransforms) { this.allowedTransforms = allowedTransforms; }

    public String getOutputRestrictions() { return outputRestrictions; }
    public void setOutputRestrictions(String outputRestrictions) { this.outputRestrictions = outputRestrictions; }

    public String getPermittedFields() { return permittedFields; }
    public void setPermittedFields(String permittedFields) { this.permittedFields = permittedFields; }

    public BigDecimal getCompensation() { return compensation; }
    public void setCompensation(BigDecimal compensation) { this.compensation = compensation; }



    public Instant getTtl() { return ttl; }
    public void setTtl(Instant ttl) { this.ttl = ttl; }

    public String getSignature() { return signature; }
    public void setSignature(String signature) { this.signature = signature; }

    public Instant getSignedAt() { return signedAt; }
    public void setSignedAt(Instant signedAt) { this.signedAt = signedAt; }

    public String getSigningKeyId() { return signingKeyId; }
    public void setSigningKeyId(String signingKeyId) { this.signingKeyId = signingKeyId; }

    public PlanStatus getStatus() { return status; }
    public void setStatus(PlanStatus status) { this.status = status; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getExecutedAt() { return executedAt; }
    public void setExecutedAt(Instant executedAt) { this.executedAt = executedAt; }
    //</editor-fold>
}

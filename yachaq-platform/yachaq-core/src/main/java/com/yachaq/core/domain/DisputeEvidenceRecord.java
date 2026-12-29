package com.yachaq.core.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.UUID;

/**
 * Persistent evidence item attached to a dispute.
 * Validates: Requirement 351.1
 */
@Entity
@Table(name = "dispute_evidence", indexes = {
    @Index(name = "idx_dispute_evidence_dispute", columnList = "dispute_id")
})
public class DisputeEvidenceRecord {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @NotNull
    @Column(name = "dispute_id", nullable = false)
    private UUID disputeId;

    @NotNull
    @Column(name = "submitted_by", nullable = false)
    private UUID submittedBy;

    @NotNull
    @Column(name = "evidence_type", nullable = false, length = 40)
    private String evidenceType;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Column(name = "data_hash", length = 128)
    private String dataHash;

    @Column(name = "attachment_url", columnDefinition = "TEXT")
    private String attachmentUrl;

    @NotNull
    @Column(name = "submitted_at", nullable = false)
    private Instant submittedAt;

    @NotNull
    @Column(name = "verified", nullable = false)
    private boolean verified;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    protected DisputeEvidenceRecord() {}

    public static DisputeEvidenceRecord create(
            UUID disputeId,
            UUID submittedBy,
            String evidenceType,
            String description,
            String dataHash,
            String attachmentUrl,
            Instant submittedAt,
            boolean verified) {
        DisputeEvidenceRecord evidence = new DisputeEvidenceRecord();
        evidence.id = UUID.randomUUID();
        evidence.disputeId = disputeId;
        evidence.submittedBy = submittedBy;
        evidence.evidenceType = evidenceType;
        evidence.description = description;
        evidence.dataHash = dataHash;
        evidence.attachmentUrl = attachmentUrl;
        evidence.submittedAt = submittedAt;
        evidence.verified = verified;
        return evidence;
    }

    public UUID getId() { return id; }
    public UUID getDisputeId() { return disputeId; }
    public UUID getSubmittedBy() { return submittedBy; }
    public String getEvidenceType() { return evidenceType; }
    public String getDescription() { return description; }
    public String getDataHash() { return dataHash; }
    public String getAttachmentUrl() { return attachmentUrl; }
    public Instant getSubmittedAt() { return submittedAt; }
    public boolean isVerified() { return verified; }
}

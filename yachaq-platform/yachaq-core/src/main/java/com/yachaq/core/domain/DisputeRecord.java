package com.yachaq.core.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Persistent dispute record between a DS and a requester.
 * Validates: Requirements 351.1, 351.3, 351.4
 */
@Entity
@Table(name = "disputes", indexes = {
    @Index(name = "idx_disputes_filed_by", columnList = "filed_by"),
    @Index(name = "idx_disputes_filed_against", columnList = "filed_against"),
    @Index(name = "idx_disputes_status", columnList = "status"),
    @Index(name = "idx_disputes_contract", columnList = "contract_id")
})
public class DisputeRecord {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @NotNull
    @Column(name = "contract_id", nullable = false)
    private String contractId;

    @Column(name = "capsule_id")
    private String capsuleId;

    @NotNull
    @Column(name = "filed_by", nullable = false)
    private UUID filedBy;

    @NotNull
    @Column(name = "filed_against", nullable = false)
    private UUID filedAgainst;

    @NotNull
    @Column(name = "dispute_type", nullable = false, length = 40)
    private String disputeType;

    @NotNull
    @Column(name = "description", nullable = false, columnDefinition = "TEXT")
    private String description;

    @NotNull
    @Column(name = "status", nullable = false, length = 30)
    private String status;

    @NotNull
    @Column(name = "filed_at", nullable = false)
    private Instant filedAt;

    @NotNull
    @Column(name = "resolution_deadline", nullable = false)
    private Instant resolutionDeadline;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(name = "resolution_outcome", length = 30)
    private String resolutionOutcome;

    @Column(name = "resolution_reasoning", columnDefinition = "TEXT")
    private String resolutionReasoning;

    @Column(name = "resolution_escrow_action", length = 30)
    private String resolutionEscrowAction;

    @Column(name = "resolution_penalty_amount", precision = 19, scale = 4)
    private BigDecimal resolutionPenaltyAmount;

    @Column(name = "resolved_by")
    private UUID resolvedBy;

    @Column(name = "escrow_account_id")
    private UUID escrowAccountId;

    @NotNull
    @Column(name = "escrow_amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal escrowAmount = BigDecimal.ZERO;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    protected DisputeRecord() {}

    public static DisputeRecord create(
            String contractId,
            String capsuleId,
            UUID filedBy,
            UUID filedAgainst,
            String disputeType,
            String description,
            String status,
            Instant filedAt,
            Instant resolutionDeadline) {
        DisputeRecord dispute = new DisputeRecord();
        dispute.id = UUID.randomUUID();
        dispute.contractId = contractId;
        dispute.capsuleId = capsuleId;
        dispute.filedBy = filedBy;
        dispute.filedAgainst = filedAgainst;
        dispute.disputeType = disputeType;
        dispute.description = description;
        dispute.status = status;
        dispute.filedAt = filedAt;
        dispute.resolutionDeadline = resolutionDeadline;
        dispute.escrowAmount = BigDecimal.ZERO;
        return dispute;
    }

    public void markEscrowHeld(UUID escrowAccountId, BigDecimal escrowAmount, String status) {
        this.escrowAccountId = escrowAccountId;
        this.escrowAmount = escrowAmount;
        this.status = status;
    }

    public void resolve(
            String status,
            Instant resolvedAt,
            String outcome,
            String reasoning,
            String escrowAction,
            BigDecimal penaltyAmount,
            UUID resolvedBy) {
        this.status = status;
        this.resolvedAt = resolvedAt;
        this.resolutionOutcome = outcome;
        this.resolutionReasoning = reasoning;
        this.resolutionEscrowAction = escrowAction;
        this.resolutionPenaltyAmount = penaltyAmount;
        this.resolvedBy = resolvedBy;
    }

    public UUID getId() { return id; }
    public String getContractId() { return contractId; }
    public String getCapsuleId() { return capsuleId; }
    public UUID getFiledBy() { return filedBy; }
    public UUID getFiledAgainst() { return filedAgainst; }
    public String getDisputeType() { return disputeType; }
    public String getDescription() { return description; }
    public String getStatus() { return status; }
    public Instant getFiledAt() { return filedAt; }
    public Instant getResolutionDeadline() { return resolutionDeadline; }
    public Instant getResolvedAt() { return resolvedAt; }
    public String getResolutionOutcome() { return resolutionOutcome; }
    public String getResolutionReasoning() { return resolutionReasoning; }
    public String getResolutionEscrowAction() { return resolutionEscrowAction; }
    public BigDecimal getResolutionPenaltyAmount() { return resolutionPenaltyAmount; }
    public UUID getResolvedBy() { return resolvedBy; }
    public UUID getEscrowAccountId() { return escrowAccountId; }
    public BigDecimal getEscrowAmount() { return escrowAmount; }
}

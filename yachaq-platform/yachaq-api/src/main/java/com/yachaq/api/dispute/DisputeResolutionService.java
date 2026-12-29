package com.yachaq.api.dispute;

import com.yachaq.api.escrow.EscrowService;
import com.yachaq.api.escrow.EscrowService.EscrowAccountDto;
import com.yachaq.core.domain.ConsentContract;
import com.yachaq.core.domain.DisputeEvidenceRecord;
import com.yachaq.core.domain.DisputeRecord;
import com.yachaq.core.repository.ConsentContractRepository;
import com.yachaq.core.repository.DisputeEvidenceRecordRepository;
import com.yachaq.core.repository.DisputeRecordRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Dispute Resolution Service for handling disputes between DS and Requesters.
 * Persists disputes and evidence in the database and moves real escrow funds.
 *
 * Security: All disputes are evidence-based and audited.
 * Validates: Requirements 351.1, 351.2, 351.3, 351.4, 351.5
 */
@Service
public class DisputeResolutionService {

    private final DisputeRecordRepository disputeRepository;
    private final DisputeEvidenceRecordRepository evidenceRepository;
    private final EscrowService escrowService;
    private final ConsentContractRepository consentContractRepository;

    public DisputeResolutionService(
            DisputeRecordRepository disputeRepository,
            DisputeEvidenceRecordRepository evidenceRepository,
            EscrowService escrowService,
            ConsentContractRepository consentContractRepository) {
        this.disputeRepository = disputeRepository;
        this.evidenceRepository = evidenceRepository;
        this.escrowService = escrowService;
        this.consentContractRepository = consentContractRepository;
    }

    // ==================== Task 96.1: Dispute Filing ====================

    /**
     * Files a new dispute.
     * Requirement 351.1: Provide evidence-based dispute flow.
     */
    @Transactional
    public DisputeFilingResult fileDispute(DisputeRequest request) {
        Objects.requireNonNull(request, "Request cannot be null");
        validateDisputeRequest(request);

        Instant now = Instant.now();
        Instant deadline = now.plus(30, ChronoUnit.DAYS);

        DisputeRecord dispute = DisputeRecord.create(
                request.contractId(),
                request.capsuleId(),
                request.filedBy(),
                request.filedAgainst(),
                request.disputeType().name(),
                request.description(),
                DisputeStatus.FILED.name(),
                now,
                deadline
        );
        dispute = disputeRepository.save(dispute);

        if (request.initialEvidence() != null && !request.initialEvidence().isEmpty()) {
            for (EvidenceSubmission evidence : request.initialEvidence()) {
                addEvidence(dispute.getId().toString(), evidence);
            }
        }

        return new DisputeFilingResult(
                true,
                dispute.getId().toString(),
                "Dispute filed successfully",
                deadline
        );
    }

    /**
     * Adds evidence to a dispute.
     * Requirement 351.1: Evidence-based dispute flow.
     */
    @Transactional
    public EvidenceAddResult addEvidence(String disputeId, EvidenceSubmission submission) {
        Objects.requireNonNull(disputeId, "Dispute ID cannot be null");
        Objects.requireNonNull(submission, "Submission cannot be null");

        DisputeRecord dispute = findDispute(disputeId).orElse(null);
        if (dispute == null) {
            return new EvidenceAddResult(false, null, "Dispute not found");
        }

        DisputeStatus status = DisputeStatus.valueOf(dispute.getStatus());
        if (status == DisputeStatus.RESOLVED || status == DisputeStatus.CLOSED) {
            return new EvidenceAddResult(false, null, "Cannot add evidence to resolved dispute");
        }

        DisputeEvidenceRecord evidence = DisputeEvidenceRecord.create(
                dispute.getId(),
                submission.submittedBy(),
                submission.evidenceType().name(),
                submission.description(),
                submission.dataHash(),
                submission.attachmentUrl(),
                Instant.now(),
                false
        );
        evidence = evidenceRepository.save(evidence);

        return new EvidenceAddResult(true, evidence.getId().toString(), "Evidence added successfully");
    }

    // ==================== Task 96.2: Escrow Hold ====================

    /**
     * Locks the escrow funds tied to the dispute contract.
     * Requirement 351.3: Hold relevant escrow during dispute.
     */
    @Transactional
    public EscrowHoldResult holdEscrow(String disputeId, UUID dsId) {
        Objects.requireNonNull(disputeId, "Dispute ID cannot be null");

        DisputeRecord dispute = findDispute(disputeId).orElse(null);
        if (dispute == null) {
            return new EscrowHoldResult(false, "Dispute not found", null);
        }

        DisputeStatus status = DisputeStatus.valueOf(dispute.getStatus());
        if (status != DisputeStatus.FILED && status != DisputeStatus.UNDER_REVIEW) {
            return new EscrowHoldResult(false, "Dispute not in valid state for escrow hold", null);
        }

        UUID contractId;
        try {
            contractId = UUID.fromString(dispute.getContractId());
        } catch (IllegalArgumentException e) {
            return new EscrowHoldResult(false, "Contract ID is not a valid UUID", null);
        }

        ConsentContract contract = consentContractRepository.findById(contractId).orElse(null);
        if (contract == null) {
            return new EscrowHoldResult(false, "Consent contract not found", null);
        }

        requireContractOwner(contract, dsId);

        EscrowAccountDto escrow = escrowService.getEscrowByRequestId(contract.getRequestId()).orElse(null);
        if (escrow == null) {
            return new EscrowHoldResult(false, "Escrow account not found", null);
        }

        BigDecimal available = escrow.fundedAmount()
                .subtract(escrow.lockedAmount())
                .subtract(escrow.releasedAmount());
        BigDecimal holdAmount = contract.getCompensationAmount().min(available);
        if (holdAmount.compareTo(BigDecimal.ZERO) <= 0) {
            return new EscrowHoldResult(false, "No escrow funds available to hold", null);
        }

        escrowService.lockEscrow(escrow.id(), holdAmount);
        dispute.markEscrowHeld(escrow.id(), holdAmount, DisputeStatus.ESCROW_HELD.name());
        disputeRepository.save(dispute);

        return new EscrowHoldResult(true, "Escrow held successfully", holdAmount);
    }

    /**
     * Gets the escrow status for a dispute.
     */
    public EscrowStatus getEscrowStatus(String disputeId) {
        DisputeRecord dispute = findDispute(disputeId).orElse(null);
        if (dispute == null) {
            return new EscrowStatus(false, BigDecimal.ZERO, "Dispute not found");
        }

        boolean isHeld = DisputeStatus.ESCROW_HELD.name().equals(dispute.getStatus());
        return new EscrowStatus(isHeld, dispute.getEscrowAmount(),
                isHeld ? "Escrow is held" : "Escrow not held");
    }

    // ==================== Task 96.3: Dispute Resolution ====================

    /**
     * Resolves a dispute and executes the real escrow action.
     * Requirement 351.4: Release or refund escrow per decision.
     */
    @Transactional
    public ResolutionResult resolveDispute(String disputeId, ResolutionDecision decision, UUID dsId) {
        Objects.requireNonNull(disputeId, "Dispute ID cannot be null");
        Objects.requireNonNull(decision, "Decision cannot be null");

        DisputeRecord dispute = findDispute(disputeId).orElse(null);
        if (dispute == null) {
            return new ResolutionResult(false, "Dispute not found", null, null);
        }

        requireOwnedContract(dispute, dsId);

        DisputeStatus currentStatus = DisputeStatus.valueOf(dispute.getStatus());
        if (currentStatus == DisputeStatus.RESOLVED || currentStatus == DisputeStatus.CLOSED) {
            return new ResolutionResult(false, "Dispute already resolved", null, null);
        }

        EscrowActionResult escrowResult = executeEscrowAction(dispute, decision.escrowAction());
        if (!escrowResult.success()) {
            return new ResolutionResult(false, "Escrow action failed: " + escrowResult.message(), null, escrowResult);
        }

        Instant now = Instant.now();
        DisputeResolution resolution = new DisputeResolution(
                decision.outcome(),
                decision.reasoning(),
                decision.escrowAction(),
                decision.penaltyAmount(),
                decision.resolvedBy(),
                now
        );

        dispute.resolve(
                DisputeStatus.RESOLVED.name(),
                now,
                decision.outcome().name(),
                decision.reasoning(),
                decision.escrowAction().name(),
                decision.penaltyAmount(),
                decision.resolvedBy()
        );
        disputeRepository.save(dispute);

        return new ResolutionResult(
                true,
                "Dispute resolved successfully",
                resolution,
                escrowResult
        );
    }

    /**
     * Gets dispute details.
     */
    public Optional<Dispute> getDispute(String disputeId) {
        return findDispute(disputeId).map(this::toDispute);
    }

    /**
     * Gets disputes for a party.
     */
    public List<Dispute> getDisputesForParty(UUID partyId) {
        return disputeRepository.findByFiledByOrFiledAgainstOrderByFiledAtDesc(partyId, partyId)
                .stream()
                .map(this::toDispute)
                .toList();
    }

    /**
     * Gets evidence for a dispute.
     */
    public List<DisputeEvidence> getEvidence(String disputeId) {
        UUID id;
        try {
            id = UUID.fromString(disputeId);
        } catch (IllegalArgumentException e) {
            return List.of();
        }
        return evidenceRepository.findByDisputeIdOrderBySubmittedAtAsc(id)
                .stream()
                .map(this::toEvidence)
                .toList();
    }

    // ==================== Private Helper Methods ====================

    /**
     * Requires the authenticated DS (JWT subject) to own the consent contract
     * that the dispute belongs to. Fails closed when the contract cannot be resolved.
     */
    private ConsentContract requireOwnedContract(DisputeRecord dispute, UUID dsId) {
        UUID contractId;
        try {
            contractId = UUID.fromString(dispute.getContractId());
        } catch (IllegalArgumentException e) {
            throw new UnauthorizedDisputeAccessException("Not authorized to access this dispute");
        }
        ConsentContract contract = consentContractRepository.findById(contractId)
                .orElseThrow(() -> new UnauthorizedDisputeAccessException(
                        "Not authorized to access this dispute"));
        requireContractOwner(contract, dsId);
        return contract;
    }

    private void requireContractOwner(ConsentContract contract, UUID dsId) {
        if (dsId == null || !dsId.equals(contract.getDsId())) {
            throw new UnauthorizedDisputeAccessException("Not authorized to access this dispute");
        }
    }

    private Optional<DisputeRecord> findDispute(String disputeId) {
        UUID id;
        try {
            id = UUID.fromString(disputeId);
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
        return disputeRepository.findById(id);
    }

    private void validateDisputeRequest(DisputeRequest request) {
        if (request.contractId() == null || request.contractId().isBlank()) {
            throw new IllegalArgumentException("Contract ID is required");
        }
        if (request.filedBy() == null) {
            throw new IllegalArgumentException("Filed by is required");
        }
        if (request.filedAgainst() == null) {
            throw new IllegalArgumentException("Filed against is required");
        }
        if (request.disputeType() == null) {
            throw new IllegalArgumentException("Dispute type is required");
        }
        if (request.description() == null || request.description().isBlank()) {
            throw new IllegalArgumentException("Description is required");
        }
    }

    private Dispute toDispute(DisputeRecord d) {
        DisputeResolution resolution = null;
        if (d.getResolutionOutcome() != null) {
            resolution = new DisputeResolution(
                    ResolutionOutcome.valueOf(d.getResolutionOutcome()),
                    d.getResolutionReasoning(),
                    EscrowAction.valueOf(d.getResolutionEscrowAction()),
                    d.getResolutionPenaltyAmount() == null ? BigDecimal.ZERO : d.getResolutionPenaltyAmount(),
                    d.getResolvedBy(),
                    d.getResolvedAt()
            );
        }
        return new Dispute(
                d.getId().toString(),
                d.getContractId(),
                d.getCapsuleId(),
                d.getFiledBy(),
                d.getFiledAgainst(),
                DisputeType.valueOf(d.getDisputeType()),
                d.getDescription(),
                DisputeStatus.valueOf(d.getStatus()),
                d.getFiledAt(),
                d.getResolutionDeadline(),
                d.getResolvedAt(),
                resolution,
                d.getEscrowAmount()
        );
    }

    private DisputeEvidence toEvidence(DisputeEvidenceRecord e) {
        return new DisputeEvidence(
                e.getId().toString(),
                e.getDisputeId().toString(),
                e.getSubmittedBy(),
                EvidenceType.valueOf(e.getEvidenceType()),
                e.getDescription(),
                e.getDataHash(),
                e.getAttachmentUrl(),
                e.getSubmittedAt(),
                e.isVerified()
        );
    }

    private EscrowActionResult executeEscrowAction(DisputeRecord dispute, EscrowAction action) {
        if (action == null) {
            return new EscrowActionResult(false, "Escrow action is required", BigDecimal.ZERO);
        }
        if (action == EscrowAction.HOLD) {
            return new EscrowActionResult(true, "Escrow remains held", dispute.getEscrowAmount());
        }

        UUID escrowId = dispute.getEscrowAccountId();
        BigDecimal heldAmount = dispute.getEscrowAmount();
        if (escrowId == null || heldAmount == null || heldAmount.compareTo(BigDecimal.ZERO) <= 0) {
            return new EscrowActionResult(false, "Escrow is not held for this dispute", BigDecimal.ZERO);
        }

        try {
            EscrowAccountDto escrow = escrowService.getEscrow(escrowId);
            UUID dsId = escrow.requesterId().equals(dispute.getFiledBy())
                    ? dispute.getFiledAgainst()
                    : dispute.getFiledBy();

            return switch (action) {
                case RELEASE_TO_DS -> {
                    escrowService.releaseEscrow(escrowId, heldAmount, dsId);
                    yield new EscrowActionResult(true, "Escrow released to DS", heldAmount);
                }
                case REFUND_TO_REQUESTER -> {
                    escrowService.refundEscrow(escrowId, heldAmount, escrow.requesterId());
                    yield new EscrowActionResult(true, "Escrow refunded to requester", heldAmount);
                }
                case FORFEIT -> {
                    // The disputed holdback is taken from the DS and returned to the requester.
                    escrowService.refundEscrow(escrowId, heldAmount, escrow.requesterId());
                    yield new EscrowActionResult(true, "Escrow forfeited to requester", heldAmount);
                }
                case SPLIT -> {
                    BigDecimal releaseAmount = heldAmount.divide(BigDecimal.valueOf(2), 4, RoundingMode.DOWN);
                    BigDecimal refundAmount = heldAmount.subtract(releaseAmount);
                    if (releaseAmount.compareTo(BigDecimal.ZERO) > 0) {
                        escrowService.releaseEscrow(escrowId, releaseAmount, dsId);
                    }
                    if (refundAmount.compareTo(BigDecimal.ZERO) > 0) {
                        escrowService.refundEscrow(escrowId, refundAmount, escrow.requesterId());
                    }
                    yield new EscrowActionResult(true, "Escrow split between parties", releaseAmount);
                }
                case HOLD -> new EscrowActionResult(true, "Escrow remains held", heldAmount);
            };
        } catch (RuntimeException e) {
            // Roll back the transaction so a partial escrow move cannot commit.
            throw new IllegalStateException("Escrow action failed: " + e.getMessage(), e);
        }
    }

    // ==================== Inner Types ====================

    public record DisputeRequest(
            String contractId,
            String capsuleId,
            UUID filedBy,
            UUID filedAgainst,
            DisputeType disputeType,
            String description,
            List<EvidenceSubmission> initialEvidence
    ) {}

    public record EvidenceSubmission(
            UUID submittedBy,
            EvidenceType evidenceType,
            String description,
            String dataHash,
            String attachmentUrl
    ) {}

    public record Dispute(
            String id,
            String contractId,
            String capsuleId,
            UUID filedBy,
            UUID filedAgainst,
            DisputeType disputeType,
            String description,
            DisputeStatus status,
            Instant filedAt,
            Instant resolutionDeadline,
            Instant resolvedAt,
            DisputeResolution resolution,
            BigDecimal escrowAmount
    ) {}

    public record DisputeEvidence(
            String id,
            String disputeId,
            UUID submittedBy,
            EvidenceType evidenceType,
            String description,
            String dataHash,
            String attachmentUrl,
            Instant submittedAt,
            boolean verified
    ) {}

    public record DisputeResolution(
            ResolutionOutcome outcome,
            String reasoning,
            EscrowAction escrowAction,
            BigDecimal penaltyAmount,
            UUID resolvedBy,
            Instant resolvedAt
    ) {}

    public record ResolutionDecision(
            ResolutionOutcome outcome,
            String reasoning,
            EscrowAction escrowAction,
            BigDecimal penaltyAmount,
            UUID resolvedBy
    ) {}

    public enum DisputeType {
        DATA_QUALITY,
        NON_DELIVERY,
        UNAUTHORIZED_USE,
        PAYMENT_DISPUTE,
        CONTRACT_VIOLATION,
        PRIVACY_BREACH
    }

    public enum DisputeStatus {
        FILED,
        UNDER_REVIEW,
        ESCROW_HELD,
        AWAITING_EVIDENCE,
        RESOLVED,
        CLOSED,
        APPEALED
    }

    public enum EvidenceType {
        CAPSULE_HASH,
        CONTRACT_COPY,
        AUDIT_LOG,
        SCREENSHOT,
        COMMUNICATION,
        THIRD_PARTY_REPORT,
        OTHER
    }

    public enum ResolutionOutcome {
        FAVOR_DS,
        FAVOR_REQUESTER,
        SPLIT_DECISION,
        DISMISSED,
        SETTLED
    }

    public enum EscrowAction {
        RELEASE_TO_DS,
        REFUND_TO_REQUESTER,
        SPLIT,
        FORFEIT,
        HOLD
    }

    public record DisputeFilingResult(
            boolean success,
            String disputeId,
            String message,
            Instant resolutionDeadline
    ) {}

    public record EvidenceAddResult(
            boolean success,
            String evidenceId,
            String message
    ) {}

    public record EscrowHoldResult(
            boolean success,
            String message,
            BigDecimal heldAmount
    ) {}

    public record EscrowStatus(
            boolean isHeld,
            BigDecimal amount,
            String message
    ) {}

    public record ResolutionResult(
            boolean success,
            String message,
            DisputeResolution resolution,
            EscrowActionResult escrowResult
    ) {}

    public record EscrowActionResult(
            boolean success,
            String message,
            BigDecimal amount
    ) {}

    public static class UnauthorizedDisputeAccessException extends RuntimeException {
        public UnauthorizedDisputeAccessException(String message) { super(message); }
    }
}

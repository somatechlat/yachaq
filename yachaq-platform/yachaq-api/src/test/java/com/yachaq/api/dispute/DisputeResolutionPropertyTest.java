package com.yachaq.api.dispute;

import com.yachaq.api.YachaqApiApplication;
import com.yachaq.api.dispute.DisputeResolutionService.*;
import com.yachaq.api.escrow.EscrowRepository;
import com.yachaq.api.escrow.EscrowService;
import com.yachaq.core.domain.ConsentContract;
import com.yachaq.core.domain.DSProfile;
import com.yachaq.core.domain.EscrowAccount;
import com.yachaq.core.repository.ConsentContractRepository;
import com.yachaq.core.repository.DSProfileRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

import static org.assertj.core.api.Assertions.*;

/**
 * Tests for DisputeResolutionService against real PostgreSQL and the real EscrowService.
 *
 * Validates: Requirements 351.1, 351.2, 351.3, 351.4, 351.5
 */
@SpringBootTest(classes = YachaqApiApplication.class)
@ActiveProfiles("test")
@Transactional
class DisputeResolutionPropertyTest {

    @Autowired
    private DisputeResolutionService service;

    @Autowired
    private DSProfileRepository dsProfileRepository;

    @Autowired
    private ConsentContractRepository consentContractRepository;

    @Autowired
    private EscrowRepository escrowRepository;

    @Autowired
    private EscrowService escrowService;

    // ==================== Task 96.1: Dispute Filing Tests ====================

    @Test
    void fileDispute_createsDisputeSuccessfully() {
        DisputeRequest request = createValidDisputeRequest();

        DisputeFilingResult result = service.fileDispute(request);

        assertThat(result.success()).isTrue();
        assertThat(result.disputeId()).isNotNull();
        assertThat(result.resolutionDeadline()).isAfter(Instant.now());
    }

    @Test
    void fileDispute_setsCorrectStatus() {
        DisputeRequest request = createValidDisputeRequest();

        DisputeFilingResult result = service.fileDispute(request);
        Optional<Dispute> dispute = service.getDispute(result.disputeId());

        assertThat(dispute).isPresent();
        assertThat(dispute.get().status()).isEqualTo(DisputeStatus.FILED);
    }

    @Test
    void fileDispute_addsInitialEvidence() {
        DisputeRequest request = new DisputeRequest(
                "contract-1",
                "capsule-1",
                UUID.randomUUID(),
                UUID.randomUUID(),
                DisputeType.DATA_QUALITY,
                "Data quality issue",
                List.of(new EvidenceSubmission(
                        UUID.randomUUID(),
                        EvidenceType.CAPSULE_HASH,
                        "Hash mismatch",
                        "abc123",
                        null
                ))
        );

        DisputeFilingResult result = service.fileDispute(request);
        List<DisputeEvidence> evidence = service.getEvidence(result.disputeId());

        assertThat(evidence).hasSize(1);
        assertThat(evidence.get(0).evidenceType()).isEqualTo(EvidenceType.CAPSULE_HASH);
    }

    @Test
    void fileDispute_rejectsNullRequest() {
        assertThatThrownBy(() -> service.fileDispute(null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void fileDispute_rejectsMissingContractId() {
        DisputeRequest request = new DisputeRequest(
                null,
                "capsule-1",
                UUID.randomUUID(),
                UUID.randomUUID(),
                DisputeType.DATA_QUALITY,
                "Description",
                null
        );

        assertThatThrownBy(() -> service.fileDispute(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Contract ID");
    }

    @Test
    void addEvidence_addsToExistingDispute() {
        DisputeRequest request = createValidDisputeRequest();
        DisputeFilingResult filing = service.fileDispute(request);

        EvidenceSubmission evidence = new EvidenceSubmission(
                UUID.randomUUID(),
                EvidenceType.AUDIT_LOG,
                "Audit log showing issue",
                "hash456",
                "https://example.com/evidence"
        );

        EvidenceAddResult result = service.addEvidence(filing.disputeId(), evidence);

        assertThat(result.success()).isTrue();
        assertThat(result.evidenceId()).isNotNull();
        assertThat(service.getEvidence(filing.disputeId())).hasSize(1);
    }

    @Test
    void addEvidence_failsForNonexistentDispute() {
        EvidenceSubmission evidence = new EvidenceSubmission(
                UUID.randomUUID(),
                EvidenceType.AUDIT_LOG,
                "Evidence",
                "hash",
                null
        );

        EvidenceAddResult result = service.addEvidence("nonexistent", evidence);

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("not found");
    }

    // ==================== Task 96.2: Escrow Hold Tests ====================

    @Test
    void holdEscrow_holdsRealEscrowFunds() {
        HeldDispute held = createHeldDispute();

        EscrowStatus status = service.getEscrowStatus(held.disputeId());
        assertThat(status.isHeld()).isTrue();
        assertThat(status.amount()).isEqualByComparingTo(HOLD_AMOUNT);

        EscrowAccount account = escrowRepository.findById(held.escrowId()).orElseThrow();
        assertThat(account.getLockedAmount()).isEqualByComparingTo(HOLD_AMOUNT);
    }

    @Test
    void holdEscrow_updatesDisputeStatus() {
        HeldDispute held = createHeldDispute();
        Optional<Dispute> dispute = service.getDispute(held.disputeId());

        assertThat(dispute).isPresent();
        assertThat(dispute.get().status()).isEqualTo(DisputeStatus.ESCROW_HELD);
    }

    @Test
    void holdEscrow_failsWhenContractHasNoEscrow() {
        DisputeFilingResult filing = service.fileDispute(new DisputeRequest(
                "contract-1", "capsule-1",
                UUID.randomUUID(), UUID.randomUUID(),
                DisputeType.DATA_QUALITY, "No escrow", null));

        EscrowHoldResult result = service.holdEscrow(filing.disputeId(), UUID.randomUUID());

        assertThat(result.success()).isFalse();
        assertThat(result.heldAmount()).isNull();
    }

    @Test
    void holdEscrow_failsForNonexistentDispute() {
        EscrowHoldResult result = service.holdEscrow("nonexistent", UUID.randomUUID());

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("not found");
    }

    @Test
    void getEscrowStatus_reportsNotHeldBeforeHold() {
        DisputeFilingResult filing = service.fileDispute(createValidDisputeRequest());

        EscrowStatus status = service.getEscrowStatus(filing.disputeId());

        assertThat(status.isHeld()).isFalse();
    }

    // ==================== Task 96.3: Dispute Resolution Tests ====================

    @Test
    void resolveDispute_releasesEscrowToDs() {
        HeldDispute held = createHeldDispute();

        ResolutionDecision decision = new ResolutionDecision(
                ResolutionOutcome.FAVOR_DS,
                "Evidence supports DS claim",
                EscrowAction.RELEASE_TO_DS,
                BigDecimal.ZERO,
                UUID.randomUUID()
        );

        ResolutionResult result = service.resolveDispute(held.disputeId(), decision, held.dsId());

        assertThat(result.success()).isTrue();
        assertThat(result.resolution().outcome()).isEqualTo(ResolutionOutcome.FAVOR_DS);
        EscrowAccount account = escrowRepository.findById(held.escrowId()).orElseThrow();
        assertThat(account.getReleasedAmount()).isEqualByComparingTo(HOLD_AMOUNT);
        assertThat(account.getLockedAmount()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void resolveDispute_refundsEscrowToRequester() {
        HeldDispute held = createHeldDispute();

        ResolutionDecision decision = new ResolutionDecision(
                ResolutionOutcome.FAVOR_REQUESTER,
                "Requester claim valid",
                EscrowAction.REFUND_TO_REQUESTER,
                BigDecimal.ZERO,
                UUID.randomUUID()
        );

        ResolutionResult result = service.resolveDispute(held.disputeId(), decision, held.dsId());

        assertThat(result.success()).isTrue();
        Optional<Dispute> dispute = service.getDispute(held.disputeId());
        assertThat(dispute).isPresent();
        assertThat(dispute.get().status()).isEqualTo(DisputeStatus.RESOLVED);
        assertThat(dispute.get().resolvedAt()).isNotNull();

        EscrowAccount account = escrowRepository.findById(held.escrowId()).orElseThrow();
        assertThat(account.getRefundedAmount()).isEqualByComparingTo(HOLD_AMOUNT);
        assertThat(account.getFundedAmount()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void resolveDispute_splitsEscrow() {
        HeldDispute held = createHeldDispute();

        ResolutionDecision decision = new ResolutionDecision(
                ResolutionOutcome.SPLIT_DECISION,
                "Both parties share responsibility",
                EscrowAction.SPLIT,
                BigDecimal.ZERO,
                UUID.randomUUID()
        );

        ResolutionResult result = service.resolveDispute(held.disputeId(), decision, held.dsId());

        assertThat(result.success()).isTrue();
        assertThat(result.escrowResult().success()).isTrue();

        EscrowAccount account = escrowRepository.findById(held.escrowId()).orElseThrow();
        BigDecimal expectedRelease = HOLD_AMOUNT.divide(BigDecimal.valueOf(2));
        assertThat(account.getReleasedAmount()).isEqualByComparingTo(expectedRelease);
        assertThat(account.getRefundedAmount()).isEqualByComparingTo(HOLD_AMOUNT.subtract(expectedRelease));
    }

    @Test
    void resolveDispute_failsForAlreadyResolved() {
        HeldDispute held = createHeldDispute();

        ResolutionDecision decision = new ResolutionDecision(
                ResolutionOutcome.FAVOR_DS,
                "First resolution",
                EscrowAction.RELEASE_TO_DS,
                BigDecimal.ZERO,
                UUID.randomUUID()
        );

        service.resolveDispute(held.disputeId(), decision, held.dsId());
        ResolutionResult result = service.resolveDispute(held.disputeId(), decision, held.dsId());

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("already resolved");
    }

    @Test
    void resolveDispute_failsForNonexistentDispute() {
        ResolutionDecision decision = new ResolutionDecision(
                ResolutionOutcome.FAVOR_DS,
                "Reason",
                EscrowAction.RELEASE_TO_DS,
                BigDecimal.ZERO,
                UUID.randomUUID()
        );

        ResolutionResult result = service.resolveDispute("nonexistent", decision, UUID.randomUUID());

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("not found");
    }

    // ==================== Query Tests ====================

    @Test
    void getDisputesForParty_returnsFiledDisputes() {
        UUID partyId = UUID.randomUUID();
        DisputeRequest request = new DisputeRequest(
                "contract-1",
                "capsule-1",
                partyId,
                UUID.randomUUID(),
                DisputeType.DATA_QUALITY,
                "Description",
                null
        );

        service.fileDispute(request);
        List<Dispute> disputes = service.getDisputesForParty(partyId);

        assertThat(disputes).hasSize(1);
        assertThat(disputes.get(0).filedBy()).isEqualTo(partyId);
    }

    @Test
    void getDisputesForParty_returnsDisputesAgainst() {
        UUID partyId = UUID.randomUUID();
        DisputeRequest request = new DisputeRequest(
                "contract-1",
                "capsule-1",
                UUID.randomUUID(),
                partyId,
                DisputeType.DATA_QUALITY,
                "Description",
                null
        );

        service.fileDispute(request);
        List<Dispute> disputes = service.getDisputesForParty(partyId);

        assertThat(disputes).hasSize(1);
        assertThat(disputes.get(0).filedAgainst()).isEqualTo(partyId);
    }

    // ==================== Property Tests ====================

    @ParameterizedTest
    @EnumSource(DisputeType.class)
    void fileDispute_alwaysGeneratesUniqueId(DisputeType type) {
        DisputeRequest request1 = new DisputeRequest(
                "contract-1", "capsule-1",
                UUID.randomUUID(), UUID.randomUUID(),
                type, "Description 1", null
        );
        DisputeRequest request2 = new DisputeRequest(
                "contract-2", "capsule-2",
                UUID.randomUUID(), UUID.randomUUID(),
                type, "Description 2", null
        );

        DisputeFilingResult result1 = service.fileDispute(request1);
        DisputeFilingResult result2 = service.fileDispute(request2);

        assertThat(result1.disputeId()).isNotEqualTo(result2.disputeId());
    }

    @Test
    void resolveDispute_escrowActionMatchesOutcome() {
        for (ResolutionOutcome outcome : ResolutionOutcome.values()) {
            for (EscrowAction action : EscrowAction.values()) {
                HeldDispute held = createHeldDispute();
                ResolutionDecision decision = new ResolutionDecision(
                        outcome, "Reason", action, BigDecimal.ZERO, UUID.randomUUID()
                );

                ResolutionResult result = service.resolveDispute(held.disputeId(), decision, held.dsId());

                assertThat(result.success()).isTrue();
                assertThat(result.resolution().escrowAction()).isEqualTo(action);
            }
        }
    }

    @ParameterizedTest
    @EnumSource(EvidenceType.class)
    void addEvidence_cannotAddToResolvedDispute(EvidenceType type) {
        HeldDispute held = createHeldDispute();
        ResolutionDecision decision = new ResolutionDecision(
                ResolutionOutcome.DISMISSED, "Dismissed", EscrowAction.HOLD,
                BigDecimal.ZERO, UUID.randomUUID()
        );
        service.resolveDispute(held.disputeId(), decision, held.dsId());

        EvidenceSubmission evidence = new EvidenceSubmission(
                UUID.randomUUID(), type, "Late evidence", "hash", null
        );
        EvidenceAddResult result = service.addEvidence(held.disputeId(), evidence);

        assertThat(result.success()).isFalse();
    }

    // ==================== Helper Methods ====================

    private static final BigDecimal HOLD_AMOUNT = BigDecimal.valueOf(100);

    private record HeldDispute(String disputeId, UUID dsId, UUID requesterId,
                               UUID contractId, UUID escrowId) {}

    private DisputeRequest createValidDisputeRequest() {
        return new DisputeRequest(
                "contract-" + UUID.randomUUID(),
                "capsule-" + UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                DisputeType.DATA_QUALITY,
                "Test dispute description",
                null
        );
    }

    private HeldDispute createHeldDispute() {
        UUID requesterId = UUID.randomUUID();
        DSProfile ds = dsProfileRepository.save(new DSProfile(
                "dispute-ds-" + UUID.randomUUID(),
                DSProfile.DSAccountType.DS_IND));

        UUID requestId = UUID.randomUUID();
        ConsentContract contract = consentContractRepository.save(ConsentContract.create(
                ds.getId(),
                requesterId,
                requestId,
                "scope-" + UUID.randomUUID(),
                "purpose-" + UUID.randomUUID(),
                Instant.now(),
                Instant.now().plus(30, ChronoUnit.DAYS),
                HOLD_AMOUNT));

        EscrowAccount escrow = escrowRepository.save(EscrowAccount.create(requesterId, requestId));
        escrowService.fundEscrow(escrow.getId(), HOLD_AMOUNT, requesterId);

        DisputeFilingResult filing = service.fileDispute(new DisputeRequest(
                contract.getId().toString(),
                "capsule-" + UUID.randomUUID(),
                ds.getId(),
                requesterId,
                DisputeType.DATA_QUALITY,
                "Escrow-backed dispute",
                null));

        EscrowHoldResult hold = service.holdEscrow(filing.disputeId(), ds.getId());
        assertThat(hold.success()).as(hold.message()).isTrue();

        return new HeldDispute(filing.disputeId(), ds.getId(), requesterId,
                contract.getId(), escrow.getId());
    }

    // ==================== Ownership Tests ====================

    @Test
    void holdEscrow_deniesAnotherDs() {
        UUID requesterId = UUID.randomUUID();
        DSProfile ds = dsProfileRepository.save(new DSProfile(
                "dispute-owner-" + UUID.randomUUID(),
                DSProfile.DSAccountType.DS_IND));
        UUID requestId = UUID.randomUUID();
        ConsentContract contract = consentContractRepository.save(ConsentContract.create(
                ds.getId(), requesterId, requestId,
                "scope-" + UUID.randomUUID(), "purpose-" + UUID.randomUUID(),
                Instant.now(), Instant.now().plus(30, ChronoUnit.DAYS), HOLD_AMOUNT));
        EscrowAccount escrow = escrowRepository.save(EscrowAccount.create(requesterId, requestId));
        escrowService.fundEscrow(escrow.getId(), HOLD_AMOUNT, requesterId);

        DisputeFilingResult filing = service.fileDispute(new DisputeRequest(
                contract.getId().toString(), "capsule-" + UUID.randomUUID(),
                ds.getId(), requesterId, DisputeType.DATA_QUALITY, "Owned dispute", null));

        assertThatThrownBy(() -> service.holdEscrow(filing.disputeId(), UUID.randomUUID()))
                .isInstanceOf(DisputeResolutionService.UnauthorizedDisputeAccessException.class);

        EscrowAccount account = escrowRepository.findById(escrow.getId()).orElseThrow();
        assertThat(account.getLockedAmount()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(service.getDispute(filing.disputeId()).orElseThrow().status())
                .isEqualTo(DisputeStatus.FILED);
    }

    @Test
    void resolveDispute_deniesAnotherDs() {
        HeldDispute held = createHeldDispute();
        ResolutionDecision decision = new ResolutionDecision(
                ResolutionOutcome.FAVOR_DS, "Other DS tries to move funds",
                EscrowAction.RELEASE_TO_DS, BigDecimal.ZERO, UUID.randomUUID());

        assertThatThrownBy(() -> service.resolveDispute(held.disputeId(), decision, UUID.randomUUID()))
                .isInstanceOf(DisputeResolutionService.UnauthorizedDisputeAccessException.class);

        assertThat(service.getDispute(held.disputeId()).orElseThrow().status())
                .isEqualTo(DisputeStatus.ESCROW_HELD);
        EscrowAccount account = escrowRepository.findById(held.escrowId()).orElseThrow();
        assertThat(account.getLockedAmount()).isEqualByComparingTo(HOLD_AMOUNT);
        assertThat(account.getReleasedAmount()).isEqualByComparingTo(BigDecimal.ZERO);
    }
}

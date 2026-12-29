package com.yachaq.api.dispute;

import com.yachaq.api.dispute.DisputeResolutionService.*;
import com.yachaq.api.security.JwtAuthenticationFilter.AuthenticatedPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * REST API for dispute escrow actions.
 * The authenticated DS comes from the JWT subject. A DS can only hold or move
 * escrow for disputes on consent contracts it owns.
 */
@RestController
@RequestMapping("/api/v1/disputes")
public class DisputeController {

    private final DisputeResolutionService disputeService;

    public DisputeController(DisputeResolutionService disputeService) {
        this.disputeService = disputeService;
    }

    @PostMapping("/{disputeId}/hold-escrow")
    public ResponseEntity<EscrowHoldResult> holdEscrow(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @PathVariable String disputeId) {
        return ResponseEntity.ok(disputeService.holdEscrow(disputeId, principal.dsId()));
    }

    @PostMapping("/{disputeId}/resolve")
    public ResponseEntity<ResolutionResult> resolveDispute(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @PathVariable String disputeId,
            @RequestBody ResolveRequest request) {
        ResolutionDecision decision = new ResolutionDecision(
                request.outcome(),
                request.reasoning(),
                request.escrowAction(),
                request.penaltyAmount() == null ? BigDecimal.ZERO : request.penaltyAmount(),
                principal.dsId());
        return ResponseEntity.ok(disputeService.resolveDispute(disputeId, decision, principal.dsId()));
    }

    @ExceptionHandler(DisputeResolutionService.UnauthorizedDisputeAccessException.class)
    public ResponseEntity<ErrorResponse> handleAccessDenied(
            DisputeResolutionService.UnauthorizedDisputeAccessException e) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(new ErrorResponse("DISPUTE_403", e.getMessage()));
    }

    public record ResolveRequest(
            ResolutionOutcome outcome,
            String reasoning,
            EscrowAction escrowAction,
            BigDecimal penaltyAmount
    ) {}

    public record ErrorResponse(String code, String message) {}
}

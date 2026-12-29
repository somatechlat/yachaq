-- Dispute Resolution Schema
-- Validates: Requirements 351.1, 351.2, 351.3, 351.4, 351.5

CREATE TABLE disputes (
    id UUID PRIMARY KEY,
    contract_id VARCHAR(255) NOT NULL,
    capsule_id VARCHAR(255),
    filed_by UUID NOT NULL,
    filed_against UUID NOT NULL,
    dispute_type VARCHAR(40) NOT NULL CHECK (dispute_type IN (
        'DATA_QUALITY', 'NON_DELIVERY', 'UNAUTHORIZED_USE',
        'PAYMENT_DISPUTE', 'CONTRACT_VIOLATION', 'PRIVACY_BREACH')),
    description TEXT NOT NULL,
    status VARCHAR(30) NOT NULL CHECK (status IN (
        'FILED', 'UNDER_REVIEW', 'ESCROW_HELD', 'AWAITING_EVIDENCE',
        'RESOLVED', 'CLOSED', 'APPEALED')),
    filed_at TIMESTAMPTZ NOT NULL,
    resolution_deadline TIMESTAMPTZ NOT NULL,
    resolved_at TIMESTAMPTZ,
    resolution_outcome VARCHAR(30) CHECK (resolution_outcome IS NULL OR resolution_outcome IN (
        'FAVOR_DS', 'FAVOR_REQUESTER', 'SPLIT_DECISION', 'DISMISSED', 'SETTLED')),
    resolution_reasoning TEXT,
    resolution_escrow_action VARCHAR(30) CHECK (resolution_escrow_action IS NULL OR resolution_escrow_action IN (
        'RELEASE_TO_DS', 'REFUND_TO_REQUESTER', 'SPLIT', 'FORFEIT', 'HOLD')),
    resolution_penalty_amount DECIMAL(19,4),
    resolved_by UUID,
    escrow_account_id UUID REFERENCES escrow_accounts(id),
    escrow_amount DECIMAL(19,4) NOT NULL DEFAULT 0,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE INDEX idx_disputes_filed_by ON disputes(filed_by);
CREATE INDEX idx_disputes_filed_against ON disputes(filed_against);
CREATE INDEX idx_disputes_status ON disputes(status);
CREATE INDEX idx_disputes_contract ON disputes(contract_id);

CREATE TABLE dispute_evidence (
    id UUID PRIMARY KEY,
    dispute_id UUID NOT NULL REFERENCES disputes(id) ON DELETE CASCADE,
    submitted_by UUID NOT NULL,
    evidence_type VARCHAR(40) NOT NULL CHECK (evidence_type IN (
        'CAPSULE_HASH', 'CONTRACT_COPY', 'AUDIT_LOG', 'SCREENSHOT',
        'COMMUNICATION', 'THIRD_PARTY_REPORT', 'OTHER')),
    description TEXT,
    data_hash VARCHAR(128),
    attachment_url TEXT,
    submitted_at TIMESTAMPTZ NOT NULL,
    verified BOOLEAN NOT NULL DEFAULT FALSE,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE INDEX idx_dispute_evidence_dispute ON dispute_evidence(dispute_id);

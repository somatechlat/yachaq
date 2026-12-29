-- V20: Add optimistic locking version column to requester_reputation
-- Matches @Version in com.yachaq.core.domain.RequesterReputation

ALTER TABLE requester_reputation
    ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;

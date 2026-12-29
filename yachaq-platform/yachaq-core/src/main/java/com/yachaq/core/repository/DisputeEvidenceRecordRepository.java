package com.yachaq.core.repository;

import com.yachaq.core.domain.DisputeEvidenceRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface DisputeEvidenceRecordRepository extends JpaRepository<DisputeEvidenceRecord, UUID> {
    List<DisputeEvidenceRecord> findByDisputeIdOrderBySubmittedAtAsc(UUID disputeId);
}

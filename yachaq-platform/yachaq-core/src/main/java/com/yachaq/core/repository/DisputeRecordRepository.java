package com.yachaq.core.repository;

import com.yachaq.core.domain.DisputeRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface DisputeRecordRepository extends JpaRepository<DisputeRecord, UUID> {
    List<DisputeRecord> findByFiledByOrFiledAgainstOrderByFiledAtDesc(UUID filedBy, UUID filedAgainst);
}

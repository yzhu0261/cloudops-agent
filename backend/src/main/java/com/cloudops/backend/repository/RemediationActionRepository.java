package com.cloudops.backend.repository;

import com.cloudops.backend.entity.RemediationActionEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.UUID;
import com.cloudops.backend.enums.RemediationStatus;
import java.util.List;

public interface RemediationActionRepository extends JpaRepository<RemediationActionEntity, UUID> {

    /** Cooldown: was any action recorded for this function after the given time? */
    boolean existsByFunctionNameAndCreatedAtAfter(String functionName, Instant since);

    /** One proposal per anomaly event. */
    boolean existsByAnomalyEventId(UUID anomalyEventId);

    /** All proposals, newest first. */
    List<RemediationActionEntity> findAllByOrderByCreatedAtDesc();

    /** Proposals with one status, newest first. */
    List<RemediationActionEntity> findByStatusOrderByCreatedAtDesc(RemediationStatus status);
}
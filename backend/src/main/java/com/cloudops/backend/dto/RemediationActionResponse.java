package com.cloudops.backend.dto;

import com.cloudops.backend.enums.RemediationActionType;
import com.cloudops.backend.enums.RemediationStatus;

import java.time.Instant;
import java.util.UUID;

public record RemediationActionResponse(
        UUID id,
        UUID anomalyEventId,
        String functionName,
        RemediationActionType actionType,
        String aliasName,
        String fromVersion,
        String toVersion,
        RemediationStatus status,
        String reason,
        Instant createdAt,
        Instant decidedAt,
        String decidedBy,
        String decisionNote
) {}
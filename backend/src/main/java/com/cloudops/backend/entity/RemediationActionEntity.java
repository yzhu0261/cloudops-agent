package com.cloudops.backend.entity;

import com.cloudops.backend.enums.RemediationActionType;
import com.cloudops.backend.enums.RemediationStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "remediation_actions")
public class RemediationActionEntity {

    @Id
    private UUID id;

    @Column(name = "anomaly_event_id", nullable = false)
    private UUID anomalyEventId;

    @Column(name = "function_name", nullable = false, length = 128)
    private String functionName;

    @Enumerated(EnumType.STRING)
    @Column(name = "action_type", nullable = false, length = 32)
    private RemediationActionType actionType;

    @Column(name = "alias_name", nullable = false, length = 64)
    private String aliasName;

    @Column(name = "from_version", nullable = false, length = 16)
    private String fromVersion;

    @Column(name = "to_version", nullable = false, length = 16)
    private String toVersion;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private RemediationStatus status;

    @Column(name = "reason", nullable = false, columnDefinition = "TEXT")
    private String reason;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** Required by JPA. */
    protected RemediationActionEntity() {
    }

    public RemediationActionEntity(
            UUID anomalyEventId,
            String functionName,
            RemediationActionType actionType,
            String aliasName,
            String fromVersion,
            String toVersion,
            RemediationStatus status,
            String reason
    ) {
        this.id = UUID.randomUUID();
        this.anomalyEventId = anomalyEventId;
        this.functionName = functionName;
        this.actionType = actionType;
        this.aliasName = aliasName;
        this.fromVersion = fromVersion;
        this.toVersion = toVersion;
        this.status = status;
        this.reason = reason;
        this.createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public UUID getAnomalyEventId() { return anomalyEventId; }
    public String getFunctionName() { return functionName; }
    public RemediationActionType getActionType() { return actionType; }
    public String getAliasName() { return aliasName; }
    public String getFromVersion() { return fromVersion; }
    public String getToVersion() { return toVersion; }
    public RemediationStatus getStatus() { return status; }
    public String getReason() { return reason; }
    public Instant getCreatedAt() { return createdAt; }
}
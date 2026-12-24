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

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "decided_by", length = 64)
    private String decidedBy;

    @Column(name = "decision_note", columnDefinition = "TEXT")
    private String decisionNote;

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
    public Instant getDecidedAt() { return decidedAt; }
    public String getDecidedBy() { return decidedBy; }
    public String getDecisionNote() { return decisionNote; }

    /** A person approves the proposal. Only a DRY_RUN proposal can be approved. */
    public void approve(String decidedBy, String note) {
        decide(RemediationStatus.APPROVED, decidedBy, note);
    }

    /** A person rejects the proposal. Only a DRY_RUN proposal can be rejected. */
    public void reject(String decidedBy, String note) {
        decide(RemediationStatus.REJECTED, decidedBy, note);
    }

    private void decide(RemediationStatus newStatus, String decidedBy, String note) {
        if (status != RemediationStatus.DRY_RUN) {
            throw new IllegalStateException(
                    "Remediation " + id + " is already " + status + " and cannot be changed to " + newStatus);
        }
        if (decidedBy == null || decidedBy.isBlank()) {
            throw new IllegalArgumentException("decidedBy is required");
        }
        this.status = newStatus;
        this.decidedBy = decidedBy.trim();
        this.decisionNote = note;
        this.decidedAt = Instant.now();
    }
}
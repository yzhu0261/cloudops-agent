package com.cloudops.backend.remediation;

/** Whether to propose rolling an alias back, and why. */
public record RollbackDecision(
        boolean propose,
        String fromVersion,
        String toVersion,
        String reason
) {

    public static RollbackDecision propose(String fromVersion, String toVersion, String reason) {
        return new RollbackDecision(true, fromVersion, toVersion, reason);
    }

    public static RollbackDecision skip(String reason) {
        return new RollbackDecision(false, null, null, reason);
    }
}
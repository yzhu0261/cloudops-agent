package com.cloudops.backend.remediation;

import com.cloudops.backend.agent.InvestigationEvidence;
import com.cloudops.backend.agent.tool.DeploymentInfoResult;
import com.cloudops.backend.agent.tool.FunctionVersionInfo;
import com.cloudops.backend.agent.tool.WindowMetricsResult;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Set;

/**
 * Decides with fixed rules whether to propose a rollback. The model never decides this.
 * Every rule must pass; the first one that fails is the recorded reason.
 */
public class RollbackPolicy {

    /** Lambda's LastModified format, for example 2026-12-19T08:49:31.000+0000 */
    private static final DateTimeFormatter LAMBDA_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSZ");

    private final Set<String> allowedFunctions;
    private final Duration maxDeploymentAge;

    public RollbackPolicy(Set<String> allowedFunctions, Duration maxDeploymentAge) {
        this.allowedFunctions = allowedFunctions;
        this.maxDeploymentAge = maxDeploymentAge;
    }

    public RollbackDecision decide(
            String functionName,
            Instant windowStart,
            Instant windowEnd,
            InvestigationEvidence evidence,
            boolean recentActionExists
    ) {
        if (!allowedFunctions.contains(functionName)) {
            return RollbackDecision.skip(functionName + " is not in the remediation allowlist");
        }

        WindowMetricsResult metrics = evidence.metrics();
        if (metrics == null) {
            return RollbackDecision.skip("Metrics unavailable, so the errors cannot be confirmed");
        }
        if (metrics.errors() == null || metrics.errors() <= 0) {
            return RollbackDecision.skip("The window had no errors");
        }

        DeploymentInfoResult deployment = evidence.deployment();
        if (deployment == null) {
            return RollbackDecision.skip("Deployment history unavailable");
        }
        if (deployment.aliasVersion() == null) {
            return RollbackDecision.skip("The function is not served through an alias");
        }
        if (deployment.previousVersion() == null) {
            return RollbackDecision.skip("There is no previous version to roll back to");
        }

        String current = deployment.aliasVersion();
        Instant uploaded = uploadTime(deployment, current);
        if (uploaded == null) {
            return RollbackDecision.skip("The upload time of version " + current + " is unknown");
        }
        if (uploaded.isAfter(windowEnd)) {
            return RollbackDecision.skip("Version " + current
                    + " was uploaded after the anomaly window, so it cannot have caused it");
        }
        if (Duration.between(uploaded, windowStart).compareTo(maxDeploymentAge) > 0) {
            return RollbackDecision.skip("Version " + current + " was uploaded more than "
                    + maxDeploymentAge.toHours() + " hours before the errors; a recent deployment is unlikely to be the cause");
        }

        if (recentActionExists) {
            return RollbackDecision.skip("A remediation was already recorded for " + functionName
                    + " during the cooldown period");
        }

        long minutes = Math.max(0, Duration.between(uploaded, windowStart).toMinutes());
        return RollbackDecision.propose(current, deployment.previousVersion(),
                "Errors started about " + minutes + " minutes after version " + current
                        + " was uploaded, and version " + deployment.previousVersion() + " is available");
    }

    private static Instant uploadTime(DeploymentInfoResult deployment, String version) {
        for (FunctionVersionInfo info : deployment.recentVersions()) {
            if (version.equals(info.version()) && info.codeLastModified() != null) {
                try {
                    return OffsetDateTime.parse(info.codeLastModified(), LAMBDA_TIME).toInstant();
                } catch (DateTimeParseException e) {
                    return null;
                }
            }
        }
        return null;
    }
}
package com.cloudops.backend.remediation;

import com.cloudops.backend.agent.InvestigationEvidence;
import com.cloudops.backend.agent.tool.DeploymentInfoResult;
import com.cloudops.backend.agent.tool.FunctionVersionInfo;
import com.cloudops.backend.agent.tool.WindowMetricsResult;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RollbackPolicyTest {

    private static final String FN = "SaveWorkout";
    private static final Instant START = Instant.parse("2026-12-21T10:00:00Z");
    private static final Instant END = START.plusSeconds(300);

    private final RollbackPolicy policy = new RollbackPolicy(Set.of(FN), Duration.ofHours(24));

    private WindowMetricsResult metrics(double errors) {
        return new WindowMetricsResult(FN, START, END, 10.0, errors, 120.0, "OK");
    }

    /** live -> version 2 uploaded at the given time; version 1 exists unless noPrevious. */
    private DeploymentInfoResult deployment(String v2Uploaded, boolean noPrevious) {
        List<FunctionVersionInfo> versions = noPrevious
                ? List.of(new FunctionVersionInfo("2", v2Uploaded, "new"))
                : List.of(new FunctionVersionInfo("2", v2Uploaded, "new"),
                new FunctionVersionInfo("1", "2026-12-19T08:49:31.000+0000", "baseline"));
        return new DeploymentInfoResult(FN, "live", "2", noPrevious ? null : "1", versions, "OK");
    }

    private InvestigationEvidence evidence(WindowMetricsResult m, DeploymentInfoResult d) {
        return new InvestigationEvidence(m, null, null, null, d, null);
    }

    @Test
    void recentDeploymentFollowedByErrorsIsProposed() {
        // version 2 uploaded 20 minutes before the errors
        RollbackDecision decision = policy.decide(FN, START, END,
                evidence(metrics(5), deployment("2026-12-21T09:40:00.000+0000", false)), false);

        assertTrue(decision.propose());
        assertEquals("2", decision.fromVersion());
        assertEquals("1", decision.toVersion());
        assertTrue(decision.reason().contains("20 minutes"));
    }

    @Test
    void functionOutsideAllowlistIsSkipped() {
        RollbackDecision decision = policy.decide("GetNutrition", START, END,
                evidence(metrics(5), deployment("2026-12-21T09:40:00.000+0000", false)), false);

        assertFalse(decision.propose());
        assertTrue(decision.reason().contains("allowlist"));
    }

    @Test
    void windowWithoutErrorsIsSkipped() {
        RollbackDecision decision = policy.decide(FN, START, END,
                evidence(metrics(0), deployment("2026-12-21T09:40:00.000+0000", false)), false);

        assertFalse(decision.propose());
    }

    @Test
    void noPreviousVersionIsSkipped() {
        RollbackDecision decision = policy.decide(FN, START, END,
                evidence(metrics(5), deployment("2026-12-21T09:40:00.000+0000", true)), false);

        assertFalse(decision.propose());
        assertTrue(decision.reason().contains("no previous version"));
    }

    @Test
    void versionUploadedAfterTheWindowCannotBeTheCause() {
        RollbackDecision decision = policy.decide(FN, START, END,
                evidence(metrics(5), deployment("2026-12-21T11:00:00.000+0000", false)), false);

        assertFalse(decision.propose());
        assertTrue(decision.reason().contains("after the anomaly window"));
    }

    @Test
    void oldDeploymentIsNotBlamed() {
        // version 2 uploaded three days before the errors
        RollbackDecision decision = policy.decide(FN, START, END,
                evidence(metrics(5), deployment("2026-12-18T10:00:00.000+0000", false)), false);

        assertFalse(decision.propose());
        assertTrue(decision.reason().contains("24 hours"));
    }

    @Test
    void cooldownBlocksRepeatedRollback() {
        RollbackDecision decision = policy.decide(FN, START, END,
                evidence(metrics(5), deployment("2026-12-21T09:40:00.000+0000", false)), true);

        assertFalse(decision.propose());
        assertTrue(decision.reason().contains("cooldown"));
    }

    @Test
    void missingDeploymentHistoryIsSkipped() {
        RollbackDecision decision = policy.decide(FN, START, END,
                evidence(metrics(5), null), false);

        assertFalse(decision.propose());
        assertTrue(decision.reason().contains("Deployment history unavailable"));
    }
}
package com.cloudops.backend.remediation;

import com.cloudops.backend.agent.InvestigationEvidence;
import com.cloudops.backend.agent.tool.DeploymentInfoResult;
import com.cloudops.backend.agent.tool.FunctionVersionInfo;
import com.cloudops.backend.agent.tool.WindowMetricsResult;
import com.cloudops.backend.entity.AnomalyEventEntity;
import com.cloudops.backend.entity.RemediationActionEntity;
import com.cloudops.backend.enums.AnomalyMetric;
import com.cloudops.backend.enums.RemediationStatus;
import com.cloudops.backend.enums.Severity;
import com.cloudops.backend.repository.RemediationActionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RemediationPlannerTest {

    private static final String FN = "SaveWorkout";
    private static final Instant START = Instant.parse("2026-12-21T10:00:00Z");
    private static final Instant END = START.plusSeconds(300);

    private RemediationActionRepository repo;
    private RemediationPlanner planner;
    private AnomalyEventEntity event;

    @BeforeEach
    void setUp() {
        repo = mock(RemediationActionRepository.class);
        when(repo.save(any(RemediationActionEntity.class))).thenAnswer(i -> i.getArgument(0));
        planner = new RemediationPlanner(repo, List.of(FN), 24, 30, "live");
        event = new AnomalyEventEntity(FN, AnomalyMetric.ERROR_RATE, START, END,
                0.5, 0.0, 0.0, 0.0, Severity.WARNING, "test");
    }

    /** 10 invocations with the given errors; live -> version 2 uploaded 20 minutes earlier, version 1 available. */
    private InvestigationEvidence evidence(double errors) {
        WindowMetricsResult metrics = new WindowMetricsResult(FN, START, END, 10.0, errors, 120.0, "OK");
        DeploymentInfoResult deployment = new DeploymentInfoResult(FN, "live", "2", "1",
                List.of(new FunctionVersionInfo("2", "2026-12-21T09:40:00.000+0000", "new"),
                        new FunctionVersionInfo("1", "2026-12-19T08:49:31.000+0000", "baseline")),
                "OK");
        return new InvestigationEvidence(metrics, null, null, null, deployment, null);
    }

    @Test
    void proposalIsRecordedAsDryRun() {
        Optional<RemediationActionEntity> result = planner.plan(event, evidence(5));

        assertTrue(result.isPresent());
        ArgumentCaptor<RemediationActionEntity> captor =
                ArgumentCaptor.forClass(RemediationActionEntity.class);
        verify(repo).save(captor.capture());
        RemediationActionEntity saved = captor.getValue();
        assertEquals(RemediationStatus.DRY_RUN, saved.getStatus());
        assertEquals("live", saved.getAliasName());
        assertEquals("2", saved.getFromVersion());
        assertEquals("1", saved.getToVersion());
    }

    @Test
    void rejectedDecisionSavesNothing() {
        Optional<RemediationActionEntity> result = planner.plan(event, evidence(0));

        assertTrue(result.isEmpty());
        verify(repo, never()).save(any());
    }

    @Test
    void existingProposalForTheSameEventSavesNothing() {
        when(repo.existsByAnomalyEventId(event.getId())).thenReturn(true);

        assertTrue(planner.plan(event, evidence(5)).isEmpty());
        verify(repo, never()).save(any());
    }

    @Test
    void recentActionForTheFunctionBlocksANewProposal() {
        when(repo.existsByFunctionNameAndCreatedAtAfter(any(), any())).thenReturn(true);

        assertTrue(planner.plan(event, evidence(5)).isEmpty());
        verify(repo, never()).save(any());
    }

    @Test
    void missingEvidenceSavesNothing() {
        assertTrue(planner.plan(event, null).isEmpty());
        verify(repo, never()).save(any());
    }
}
package com.cloudops.backend.agent;

import com.cloudops.backend.agent.tool.ToolCallTracker;
import com.cloudops.backend.entity.AnomalyEventEntity;
import com.cloudops.backend.enums.AnomalyMetric;
import com.cloudops.backend.enums.InvestigationStatus;
import com.cloudops.backend.enums.Severity;
import com.cloudops.backend.remediation.RemediationPlanner;
import com.cloudops.backend.repository.AnomalyEventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class InvestigationSchedulerTest {

    private AnomalyEventRepository repo;
    private CloudOpsAgentService agentService;
    private InvestigationScheduler scheduler;
    private RemediationPlanner planner;

    @BeforeEach
    void setUp() {
        repo = mock(AnomalyEventRepository.class);
        agentService = mock(CloudOpsAgentService.class);
        planner = mock(RemediationPlanner.class);
        scheduler = new InvestigationScheduler(repo, agentService, planner);
    }

    private AnomalyEventEntity eventWithStatus(InvestigationStatus status) {
        AnomalyEventEntity event = new AnomalyEventEntity(
                "SaveWorkout", AnomalyMetric.ERROR_RATE,
                Instant.parse("2026-12-05T10:00:00Z"),
                Instant.parse("2026-12-05T10:05:00Z"),
                0.5, 0.0, 0.0, 50.0, Severity.CRITICAL, "test");
        event.setInvestigationStatus(status);
        return event;
    }

    // ---------- Startup recovery ----------

    @Test
    void interruptedInvestigationsAreReturnedToPending() {
        AnomalyEventEntity a = eventWithStatus(InvestigationStatus.IN_PROGRESS);
        AnomalyEventEntity b = eventWithStatus(InvestigationStatus.IN_PROGRESS);
        when(repo.findByInvestigationStatusOrderByDetectedAtAsc(InvestigationStatus.IN_PROGRESS))
                .thenReturn(List.of(a, b));

        scheduler.recoverInterruptedInvestigations();

        assertEquals(InvestigationStatus.PENDING, a.getInvestigationStatus());
        assertEquals(InvestigationStatus.PENDING, b.getInvestigationStatus());
        verify(repo, times(2)).save(any(AnomalyEventEntity.class));
    }

    @Test
    void nothingToRecoverSavesNothing() {
        when(repo.findByInvestigationStatusOrderByDetectedAtAsc(InvestigationStatus.IN_PROGRESS))
                .thenReturn(List.of());

        scheduler.recoverInterruptedInvestigations();

        verify(repo, never()).save(any(AnomalyEventEntity.class));
    }

    @Test
    void investigatePendingIsScheduledAndRecoveryRunsOnlyOnStartup() throws Exception {
        Method investigate = InvestigationScheduler.class.getMethod("investigatePending");
        Method recover = InvestigationScheduler.class.getMethod("recoverInterruptedInvestigations");

        assertNotNull(investigate.getAnnotation(Scheduled.class),
                "investigatePending must be @Scheduled");
        assertNull(recover.getAnnotation(Scheduled.class),
                "recovery must not run on a schedule");
        assertNotNull(recover.getAnnotation(EventListener.class),
                "recovery must run on ApplicationReadyEvent");
    }

    // ---------- Investigation outcomes ----------

    @Test
    void investigationWithEvidenceIsCompleted() {
        AnomalyEventEntity event = eventWithStatus(InvestigationStatus.PENDING);
        when(repo.findByInvestigationStatusOrderByDetectedAtAsc(InvestigationStatus.PENDING))
                .thenReturn(List.of(event));

        ToolCallTracker tracker = new ToolCallTracker();
        tracker.recordSuccess();
        when(agentService.investigateEvent(event))
                .thenReturn(new InvestigationResult("real metrics report", tracker, null));

        scheduler.investigatePending();

        assertEquals(InvestigationStatus.COMPLETED, event.getInvestigationStatus());
        assertEquals("real metrics report", event.getInvestigationReport());
        assertNull(event.getInvestigationError());
    }

    @Test
    void investigationWithoutEvidenceIsInconclusive() {
        AnomalyEventEntity event = eventWithStatus(InvestigationStatus.PENDING);
        when(repo.findByInvestigationStatusOrderByDetectedAtAsc(InvestigationStatus.PENDING))
                .thenReturn(List.of(event));

        ToolCallTracker tracker = new ToolCallTracker();
        tracker.recordFailure(new RuntimeException("Your session has expired"));
        when(agentService.investigateEvent(event))
                .thenReturn(new InvestigationResult("could not retrieve metrics", tracker, null));

        scheduler.investigatePending();

        assertEquals(InvestigationStatus.INCONCLUSIVE, event.getInvestigationStatus());
        assertEquals("could not retrieve metrics", event.getInvestigationReport());
        assertTrue(event.getInvestigationError().contains("0 succeeded, 1 failed"),
                "error should summarise the tool calls");
    }

    @Test
    void agentExceptionMarksInvestigationFailed() {
        AnomalyEventEntity event = eventWithStatus(InvestigationStatus.PENDING);
        when(repo.findByInvestigationStatusOrderByDetectedAtAsc(InvestigationStatus.PENDING))
                .thenReturn(List.of(event));
        when(agentService.investigateEvent(event))
                .thenThrow(new RuntimeException("Ollama is not running"));

        scheduler.investigatePending();

        assertEquals(InvestigationStatus.FAILED, event.getInvestigationStatus());
        assertNull(event.getInvestigationReport());
    }

    // ---------- Remediation planning ----------

    @Test
    void completedInvestigationIsPassedToTheRemediationPlanner() {
        AnomalyEventEntity event = eventWithStatus(InvestigationStatus.PENDING);
        when(repo.findByInvestigationStatusOrderByDetectedAtAsc(InvestigationStatus.PENDING))
                .thenReturn(List.of(event));
        ToolCallTracker tracker = new ToolCallTracker();
        tracker.recordSuccess();
        InvestigationEvidence evidence =
                new InvestigationEvidence(null, "n/a", null, "n/a", null, "n/a");
        when(agentService.investigateEvent(event))
                .thenReturn(new InvestigationResult("report", tracker, evidence));

        scheduler.investigatePending();

        verify(planner).plan(event, evidence);
    }

    @Test
    void inconclusiveInvestigationIsNotPlanned() {
        AnomalyEventEntity event = eventWithStatus(InvestigationStatus.PENDING);
        when(repo.findByInvestigationStatusOrderByDetectedAtAsc(InvestigationStatus.PENDING))
                .thenReturn(List.of(event));
        ToolCallTracker tracker = new ToolCallTracker();
        tracker.recordFailure(new RuntimeException("expired"));
        when(agentService.investigateEvent(event))
                .thenReturn(new InvestigationResult("no data", tracker, null));

        scheduler.investigatePending();

        verify(planner, never()).plan(any(), any());
    }

    @Test
    void plannerFailureDoesNotChangeACompletedInvestigation() {
        AnomalyEventEntity event = eventWithStatus(InvestigationStatus.PENDING);
        when(repo.findByInvestigationStatusOrderByDetectedAtAsc(InvestigationStatus.PENDING))
                .thenReturn(List.of(event));
        ToolCallTracker tracker = new ToolCallTracker();
        tracker.recordSuccess();
        when(agentService.investigateEvent(event))
                .thenReturn(new InvestigationResult("report", tracker, null));
        when(planner.plan(any(), any())).thenThrow(new RuntimeException("db down"));

        scheduler.investigatePending();

        assertEquals(InvestigationStatus.COMPLETED, event.getInvestigationStatus());
    }
}
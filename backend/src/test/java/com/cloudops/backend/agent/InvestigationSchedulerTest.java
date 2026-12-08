package com.cloudops.backend.agent;

import com.cloudops.backend.entity.AnomalyEventEntity;
import com.cloudops.backend.enums.AnomalyMetric;
import com.cloudops.backend.enums.InvestigationStatus;
import com.cloudops.backend.enums.Severity;
import com.cloudops.backend.repository.AnomalyEventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class InvestigationSchedulerTest {

    private AnomalyEventRepository repo;
    private InvestigationScheduler scheduler;

    @BeforeEach
    void setUp() {
        repo = mock(AnomalyEventRepository.class);
        scheduler = new InvestigationScheduler(repo, mock(CloudOpsAgentService.class));
    }

    private AnomalyEventEntity inProgressEvent() {
        AnomalyEventEntity event = new AnomalyEventEntity(
                "SaveWorkout", AnomalyMetric.ERROR_RATE,
                Instant.parse("2026-12-05T10:00:00Z"),
                Instant.parse("2026-12-05T10:05:00Z"),
                0.5, 0.0, 0.0, 50.0, Severity.CRITICAL, "test");
        event.setInvestigationStatus(InvestigationStatus.IN_PROGRESS);
        return event;
    }

    @Test
    void interruptedInvestigationsAreReturnedToPending() {
        AnomalyEventEntity a = inProgressEvent();
        AnomalyEventEntity b = inProgressEvent();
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
}
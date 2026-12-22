package com.cloudops.backend.agent;

import com.cloudops.backend.common.ErrorDescriber;
import com.cloudops.backend.entity.AnomalyEventEntity;
import com.cloudops.backend.enums.InvestigationStatus;
import com.cloudops.backend.remediation.RemediationPlanner;
import com.cloudops.backend.repository.AnomalyEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@ConditionalOnProperty(name = "cloudops.investigation.enabled", havingValue = "true")
public class InvestigationScheduler {

    private static final Logger log = LoggerFactory.getLogger(InvestigationScheduler.class);

    private final AnomalyEventRepository eventRepository;
    private final CloudOpsAgentService agentService;
    private final RemediationPlanner remediationPlanner;

    public InvestigationScheduler(
            AnomalyEventRepository eventRepository,
            CloudOpsAgentService agentService,
            RemediationPlanner remediationPlanner
    ) {
        this.eventRepository = eventRepository;
        this.agentService = agentService;
        this.remediationPlanner = remediationPlanner;
    }

    // Runs once at startup: no investigation is running yet in this process,
    // so every IN_PROGRESS event was interrupted by a previous shutdown.
    // Assumes a single application instance per database.
    @EventListener(ApplicationReadyEvent.class)
    public void recoverInterruptedInvestigations() {
        List<AnomalyEventEntity> stuck = eventRepository
                .findByInvestigationStatusOrderByDetectedAtAsc(InvestigationStatus.IN_PROGRESS);

        for (AnomalyEventEntity event : stuck) {
            event.setInvestigationStatus(InvestigationStatus.PENDING);
            eventRepository.save(event);
        }

        if (!stuck.isEmpty()) {
            log.warn("Recovered {} investigation(s) interrupted by a previous shutdown",
                    stuck.size());
        }
    }

    @Scheduled(
            initialDelay = 10000,
            fixedDelayString = "${cloudops.investigation.interval-ms:30000}"
    )
    public void investigatePending() {
        List<AnomalyEventEntity> pending = eventRepository
                .findByInvestigationStatusOrderByDetectedAtAsc(InvestigationStatus.PENDING);

        for (AnomalyEventEntity event : pending) {
            investigate(event);
        }
    }

    private void investigate(AnomalyEventEntity event) {
        event.setInvestigationStatus(InvestigationStatus.IN_PROGRESS);
        eventRepository.save(event);
        log.info("Investigation started for event {} ({} {})",
                event.getId(), event.getFunctionName(), event.getWindowStart());

        InvestigationResult result;
        try {
            result = agentService.investigateEvent(event);

            if (result.hasEvidence()) {
                event.markCompleted(result.report());
                eventRepository.save(event);
                log.info("Investigation completed for event {} ({}):\n{}",
                        event.getId(), result.tracker().summary(), result.report());
            } else {
                String reason = "No tool call returned data. " + result.tracker().summary();
                event.markInconclusive(result.report(), reason);
                eventRepository.save(event);
                log.warn("Investigation inconclusive for event {}: {}", event.getId(), reason);
                return;
            }
        } catch (Exception e) {
            event.markFailed(e.toString());
            eventRepository.save(event);
            log.error("Investigation failed for event {}: {}", event.getId(), e.getMessage());
            return;
        }

        // Only completed investigations are considered for remediation.
        // A planning failure is logged but never changes the investigation result.
        try {
            remediationPlanner.plan(event, result.evidence());
        } catch (Exception e) {
            log.error("Remediation planning failed for event {}: {}",
                    event.getId(), ErrorDescriber.describe(e));
        }
    }
}
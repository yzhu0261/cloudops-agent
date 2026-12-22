package com.cloudops.backend.remediation;

import com.cloudops.backend.agent.InvestigationEvidence;
import com.cloudops.backend.entity.AnomalyEventEntity;
import com.cloudops.backend.entity.RemediationActionEntity;
import com.cloudops.backend.enums.RemediationActionType;
import com.cloudops.backend.enums.RemediationStatus;
import com.cloudops.backend.repository.RemediationActionRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * After an investigation completes, decides with RollbackPolicy whether to propose a rollback.
 * DRY_RUN only: a proposal is recorded in remediation_actions; nothing in AWS is changed.
 */
@Component
public class RemediationPlanner {

    private static final Logger log = LoggerFactory.getLogger(RemediationPlanner.class);

    private final RemediationActionRepository repository;
    private final RollbackPolicy policy;
    private final Duration cooldown;
    private final String aliasName;

    public RemediationPlanner(
            RemediationActionRepository repository,
            @Value("${cloudops.remediation.functions:}") List<String> functions,
            @Value("${cloudops.remediation.max-deployment-age-hours:24}") long maxDeploymentAgeHours,
            @Value("${cloudops.remediation.cooldown-minutes:30}") long cooldownMinutes,
            @Value("${cloudops.deployment.alias:live}") String aliasName
    ) {
        Set<String> allowed = functions.stream()
                .map(String::trim)
                .filter(f -> !f.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
        this.repository = repository;
        this.policy = new RollbackPolicy(allowed, Duration.ofHours(maxDeploymentAgeHours));
        this.cooldown = Duration.ofMinutes(cooldownMinutes);
        this.aliasName = aliasName;
    }

    public Optional<RemediationActionEntity> plan(AnomalyEventEntity event, InvestigationEvidence evidence) {
        if (evidence == null) {
            log.info("Remediation not proposed for event {}: no evidence", event.getId());
            return Optional.empty();
        }
        if (repository.existsByAnomalyEventId(event.getId())) {
            log.info("Remediation not proposed for event {}: a proposal already exists", event.getId());
            return Optional.empty();
        }

        boolean recentAction = repository.existsByFunctionNameAndCreatedAtAfter(
                event.getFunctionName(), Instant.now().minus(cooldown));

        RollbackDecision decision = policy.decide(
                event.getFunctionName(), event.getWindowStart(), event.getWindowEnd(),
                evidence, recentAction);

        if (!decision.propose()) {
            log.info("Remediation not proposed for event {}: {}", event.getId(), decision.reason());
            return Optional.empty();
        }

        RemediationActionEntity action = repository.save(new RemediationActionEntity(
                event.getId(),
                event.getFunctionName(),
                RemediationActionType.ROLLBACK_ALIAS,
                aliasName,
                decision.fromVersion(),
                decision.toVersion(),
                RemediationStatus.DRY_RUN,
                decision.reason()
        ));

        log.warn("DRY RUN: would roll back {} alias '{}' from version {} to {} ({})",
                event.getFunctionName(), aliasName, decision.fromVersion(), decision.toVersion(),
                decision.reason());
        return Optional.of(action);
    }
}
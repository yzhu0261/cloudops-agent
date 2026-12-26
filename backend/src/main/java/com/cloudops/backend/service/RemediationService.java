package com.cloudops.backend.service;

import com.cloudops.backend.dto.RemediationActionResponse;
import com.cloudops.backend.dto.RemediationDecisionRequest;
import com.cloudops.backend.entity.RemediationActionEntity;
import com.cloudops.backend.enums.RemediationStatus;
import com.cloudops.backend.repository.RemediationActionRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Service
public class RemediationService {

    private static final Logger log = LoggerFactory.getLogger(RemediationService.class);

    private final RemediationActionRepository repository;

    public RemediationService(RemediationActionRepository repository) {
        this.repository = repository;
    }

    public List<RemediationActionResponse> findAll(RemediationStatus status) {
        List<RemediationActionEntity> actions = status == null
                ? repository.findAllByOrderByCreatedAtDesc()
                : repository.findByStatusOrderByCreatedAtDesc(status);
        return actions.stream().map(RemediationService::toResponse).toList();
    }

    public RemediationActionResponse findById(UUID id) {
        return toResponse(load(id));
    }

    @Transactional
    public RemediationActionResponse approve(UUID id, RemediationDecisionRequest request) {
        RemediationActionEntity action = load(id);
        try {
            action.approve(request.decidedBy(), request.note());
        } catch (IllegalStateException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, e.getMessage());
        }
        log.warn("Remediation {} APPROVED by {}: roll back {} alias '{}' from version {} to {}",
                id, action.getDecidedBy(), action.getFunctionName(), action.getAliasName(),
                action.getFromVersion(), action.getToVersion());
        return toResponse(action);
    }

    @Transactional
    public RemediationActionResponse reject(UUID id, RemediationDecisionRequest request) {
        RemediationActionEntity action = load(id);
        try {
            action.reject(request.decidedBy(), request.note());
        } catch (IllegalStateException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, e.getMessage());
        }
        log.info("Remediation {} REJECTED by {}", id, action.getDecidedBy());
        return toResponse(action);
    }

    private RemediationActionEntity load(UUID id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Remediation not found"));
    }

    private static RemediationActionResponse toResponse(RemediationActionEntity a) {
        return new RemediationActionResponse(
                a.getId(), a.getAnomalyEventId(), a.getFunctionName(), a.getActionType(),
                a.getAliasName(), a.getFromVersion(), a.getToVersion(), a.getStatus(),
                a.getReason(), a.getCreatedAt(), a.getDecidedAt(), a.getDecidedBy(),
                a.getDecisionNote());
    }
}
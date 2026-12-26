package com.cloudops.backend.controller;

import com.cloudops.backend.dto.RemediationActionResponse;
import com.cloudops.backend.dto.RemediationDecisionRequest;
import com.cloudops.backend.enums.RemediationStatus;
import com.cloudops.backend.service.RemediationService;
import jakarta.validation.Valid;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/remediations")
public class RemediationController {

    private final RemediationService remediationService;

    public RemediationController(RemediationService remediationService) {
        this.remediationService = remediationService;
    }

    @GetMapping
    public List<RemediationActionResponse> findAll(
            @RequestParam(required = false) RemediationStatus status) {
        return remediationService.findAll(status);
    }

    @GetMapping("/{id}")
    public RemediationActionResponse findById(@PathVariable UUID id) {
        return remediationService.findById(id);
    }

    @PostMapping("/{id}/approve")
    public RemediationActionResponse approve(
            @PathVariable UUID id,
            @Valid @RequestBody RemediationDecisionRequest request) {
        return remediationService.approve(id, request);
    }

    @PostMapping("/{id}/reject")
    public RemediationActionResponse reject(
            @PathVariable UUID id,
            @Valid @RequestBody RemediationDecisionRequest request) {
        return remediationService.reject(id, request);
    }
}
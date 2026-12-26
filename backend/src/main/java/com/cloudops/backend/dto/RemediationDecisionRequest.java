package com.cloudops.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RemediationDecisionRequest(
        @NotBlank @Size(max = 64) String decidedBy,
        @Size(max = 500) String note
) {}
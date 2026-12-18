package com.cloudops.backend.agent.tool;

/** One Lambda error, reduced to what is useful for diagnosis. Sensitive values are already redacted. */
public record ErrorLogEntry(
        String timestamp,
        String requestId,
        String errorType,
        String errorMessage,
        String codeLocation
) {
}
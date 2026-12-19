package com.cloudops.backend.agent.tool;

import java.time.Instant;
import java.util.List;

/** Error log lines found for one Lambda function in one 5-minute window. */
public record ErrorLogsResult(
        String functionName,
        Instant windowStart,
        Instant windowEnd,
        int errorLinesFound,
        boolean moreNotShown,
        List<ErrorLogEntry> errors,
        String note
) {
}
package com.cloudops.backend.agent.tool;

import com.cloudops.backend.monitoring.MetricWindow;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.cloudwatchlogs.CloudWatchLogsClient;
import software.amazon.awssdk.services.cloudwatchlogs.model.FilterLogEventsRequest;
import software.amazon.awssdk.services.cloudwatchlogs.model.FilteredLogEvent;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

@Component
public class CloudWatchLogsTools {

    private static final Logger log = LoggerFactory.getLogger(CloudWatchLogsTools.class);

    /** Error lines returned to the model, to keep its input short. */
    private static final int MAX_ENTRIES = 5;

    /** Stop reading after this many matching lines, to bound cost and time. */
    private static final int MAX_SCANNED = 50;

    /** Lambda error lines, and the message Lambda writes when a function times out. */
    private static final String ERROR_FILTER = "?ERROR ?\"Task timed out\"";

    /** Lambda function names: letters, digits, hyphens and underscores only. */
    private static final Pattern FUNCTION_NAME = Pattern.compile("[A-Za-z0-9_-]{1,64}");

    private final CloudWatchLogsClient logsClient;

    public CloudWatchLogsTools(CloudWatchLogsClient logsClient) {
        this.logsClient = logsClient;
    }

    @Tool(
            name = "get_lambda_error_logs",
            description = "Retrieve the ERROR log lines a Lambda function wrote during one specific " +
                    "5-minute window: error type, error message and the code location that failed. " +
                    "Use this to find out WHY errors happened. Sensitive values are redacted."
    )
    public ErrorLogsResult getLambdaErrorLogs(
            @ToolParam(description = "AWS Lambda function name")
            String functionName,

            @ToolParam(description = "Start of the 5-minute window, UTC ISO-8601, " +
                    "for example 2026-11-18T12:50:00Z. Must fall on a 5-minute boundary.")
            String windowStart,

            ToolContext toolContext
    ) {
        log.info("[AGENT TOOL] get_lambda_error_logs called: {} / {}", functionName, windowStart);
        ToolCallTracker tracker = trackerOf(toolContext);

        try {
            if (functionName == null || !FUNCTION_NAME.matcher(functionName).matches()) {
                throw new IllegalArgumentException(
                        "functionName must contain only letters, digits, hyphens and underscores"
                );
            }

            Instant start = parseWindowStart(windowStart);
            Instant end = start.plusSeconds(MetricWindow.PERIOD_SECONDS);

            FilterLogEventsRequest request = FilterLogEventsRequest.builder()
                    .logGroupName("/aws/lambda/" + functionName)
                    .startTime(start.toEpochMilli())
                    .endTime(end.toEpochMilli())
                    .filterPattern(ERROR_FILTER)
                    .build();

            List<ErrorLogEntry> entries = new ArrayList<>();
            int found = 0;
            for (FilteredLogEvent event : logsClient.filterLogEventsPaginator(request).events()) {
                found++;
                if (entries.size() < MAX_ENTRIES) {
                    entries.add(LambdaErrorLogParser.parse(event.message()));
                }
                if (found >= MAX_SCANNED) {
                    break;
                }
            }

            String note = found == 0
                    ? "NO_ERROR_LOGS: the function wrote no ERROR lines in this window"
                    : "OK";

            record(tracker, null);
            log.info("[AGENT TOOL] get_lambda_error_logs succeeded: {} error line(s)", found);

            return new ErrorLogsResult(
                    functionName, start, end, found, found > entries.size(), entries, note
            );
        } catch (RuntimeException e) {
            record(tracker, e);
            log.warn("[AGENT TOOL] get_lambda_error_logs failed: {}", e.getMessage());
            throw e;
        }
    }

    private static Instant parseWindowStart(String windowStart) {
        Instant start;
        try {
            start = Instant.parse(windowStart);
        } catch (DateTimeParseException | NullPointerException e) {
            throw new IllegalArgumentException(
                    "windowStart must be UTC ISO-8601, for example 2026-11-18T12:50:00Z"
            );
        }
        if (start.getEpochSecond() % MetricWindow.PERIOD_SECONDS != 0) {
            throw new IllegalArgumentException(
                    "windowStart must fall on a 5-minute boundary, for example 12:50:00 or 12:55:00"
            );
        }
        return start;
    }

    private static ToolCallTracker trackerOf(ToolContext toolContext) {
        if (toolContext == null || toolContext.getContext() == null) {
            return null;
        }
        Object value = toolContext.getContext().get(ToolCallTracker.CONTEXT_KEY);
        return value instanceof ToolCallTracker tracker ? tracker : null;
    }

    private static void record(ToolCallTracker tracker, RuntimeException error) {
        if (tracker == null) {
            return;
        }
        if (error == null) {
            tracker.recordSuccess();
        } else {
            tracker.recordFailure(error);
        }
    }
}
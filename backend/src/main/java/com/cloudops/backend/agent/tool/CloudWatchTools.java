package com.cloudops.backend.agent.tool;

import com.cloudops.backend.dto.CloudWatchMetricResponse;
import com.cloudops.backend.monitoring.LambdaWindowMetrics;
import com.cloudops.backend.monitoring.MetricWindow;
import com.cloudops.backend.service.CloudWatchMetricService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;

@Component
public class CloudWatchTools {

    private static final Logger log = LoggerFactory.getLogger(CloudWatchTools.class);

    private final CloudWatchMetricService metricService;

    public CloudWatchTools(CloudWatchMetricService metricService) {
        this.metricService = metricService;
    }

    @Tool(
            name = "get_lambda_metrics",
            description = "Retrieve real AWS CloudWatch metrics for a Lambda function. " +
                    "Supported metrics: Invocations, Errors, Duration."
    )
    public List<CloudWatchMetricResponse> getLambdaMetrics(
            @ToolParam(description = "AWS Lambda function name")
            String functionName,

            @ToolParam(description = "Invocations, Errors or Duration")
            String metricName,

            ToolContext toolContext
    ) {
        log.info("[AGENT TOOL] get_lambda_metrics called: {} / {}", functionName, metricName);
        ToolCallTracker tracker = trackerOf(toolContext);

        try {
            List<CloudWatchMetricResponse> result = metricService.getMetrics(functionName, metricName);
            record(tracker, null);
            log.info("[AGENT TOOL] get_lambda_metrics succeeded: {} data points", result.size());
            return result;
        } catch (RuntimeException e) {
            record(tracker, e);
            log.warn("[AGENT TOOL] get_lambda_metrics failed: {}", e.getMessage());
            throw e;
        }
    }

    @Tool(
            name = "get_lambda_window_metrics",
            description = "Retrieve real AWS CloudWatch metrics (Invocations, Errors, average Duration in ms) " +
                    "for one specific 5-minute window of a Lambda function. " +
                    "Use this to check what actually happened during an anomaly window."
    )
    public WindowMetricsResult getLambdaWindowMetrics(
            @ToolParam(description = "AWS Lambda function name")
            String functionName,

            @ToolParam(description = "Start of the 5-minute window, UTC ISO-8601, " +
                    "for example 2026-11-18T12:50:00Z. Must fall on a 5-minute boundary.")
            String windowStart,

            ToolContext toolContext
    ) {
        log.info("[AGENT TOOL] get_lambda_window_metrics called: {} / {}", functionName, windowStart);
        ToolCallTracker tracker = trackerOf(toolContext);

        try {
            Instant start;
            try {
                start = Instant.parse(windowStart);
            } catch (DateTimeParseException e) {
                throw new IllegalArgumentException(
                        "windowStart must be UTC ISO-8601, for example 2026-11-18T12:50:00Z"
                );
            }

            if (start.getEpochSecond() % MetricWindow.PERIOD_SECONDS != 0) {
                throw new IllegalArgumentException(
                        "windowStart must fall on a 5-minute boundary, for example 12:50:00 or 12:55:00"
                );
            }

            MetricWindow window =
                    new MetricWindow(start, start.plusSeconds(MetricWindow.PERIOD_SECONDS));
            LambdaWindowMetrics m = metricService.fetchWindow(functionName, window);

            String note = m.hasNoData()
                    ? "NO_DATA: CloudWatch returned no data points, usually meaning the function was not invoked in this window"
                    : "OK";

            record(tracker, null);
            log.info("[AGENT TOOL] get_lambda_window_metrics succeeded: {}", note);

            return new WindowMetricsResult(
                    functionName, window.start(), window.end(),
                    m.invocations(), m.errors(), m.avgDurationMs(), note
            );
        } catch (RuntimeException e) {
            record(tracker, e);
            log.warn("[AGENT TOOL] get_lambda_window_metrics failed: {}", e.getMessage());
            throw e;
        }
    }

    /** Returns the tracker for this investigation, or null for manual calls without one. */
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
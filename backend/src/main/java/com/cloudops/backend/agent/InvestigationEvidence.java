package com.cloudops.backend.agent;

import com.cloudops.backend.agent.tool.DeploymentInfoResult;
import com.cloudops.backend.agent.tool.ErrorLogsResult;
import com.cloudops.backend.agent.tool.WindowMetricsResult;

/**
 * Evidence collected by code for one anomaly, before the model analyses it.
 * For each item, either the result is present or the "unavailable" field says why not.
 */
public record InvestigationEvidence(
        WindowMetricsResult metrics,
        String metricsUnavailable,
        ErrorLogsResult errorLogs,
        String errorLogsUnavailable,
        DeploymentInfoResult deployment,
        String deploymentUnavailable
) {
}
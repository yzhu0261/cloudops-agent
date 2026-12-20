package com.cloudops.backend.agent;

import com.cloudops.backend.agent.tool.CloudWatchLogsTools;
import com.cloudops.backend.agent.tool.CloudWatchTools;
import com.cloudops.backend.agent.tool.DeploymentInfoResult;
import com.cloudops.backend.agent.tool.ErrorLogsResult;
import com.cloudops.backend.agent.tool.LambdaDeploymentTools;
import com.cloudops.backend.agent.tool.ToolCallTracker;
import com.cloudops.backend.agent.tool.WindowMetricsResult;
import com.cloudops.backend.common.ErrorDescriber;
import com.cloudops.backend.entity.AnomalyEventEntity;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Collects the evidence for an anomaly with fixed rules, so that no evidence is skipped
 * because the model forgot to call a tool:
 * 1. Always read the window metrics.
 * 2. If the window had errors, or the metrics could not be read, also read the error logs
 *    and the deployment history.
 */
@Component
public class EvidenceCollector {

    private static final String NOT_NEEDED = "Not collected: the window had no errors";

    private final CloudWatchTools metricsTools;
    private final CloudWatchLogsTools logsTools;
    private final LambdaDeploymentTools deploymentTools;

    public EvidenceCollector(
            CloudWatchTools metricsTools,
            CloudWatchLogsTools logsTools,
            LambdaDeploymentTools deploymentTools
    ) {
        this.metricsTools = metricsTools;
        this.logsTools = logsTools;
        this.deploymentTools = deploymentTools;
    }

    public InvestigationEvidence collect(AnomalyEventEntity event, ToolCallTracker tracker) {
        // The tools record their outcome on the tracker found in this context
        ToolContext context = new ToolContext(Map.of(ToolCallTracker.CONTEXT_KEY, tracker));
        String functionName = event.getFunctionName();
        String windowStart = event.getWindowStart().toString();

        WindowMetricsResult metrics = null;
        String metricsUnavailable = null;
        try {
            metrics = metricsTools.getLambdaWindowMetrics(functionName, windowStart, context);
        } catch (RuntimeException e) {
            metricsUnavailable = "Metrics unavailable: " + ErrorDescriber.describe(e);
        }

        boolean hadErrors = metrics != null && metrics.errors() != null && metrics.errors() > 0;
        boolean errorsUnknown = metrics == null;
        if (!hadErrors && !errorsUnknown) {
            return new InvestigationEvidence(metrics, null, null, NOT_NEEDED, null, NOT_NEEDED);
        }

        ErrorLogsResult errorLogs = null;
        String errorLogsUnavailable = null;
        try {
            errorLogs = logsTools.getLambdaErrorLogs(functionName, windowStart, context);
        } catch (RuntimeException e) {
            errorLogsUnavailable = "Error logs unavailable: " + ErrorDescriber.describe(e);
        }

        DeploymentInfoResult deployment = null;
        String deploymentUnavailable = null;
        try {
            deployment = deploymentTools.getLambdaDeploymentInfo(functionName, context);
        } catch (RuntimeException e) {
            deploymentUnavailable = "Deployment info unavailable: " + ErrorDescriber.describe(e);
        }

        return new InvestigationEvidence(
                metrics, metricsUnavailable,
                errorLogs, errorLogsUnavailable,
                deployment, deploymentUnavailable
        );
    }
}
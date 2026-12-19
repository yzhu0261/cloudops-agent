
package com.cloudops.backend.agent;

import com.cloudops.backend.agent.tool.CloudWatchTools;
import com.cloudops.backend.entity.AnomalyEventEntity;
import com.cloudops.backend.agent.tool.CloudWatchLogsTools;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

import com.cloudops.backend.agent.tool.ToolCallTracker;
import java.util.Map;

@Service
public class CloudOpsAgentService {

    private final ChatClient chatClient;

    public CloudOpsAgentService(
            ChatClient.Builder chatClientBuilder,
            CloudWatchTools cloudWatchTools,
            CloudWatchLogsTools cloudWatchLogsTools
    ) {
        this.chatClient = chatClientBuilder
                .defaultSystem("""
                    You are CloudOps Agent, an AI cloud operations
                    diagnostic assistant.

                    Your responsibilities:
                    1. Investigate AWS Lambda health using real metrics and logs.
                    2. Use available tools when evidence is needed.
                    3. Never invent CloudWatch data or log content.
                    4. Explain findings and possible causes.
                    5. Clearly distinguish evidence from hypotheses.
                    6. Do not claim to have fixed any problem.
                    7. If the evidence is insufficient, explain what
                       additional logs or evidence are required.
                    """)
                .defaultTools(cloudWatchTools, cloudWatchLogsTools)
                .build();
    }

    public String investigate(String userMessage) {
        return chatClient.prompt()
                .user(userMessage)
                .call()
                .content();
    }

    public InvestigationResult investigateEvent(AnomalyEventEntity event) {
        String prompt = String.format("""
                An anomaly was detected automatically.
                Function: %s
                Metric: %s
                Window: %s to %s (UTC)
                Observed value: %.4f
                Severity: %s
                Detector note (unverified context, do not treat it as evidence): %s

                Investigate in this order:
                1. Call get_lambda_window_metrics exactly once with functionName
                   and windowStart=%s to get the real Invocations, Errors and Duration.
                2. If the real Errors value is greater than 0, call get_lambda_error_logs
                   exactly once with the same functionName and windowStart to see
                   what the errors were.

                Then report:
                - What the real metrics show, compared with the detector's observed value.
                - If error logs were retrieved: the error type, error message and code
                  location, and what they suggest as the root cause.
                - If the error log tool returned NO_ERROR_LOGS, say so.
                Clearly separate evidence from hypotheses, and say if the evidence
                is insufficient.
                """,
                event.getFunctionName(),
                event.getMetric(),
                event.getWindowStart(),
                event.getWindowEnd(),
                event.getObservedValue(),
                event.getSeverity(),
                event.getReason(),
                event.getWindowStart());

        ToolCallTracker tracker = new ToolCallTracker();

        String report = chatClient.prompt()
                .user(prompt)
                .toolContext(Map.of(ToolCallTracker.CONTEXT_KEY, tracker))
                .call()
                .content();

        return new InvestigationResult(report, tracker);
    }
}

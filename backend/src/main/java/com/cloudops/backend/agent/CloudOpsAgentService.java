package com.cloudops.backend.agent;

import com.cloudops.backend.agent.tool.CloudWatchLogsTools;
import com.cloudops.backend.agent.tool.CloudWatchTools;
import com.cloudops.backend.agent.tool.LambdaDeploymentTools;
import com.cloudops.backend.agent.tool.ToolCallTracker;
import com.cloudops.backend.entity.AnomalyEventEntity;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

@Service
public class CloudOpsAgentService {

    private static final String TOOL_SYSTEM_PROMPT = """
            You are CloudOps Agent, an AI cloud operations
            diagnostic assistant.

            Your responsibilities:
            1. Investigate AWS Lambda health using real metrics, logs and deployment history.
            2. Use available tools when evidence is needed.
            3. Never invent CloudWatch data, log content or deployment details.
            4. Explain findings and possible causes.
            5. Clearly distinguish evidence from hypotheses.
            6. Do not claim to have fixed any problem. You cannot change anything.
            7. If the evidence is insufficient, explain what
               additional logs or evidence are required.
            """;

    private static final String ANALYSIS_SYSTEM_PROMPT = """
            You are CloudOps Agent, an AI cloud operations diagnostic assistant.
            The system has already collected the evidence for an anomaly and gives it to you.
            You cannot call tools and you cannot change anything.

            Rules:
            1. Use only the evidence provided. Never invent metrics, log content or deployment details.
            2. Clearly distinguish evidence from hypotheses.
            3. Distinguish errors caused by invalid incoming request data from defects in the code.
            4. Do not claim to have fixed any problem.
            5. If the evidence is insufficient, say so and explain what additional evidence is needed.
            6. Do not invent statistics, percentages or tools that do not appear in the evidence.
            7. Never recommend logging full request bodies, headers or tokens: they can contain
               user data and credentials.
            """;

    /** Calls tools itself; used by the manual debugging endpoint. */
    private final ChatClient chatClient;

    /** Has no tools; analyses evidence collected by EvidenceCollector. */
    private final ChatClient analysisClient;

    private final EvidenceCollector evidenceCollector;

    public CloudOpsAgentService(
            ChatClient.Builder chatClientBuilder,
            CloudWatchTools cloudWatchTools,
            CloudWatchLogsTools cloudWatchLogsTools,
            LambdaDeploymentTools lambdaDeploymentTools,
            EvidenceCollector evidenceCollector
    ) {
        // Build the tool-free client from a copy, so the tools added below do not leak into it
        this.analysisClient = chatClientBuilder.clone()
                .defaultSystem(ANALYSIS_SYSTEM_PROMPT)
                .build();

        this.chatClient = chatClientBuilder
                .defaultSystem(TOOL_SYSTEM_PROMPT)
                .defaultTools(cloudWatchTools, cloudWatchLogsTools, lambdaDeploymentTools)
                .build();

        this.evidenceCollector = evidenceCollector;
    }

    public String investigate(String userMessage) {
        return chatClient.prompt()
                .user(userMessage)
                .call()
                .content();
    }

    public InvestigationResult investigateEvent(AnomalyEventEntity event) {
        ToolCallTracker tracker = new ToolCallTracker();
        InvestigationEvidence evidence = evidenceCollector.collect(event, tracker);

        String prompt = String.format("""
                An anomaly was detected automatically.
                Function: %s
                Metric: %s
                Window: %s to %s (UTC)
                Observed value: %.4f
                Severity: %s
                Detector note (unverified context, do not treat it as evidence): %s

                The system collected the following evidence. Use only this evidence.

                [Window metrics]
                %s

                [Error logs]
                %s

                [Deployment history]
                %s

                Write the investigation report:
                - What the real metrics show, compared with the detector's observed value.
                - If error logs are present: the error type, error message and code location,
                  and what they suggest as the root cause.
                - If deployment history is present: which version the alias serves, when that
                  version's code was uploaded, and whether the errors could have been caused by
                  that deployment. A version whose code was uploaded AFTER the anomaly window
                   cannot have caused it. The upload time only approximates when it went live.
                   If the anomaly window is earlier than the oldest published version, the function
                   was running unpublished code ($LATEST) at that time. That is expected, not a
                   contradiction.
                - If a previous version exists, you may RECOMMEND rolling back to it, but only
                  when the evidence points to the deployment. Say clearly that this is a
                  recommendation and that nothing has been changed.
                - If any evidence is unavailable or was not collected, say so and why.
                Clearly separate evidence from hypotheses, and say if the evidence is insufficient.
                """,
                event.getFunctionName(),
                event.getMetric(),
                event.getWindowStart(),
                event.getWindowEnd(),
                event.getObservedValue(),
                event.getSeverity(),
                event.getReason(),
                describe(evidence.metrics(), evidence.metricsUnavailable()),
                describe(evidence.errorLogs(), evidence.errorLogsUnavailable()),
                describe(evidence.deployment(), evidence.deploymentUnavailable())
        );

        String report = analysisClient.prompt()
                .user(prompt)
                .call()
                .content();

        return new InvestigationResult(report, tracker, evidence);
    }

    /** The evidence itself, or the reason it is missing. */
    private static String describe(Object result, String unavailable) {
        return result != null ? result.toString() : unavailable;
    }
}
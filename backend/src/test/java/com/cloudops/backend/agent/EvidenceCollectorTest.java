package com.cloudops.backend.agent;

import com.cloudops.backend.agent.tool.CloudWatchLogsTools;
import com.cloudops.backend.agent.tool.CloudWatchTools;
import com.cloudops.backend.agent.tool.LambdaDeploymentTools;
import com.cloudops.backend.agent.tool.ToolCallTracker;
import com.cloudops.backend.agent.tool.WindowMetricsResult;
import com.cloudops.backend.entity.AnomalyEventEntity;
import com.cloudops.backend.enums.AnomalyMetric;
import com.cloudops.backend.enums.Severity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EvidenceCollectorTest {

    private static final String FN = "SaveWorkout";
    private static final Instant START = Instant.parse("2026-12-18T11:35:00Z");
    private static final String START_TEXT = "2026-12-18T11:35:00Z";

    private CloudWatchTools metricsTools;
    private CloudWatchLogsTools logsTools;
    private LambdaDeploymentTools deploymentTools;
    private EvidenceCollector collector;
    private AnomalyEventEntity event;

    @BeforeEach
    void setUp() {
        metricsTools = mock(CloudWatchTools.class);
        logsTools = mock(CloudWatchLogsTools.class);
        deploymentTools = mock(LambdaDeploymentTools.class);
        collector = new EvidenceCollector(metricsTools, logsTools, deploymentTools);
        event = new AnomalyEventEntity(
                FN, AnomalyMetric.ERROR_RATE, START, START.plusSeconds(300),
                1.0, 0.0, 0.0, 0.0, Severity.WARNING, "test");
    }

    private WindowMetricsResult metricsWithErrors(double errors) {
        return new WindowMetricsResult(FN, START, START.plusSeconds(300), 2.0, errors, 150.0, "OK");
    }

    @Test
    void windowWithErrorsCollectsAllThreeKindsOfEvidence() {
        when(metricsTools.getLambdaWindowMetrics(eq(FN), eq(START_TEXT), any(ToolContext.class)))
                .thenReturn(metricsWithErrors(2.0));

        InvestigationEvidence evidence = collector.collect(event, new ToolCallTracker());

        assertNotNull(evidence.metrics());
        verify(logsTools).getLambdaErrorLogs(eq(FN), eq(START_TEXT), any(ToolContext.class));
        verify(deploymentTools).getLambdaDeploymentInfo(eq(FN), any(ToolContext.class));
    }

    @Test
    void windowWithoutErrorsCollectsOnlyMetrics() {
        when(metricsTools.getLambdaWindowMetrics(eq(FN), eq(START_TEXT), any(ToolContext.class)))
                .thenReturn(metricsWithErrors(0.0));

        InvestigationEvidence evidence = collector.collect(event, new ToolCallTracker());

        verify(logsTools, never()).getLambdaErrorLogs(any(), any(), any());
        verify(deploymentTools, never()).getLambdaDeploymentInfo(any(), any());
        assertTrue(evidence.errorLogsUnavailable().startsWith("Not collected"));
    }

    @Test
    void failedMetricsStillCollectsLogsAndDeployment() {
        when(metricsTools.getLambdaWindowMetrics(any(), any(), any()))
                .thenThrow(new RuntimeException("Your session has expired"));

        InvestigationEvidence evidence = collector.collect(event, new ToolCallTracker());

        assertNull(evidence.metrics());
        assertTrue(evidence.metricsUnavailable().contains("session expired"));
        verify(logsTools).getLambdaErrorLogs(eq(FN), eq(START_TEXT), any(ToolContext.class));
        verify(deploymentTools).getLambdaDeploymentInfo(eq(FN), any(ToolContext.class));
    }

    @Test
    void failedLogsDoNotStopDeploymentCollection() {
        when(metricsTools.getLambdaWindowMetrics(any(), any(), any()))
                .thenReturn(metricsWithErrors(2.0));
        when(logsTools.getLambdaErrorLogs(any(), any(), any()))
                .thenThrow(new RuntimeException("Connection reset"));

        InvestigationEvidence evidence = collector.collect(event, new ToolCallTracker());

        assertNull(evidence.errorLogs());
        assertEquals("Error logs unavailable: RuntimeException: Connection reset",
                evidence.errorLogsUnavailable());
        verify(deploymentTools).getLambdaDeploymentInfo(eq(FN), any(ToolContext.class));
    }
}
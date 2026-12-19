package com.cloudops.backend.detection;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ColdStartRuleTest {

    private final ColdStartRule rule = new ColdStartRule(2, 0.5);

    @Test
    void allFailedWithEnoughInvocationsIsAnomaly() {
        DetectionResult result = rule.detect(2.0, 1.0, "Only 0 historical samples");

        assertEquals(DetectionStatus.ANOMALY, result.status());
        assertTrue(result.reason().startsWith("Rule-based"));
    }

    @Test
    void singleFailedInvocationIsNotEnough() {
        DetectionResult result = rule.detect(1.0, 1.0, "Only 0 historical samples");

        assertEquals(DetectionStatus.INSUFFICIENT_HISTORY, result.status());
    }

    @Test
    void lowErrorRateIsNotAnomaly() {
        DetectionResult result = rule.detect(10.0, 0.4, "Only 3 historical samples");

        assertEquals(DetectionStatus.INSUFFICIENT_HISTORY, result.status());
    }

    @Test
    void exactlyAtThresholdIsAnomaly() {
        DetectionResult result = rule.detect(2.0, 0.5, "Only 0 historical samples");

        assertEquals(DetectionStatus.ANOMALY, result.status());
    }
}
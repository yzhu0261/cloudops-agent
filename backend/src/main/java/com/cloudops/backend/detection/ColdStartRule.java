package com.cloudops.backend.detection;

/**
 * Fallback check used while there is not enough history for the Z-score detector,
 * for example after first deployment or for a function that is rarely called.
 * It is a fixed rule, not a statistical or machine learning method.
 */
public class ColdStartRule {

    private final double minInvocations;
    private final double minErrorRate;

    public ColdStartRule(double minInvocations, double minErrorRate) {
        this.minInvocations = minInvocations;
        this.minErrorRate = minErrorRate;
    }

    public DetectionResult detect(Double invocations, double errorRate, String historyNote) {
        if (invocations != null && invocations >= minInvocations && errorRate >= minErrorRate) {
            return new DetectionResult(
                    DetectionStatus.ANOMALY, 0.0, 0.0, 0.0,
                    String.format(
                            "Rule-based (%s): %.0f invocations, error rate %.4f >= %.2f",
                            historyNote, invocations, errorRate, minErrorRate
                    )
            );
        }
        return new DetectionResult(
                DetectionStatus.INSUFFICIENT_HISTORY, 0.0, 0.0, 0.0,
                historyNote + "; cold-start rule not triggered"
        );
    }
}
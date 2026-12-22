package com.cloudops.backend.agent;

import com.cloudops.backend.agent.tool.ToolCallTracker;

/** What one investigation produced: the report, the tool-call outcomes and the evidence. */
public record InvestigationResult(
        String report,
        ToolCallTracker tracker,
        InvestigationEvidence evidence
) {

    public boolean hasEvidence() {
        return tracker.hasEvidence();
    }
}
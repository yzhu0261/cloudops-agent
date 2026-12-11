package com.cloudops.backend.agent;

import com.cloudops.backend.agent.tool.ToolCallTracker;

/** What one investigation produced: the report and the tool-call outcomes. */
public record InvestigationResult(String report, ToolCallTracker tracker) {

    public boolean hasEvidence() {
        return tracker.hasEvidence();
    }
}
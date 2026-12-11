package com.cloudops.backend.agent.tool;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import com.cloudops.backend.common.ErrorDescriber;

/**
 * Records the outcome of the tool calls made during one investigation.
 * A new instance is created per investigation and passed to the tools
 * through the Spring AI ToolContext, which the model cannot see.
 */
public class ToolCallTracker {

    public static final String CONTEXT_KEY = "toolCallTracker";
    private final AtomicInteger successes = new AtomicInteger();
    private final AtomicInteger failures = new AtomicInteger();
    private final AtomicReference<String> lastError = new AtomicReference<>();

    public void recordSuccess() {
        successes.incrementAndGet();
    }

    public void recordFailure(Throwable e) {
        failures.incrementAndGet();
        lastError.set(ErrorDescriber.describe(e));
    }

    public int successes() {
        return successes.get();
    }

    public int failures() {
        return failures.get();
    }

    public boolean hasEvidence() {
        return successes.get() > 0;
    }

    public String summary() {
        String base = String.format("Tool calls: %d succeeded, %d failed.",
                successes.get(), failures.get());
        String error = lastError.get();
        return error == null ? base : base + " Last error: " + error;
    }
}
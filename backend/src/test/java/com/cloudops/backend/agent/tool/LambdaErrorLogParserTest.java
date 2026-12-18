package com.cloudops.backend.agent.tool;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LambdaErrorLogParserTest {

    // A real SaveWorkout error line, produced by the invalid-body test event
    private static final String INVOKE_ERROR_LINE =
            "2026-12-18T11:37:42.766Z\t6433296d-a36c-41d0-ac09-7e8cb8daa648\tERROR\tInvoke Error \t"
                    + "{\"errorType\":\"SyntaxError\","
                    + "\"errorMessage\":\"Unexpected token 'h', \\\"this is not json\\\" is not valid JSON\","
                    + "\"stack\":[\"SyntaxError: Unexpected token 'h', \\\"this is not json\\\" is not valid JSON\","
                    + "\"    at JSON.parse (<anonymous>)\","
                    + "\"    at BufferedInvokeProcessor.handler (file:///var/task/index.mjs:10:28)\","
                    + "\"    at BufferedInvokeProcessor.processInvoke (file:///var/runtime/index.mjs:1150:33)\"]}\n";

    @Test
    void parsesStructuredInvokeError() {
        ErrorLogEntry entry = LambdaErrorLogParser.parse(INVOKE_ERROR_LINE);

        assertEquals("2026-12-18T11:37:42.766Z", entry.timestamp());
        assertEquals("6433296d-a36c-41d0-ac09-7e8cb8daa648", entry.requestId());
        assertEquals("SyntaxError", entry.errorType());
        assertEquals("Unexpected token 'h', \"this is not json\" is not valid JSON", entry.errorMessage());
        assertEquals("index.mjs:10:28", entry.codeLocation());
    }

    @Test
    void keepsUnstructuredLineAsMessage() {
        String line = "2026-12-18T11:40:00.000Z\tabc-123\tERROR\tTask timed out after 3.00 seconds";

        ErrorLogEntry entry = LambdaErrorLogParser.parse(line);

        assertEquals("LOG", entry.errorType());
        assertEquals("Task timed out after 3.00 seconds", entry.errorMessage());
        assertNull(entry.codeLocation());
    }

    @Test
    void redactsSensitiveDataInMessage() {
        String line = "2026-12-18T11:40:00.000Z\tabc-123\tERROR\t"
                + "Auth failed for header Bearer eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjMifQ.c2ln";

        ErrorLogEntry entry = LambdaErrorLogParser.parse(line);

        assertTrue(entry.errorMessage().contains("Bearer [REDACTED]"));
        assertFalse(entry.errorMessage().contains("eyJ"));
    }

    @Test
    void truncatesVeryLongMessages() {
        String line = "2026-12-18T11:40:00.000Z\tabc-123\tERROR\t" + "x".repeat(1000);

        ErrorLogEntry entry = LambdaErrorLogParser.parse(line);

        assertTrue(entry.errorMessage().length() <= 303, "300 characters plus \"...\"");
    }
}
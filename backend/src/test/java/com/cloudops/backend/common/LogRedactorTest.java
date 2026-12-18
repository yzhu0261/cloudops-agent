package com.cloudops.backend.common;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LogRedactorTest {

    @Test
    void redactsBearerTokenInAuthorizationHeader() {
        String log = "authorization: 'Bearer eyJraWQiOiJhYmMifQ.eyJzdWIiOiIxMjMifQ.c2lnbmF0dXJl',";

        String result = LogRedactor.redact(log);

        assertTrue(result.contains("Bearer [REDACTED]"));
        assertFalse(result.contains("eyJ"), "no part of the token may remain");
    }

    @Test
    void redactsJwtWithoutBearerPrefix() {
        String log = "token=eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjMifQ.c2lnbmF0dXJl done";

        String result = LogRedactor.redact(log);

        assertEquals("token=[REDACTED_JWT] done", result);
    }

    @Test
    void redactsEmailAddress() {
        String log = "saved workout for test.user@example.com";

        String result = LogRedactor.redact(log);

        assertEquals("saved workout for [REDACTED_EMAIL]", result);
    }

    @Test
    void leavesOrdinaryErrorMessageUnchanged() {
        String error = "SyntaxError: Unexpected token 'h', \"this is not json\" is not valid JSON";

        assertEquals(error, LogRedactor.redact(error));
    }

    @Test
    void nullStaysNull() {
        assertNull(LogRedactor.redact(null));
    }
}
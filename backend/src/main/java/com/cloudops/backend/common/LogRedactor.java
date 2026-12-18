package com.cloudops.backend.common;

import java.util.regex.Pattern;

/**
 * Removes credentials and personal data from log text before it is passed
 * to the model, written into reports or stored in the database.
 */
public final class LogRedactor {

    // "Bearer <token>" in an Authorization header
    private static final Pattern BEARER =
            Pattern.compile("(?i)bearer\\s+[A-Za-z0-9._~+/=-]+");

    // A JWT on its own: three base64url parts, the first starting with "eyJ"
    private static final Pattern JWT =
            Pattern.compile("eyJ[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]*");

    private static final Pattern EMAIL =
            Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");

    private LogRedactor() {
    }

    public static String redact(String text) {
        if (text == null) {
            return null;
        }
        String result = BEARER.matcher(text).replaceAll("Bearer [REDACTED]");
        result = JWT.matcher(result).replaceAll("[REDACTED_JWT]");
        result = EMAIL.matcher(result).replaceAll("[REDACTED_EMAIL]");
        return result;
    }
}
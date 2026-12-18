package com.cloudops.backend.agent.tool;

import com.cloudops.backend.common.LogRedactor;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns one raw Lambda log line into a short, redacted error summary.
 *
 * Node.js Lambda error lines look like:
 * {timestamp}\t{requestId}\tERROR\tInvoke Error \t{"errorType":"...","errorMessage":"...","stack":[...]}
 */
public final class LambdaErrorLogParser {

    private static final int MAX_MESSAGE_LENGTH = 300;

    // "errorType":"SyntaxError"  (the value may contain escaped quotes)
    private static final Pattern ERROR_TYPE =
            Pattern.compile("\"errorType\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"");

    // "errorMessage":"Unexpected token ..."
    private static final Pattern ERROR_MESSAGE =
            Pattern.compile("\"errorMessage\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"");

    // First stack frame inside the function's own code, e.g. /var/task/index.mjs:10:28
    private static final Pattern CODE_LOCATION =
            Pattern.compile("/var/task/([^\\s\"()]+)");

    private LambdaErrorLogParser() {
    }

    public static ErrorLogEntry parse(String rawLine) {
        String line = rawLine == null ? "" : rawLine.strip();

        // timestamp, requestId, level, rest of the line
        String[] parts = line.split("\t", 4);
        boolean standardFormat = parts.length == 4;

        String timestamp = standardFormat ? parts[0] : null;
        String requestId = standardFormat ? parts[1] : null;
        String body = standardFormat ? parts[3] : line;

        String errorType = find(ERROR_TYPE, body);
        String errorMessage = find(ERROR_MESSAGE, body);
        String codeLocation = find(CODE_LOCATION, body);

        if (errorType == null) {
            // Not a structured "Invoke Error", e.g. "Task timed out after 3.00 seconds"
            errorType = "LOG";
            errorMessage = body;
        }

        return new ErrorLogEntry(
                timestamp,
                requestId,
                errorType,
                truncate(LogRedactor.redact(unescape(errorMessage))),
                codeLocation
        );
    }

    private static String find(Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(text);
        return matcher.find() ? matcher.group(1) : null;
    }

    /** Undo the JSON escaping inside the error message, e.g. \" becomes ". */
    private static String unescape(String text) {
        if (text == null) {
            return null;
        }
        return text.replace("\\\"", "\"")
                .replace("\\n", " ")
                .replace("\\\\", "\\");
    }

    private static String truncate(String text) {
        if (text == null || text.length() <= MAX_MESSAGE_LENGTH) {
            return text;
        }
        return text.substring(0, MAX_MESSAGE_LENGTH) + "...";
    }
}
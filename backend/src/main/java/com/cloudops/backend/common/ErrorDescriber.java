package com.cloudops.backend.common;

import java.net.UnknownHostException;

/**
 * Turns an exception into one short, useful sentence for logs and the database.
 * AWS SDK exceptions are often very long or hide the real reason in a nested cause.
 */
public final class ErrorDescriber {

    private static final int MAX_LENGTH = 300;

    private ErrorDescriber() {
    }

    public static String describe(Throwable error) {
        if (error == null) {
            return "Unknown error";
        }

        Throwable root = rootCause(error);
        String allMessages = allMessages(error);

        if (allMessages.contains("session has expired")) {
            return "AWS login session expired. Run: aws login --profile <profile>";
        }
        if (allMessages.contains("contained no credentials for profile")) {
            return "AWS profile has no credentials (check cloudops.aws.profile or AWS_PROFILE).";
        }
        if (root instanceof UnknownHostException) {
            return "Cannot resolve host " + root.getMessage() + " (network or DNS problem).";
        }
        return truncate(root.getClass().getSimpleName() + ": " + root.getMessage());
    }

    /** The innermost exception, which usually carries the real reason. */
    private static Throwable rootCause(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        return current;
    }

    /** Messages of the whole cause chain joined together, for keyword matching. */
    private static String allMessages(Throwable error) {
        StringBuilder text = new StringBuilder();
        Throwable current = error;
        while (current != null) {
            if (current.getMessage() != null) {
                text.append(current.getMessage()).append(' ');
            }
            if (current.getCause() == current) {
                break;
            }
            current = current.getCause();
        }
        return text.toString();
    }

    private static String truncate(String message) {
        return message.length() > MAX_LENGTH
                ? message.substring(0, MAX_LENGTH) + "..."
                : message;
    }
}
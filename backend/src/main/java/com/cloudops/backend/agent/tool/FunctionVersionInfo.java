package com.cloudops.backend.agent.tool;

/** One published Lambda version. codeLastModified is when its code was uploaded. */
public record FunctionVersionInfo(
        String version,
        String codeLastModified,
        String description
) {
}
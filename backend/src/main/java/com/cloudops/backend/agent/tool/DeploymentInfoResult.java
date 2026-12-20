package com.cloudops.backend.agent.tool;

import java.util.List;

/** Which version a Lambda alias serves, recent versions, and the rollback target if any. */
public record DeploymentInfoResult(
        String functionName,
        String alias,
        String aliasVersion,
        String previousVersion,
        List<FunctionVersionInfo> recentVersions,
        String note
) {
}
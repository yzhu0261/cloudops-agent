package com.cloudops.backend.agent.tool;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.lambda.LambdaClient;
import software.amazon.awssdk.services.lambda.model.FunctionConfiguration;
import software.amazon.awssdk.services.lambda.model.GetAliasRequest;
import software.amazon.awssdk.services.lambda.model.ListVersionsByFunctionRequest;
import software.amazon.awssdk.services.lambda.model.ResourceNotFoundException;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.OptionalInt;
import java.util.regex.Pattern;

@Component
public class LambdaDeploymentTools {

    private static final Logger log = LoggerFactory.getLogger(LambdaDeploymentTools.class);

    /** Versions returned to the model, newest first. */
    private static final int MAX_VERSIONS = 5;

    private static final Pattern FUNCTION_NAME = Pattern.compile("[A-Za-z0-9_-]{1,64}");

    private static final String TIMESTAMP_CAVEAT =
            "codeLastModified is when the code was uploaded; publishing the version and "
                    + "switching the alias may have happened later.";

    private final LambdaClient lambdaClient;
    private final String aliasName;

    public LambdaDeploymentTools(
            LambdaClient lambdaClient,
            @Value("${cloudops.deployment.alias:live}") String aliasName
    ) {
        this.lambdaClient = lambdaClient;
        this.aliasName = aliasName;
    }

    @Tool(
            name = "get_lambda_deployment_info",
            description = "Show which published version of a Lambda function its live alias currently serves, "
                    + "the most recent published versions with the time their code was uploaded, and the "
                    + "previous version that a rollback would return to. Use this to judge whether errors "
                    + "started after a new version was deployed. Read-only: it changes nothing."
    )
    public DeploymentInfoResult getLambdaDeploymentInfo(
            @ToolParam(description = "AWS Lambda function name")
            String functionName,

            ToolContext toolContext
    ) {
        log.info("[AGENT TOOL] get_lambda_deployment_info called: {}", functionName);
        ToolCallTracker tracker = ToolCallTracker.from(toolContext);

        try {
            if (functionName == null || !FUNCTION_NAME.matcher(functionName).matches()) {
                throw new IllegalArgumentException(
                        "functionName must contain only letters, digits, hyphens and underscores"
                );
            }

            String aliasVersion;
            try {
                aliasVersion = lambdaClient.getAlias(GetAliasRequest.builder()
                        .functionName(functionName)
                        .name(aliasName)
                        .build()).functionVersion();
            } catch (ResourceNotFoundException e) {
                // The function exists but is not deployed through the alias: a valid answer, not a failure
                ToolCallTracker.record(tracker, null);
                log.info("[AGENT TOOL] get_lambda_deployment_info succeeded: {} has no '{}' alias",
                        functionName, aliasName);
                return new DeploymentInfoResult(functionName, aliasName, null, null, List.of(),
                        "NO_ALIAS: this function is not served through the '" + aliasName
                                + "' alias, so rollback is not available");
            }

            List<FunctionVersionInfo> versions = new ArrayList<>();
            for (FunctionConfiguration config : lambdaClient.listVersionsByFunctionPaginator(
                    ListVersionsByFunctionRequest.builder().functionName(functionName).build()).versions()) {
                if (!"$LATEST".equals(config.version())) {
                    versions.add(new FunctionVersionInfo(
                            config.version(), config.lastModified(), config.description()));
                }
            }
            versions.sort(Comparator.comparingInt(
                    (FunctionVersionInfo v) -> Integer.parseInt(v.version())).reversed());

            String previous = previousVersion(
                    aliasVersion, versions.stream().map(FunctionVersionInfo::version).toList());

            String note = previous == null
                    ? "NO_PREVIOUS_VERSION: there is no older published version, so rollback is not possible. "
                      + TIMESTAMP_CAVEAT
                    : "OK. " + TIMESTAMP_CAVEAT;

            ToolCallTracker.record(tracker, null);
            log.info("[AGENT TOOL] get_lambda_deployment_info succeeded: {} alias {} -> version {}, previous {}",
                    functionName, aliasName, aliasVersion, previous);

            return new DeploymentInfoResult(
                    functionName, aliasName, aliasVersion, previous,
                    List.copyOf(versions.subList(0, Math.min(MAX_VERSIONS, versions.size()))),
                    note
            );
        } catch (RuntimeException e) {
            ToolCallTracker.record(tracker, e);
            log.warn("[AGENT TOOL] get_lambda_deployment_info failed: {}", e.getMessage());
            throw e;
        }
    }

    /**
     * The highest published version below the one the alias serves, or null if there is none.
     * Package-private so it can be unit tested without AWS.
     */
    static String previousVersion(String current, List<String> publishedVersions) {
        if (current == null || !current.matches("\\d+")) {
            return null;
        }
        int currentNumber = Integer.parseInt(current);
        OptionalInt previous = publishedVersions.stream()
                .filter(v -> v.matches("\\d+"))
                .mapToInt(Integer::parseInt)
                .filter(v -> v < currentNumber)
                .max();
        return previous.isPresent() ? String.valueOf(previous.getAsInt()) : null;
    }
}
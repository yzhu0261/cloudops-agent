package com.cloudops.backend.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.ProfileCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.cloudwatch.CloudWatchClient;
import software.amazon.awssdk.services.cloudwatchlogs.CloudWatchLogsClient;
import software.amazon.awssdk.services.lambda.LambdaClient;

@Configuration
public class CloudWatchConfig {

    private static final Logger log = LoggerFactory.getLogger(CloudWatchConfig.class);

    /**
     * Credentials for all AWS clients. Uses the configured profile;
     * an empty profile falls back to the SDK default chain (e.g. an IAM role when deployed on AWS).
     */
    @Bean
    public AwsCredentialsProvider awsCredentialsProvider(
            @Value("${cloudops.aws.profile:}") String profile,
            @Value("${cloudops.aws.region:ap-southeast-2}") String region
    ) {
        // Some SDK internals (for example refreshing an `aws login` session) look up the
        // region and profile from system settings instead of from the clients we build.
        // Make the configured values the SDK-wide defaults so every lookup agrees.
        System.setProperty("aws.region", region);

        if (profile.isBlank()) {
            log.info("AWS credentials: SDK default provider chain, region {}", region);
            return DefaultCredentialsProvider.builder().build();
        }

        System.setProperty("aws.profile", profile);
        log.info("AWS credentials: profile '{}', region {}", profile, region);
        return ProfileCredentialsProvider.create(profile);
    }

    @Bean
    public CloudWatchClient cloudWatchClient(
            AwsCredentialsProvider credentialsProvider,
            @Value("${cloudops.aws.region:ap-southeast-2}") String region
    ) {
        log.info("CloudWatch client region: {}", region);
        return CloudWatchClient.builder()
                .region(Region.of(region))
                .credentialsProvider(credentialsProvider)
                .build();
    }

    @Bean
    public CloudWatchLogsClient cloudWatchLogsClient(
            AwsCredentialsProvider credentialsProvider,
            @Value("${cloudops.aws.region:ap-southeast-2}") String region
    ) {
        log.info("CloudWatch Logs client region: {}", region);
        return CloudWatchLogsClient.builder()
                .region(Region.of(region))
                .credentialsProvider(credentialsProvider)
                .build();
    }

    @Bean
    public LambdaClient lambdaClient(
            AwsCredentialsProvider credentialsProvider,
            @Value("${cloudops.aws.region:ap-southeast-2}") String region
    ) {
        log.info("Lambda client region: {}", region);
        return LambdaClient.builder()
                .region(Region.of(region))
                .credentialsProvider(credentialsProvider)
                .build();
    }
}
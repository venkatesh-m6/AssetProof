package com.assetproof.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * Typed application configuration. Secrets come from environment variables (SRS 6.2).
 */
@ConfigurationProperties(prefix = "assetproof")
public record AppProperties(Jwt jwt, Cors cors, Scheduler scheduler, Security security) {

    public record Jwt(String secret, long accessTokenMinutes, long mcpTokenDays, String issuer) {
    }

    public record Cors(List<String> allowedOrigins) {
    }

    public record Scheduler(boolean enabled, String cron, boolean runOnStartup) {
    }

    public record Security(int loginMaxFailures, int loginLockoutMinutes) {
    }
}

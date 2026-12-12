package com.assetproof.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Enables the maintenance scheduler unless SCHEDULER_ENABLED=false
 * (useful when running several instances and only one should generate work;
 * row locking makes concurrent runs safe either way).
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "assetproof.scheduler", name = "enabled", havingValue = "true", matchIfMissing = true)
public class SchedulingConfig {
}

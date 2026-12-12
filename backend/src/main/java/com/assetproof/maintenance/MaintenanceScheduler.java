package com.assetproof.maintenance;

import com.assetproof.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Background scheduling process (FR-007 step 1, P6-005). Runs on a cron (default every
 * 15 minutes) and once at startup. Safe to run on several instances at the same time.
 */
@Component
public class MaintenanceScheduler {

    private static final Logger log = LoggerFactory.getLogger(MaintenanceScheduler.class);

    private final WorkOrderGenerationService generation;
    private final AppProperties properties;

    public MaintenanceScheduler(WorkOrderGenerationService generation, AppProperties properties) {
        this.generation = generation;
        this.properties = properties;
    }

    @Scheduled(cron = "${assetproof.scheduler.cron:0 */15 * * * *}")
    public void run() {
        if (properties.scheduler() != null && !properties.scheduler().enabled()) {
            return;
        }
        try {
            generation.generateDueWork();
        } catch (RuntimeException e) {
            log.error("Scheduler run failed", e);
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    public void runOnStartup() {
        if (properties.scheduler() != null && properties.scheduler().enabled() && properties.scheduler().runOnStartup()) {
            run();
        }
    }
}

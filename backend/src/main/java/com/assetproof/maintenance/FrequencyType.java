package com.assetproof.maintenance;

/**
 * Supported recurrence types (FR-006). The schedule's interval value multiplies the unit:
 * DAILY every N days, WEEKLY every N weeks, MONTHLY every N months, CUSTOM_DAYS every N days.
 */
public enum FrequencyType {
    DAILY,
    WEEKLY,
    MONTHLY,
    CUSTOM_DAYS
}

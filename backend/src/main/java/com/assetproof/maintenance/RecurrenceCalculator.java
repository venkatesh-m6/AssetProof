package com.assetproof.maintenance;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Pure recurrence arithmetic (P5-003, P5-004). Occurrence k is always computed from the
 * start date (start + k * interval), so monthly schedules anchored on the 31st do not
 * drift to the 28th after February: Jan 31, Feb 28/29, Mar 31, Apr 30, ...
 */
public final class RecurrenceCalculator {

    private RecurrenceCalculator() {
    }

    /** The k-th occurrence (k >= 0). */
    public static LocalDate occurrence(LocalDate start, FrequencyType type, int interval, long k) {
        if (interval < 1) {
            throw new IllegalArgumentException("Interval must be at least 1");
        }
        if (k < 0) {
            throw new IllegalArgumentException("Occurrence index must not be negative");
        }
        return switch (type) {
            case DAILY, CUSTOM_DAYS -> start.plusDays(k * interval);
            case WEEKLY -> start.plusWeeks(k * interval);
            case MONTHLY -> start.plusMonths(k * interval);
        };
    }

    /** The first occurrence on or after {@code date}. */
    public static LocalDate firstOnOrAfter(LocalDate start, FrequencyType type, int interval, LocalDate date) {
        return occurrence(start, type, interval, indexOnOrAfter(start, type, interval, date));
    }

    /** The first occurrence strictly after {@code date}. */
    public static LocalDate firstAfter(LocalDate start, FrequencyType type, int interval, LocalDate date) {
        return firstOnOrAfter(start, type, interval, date.plusDays(1));
    }

    /** The latest occurrence on or before {@code date}, or null if {@code date} is before the start. */
    public static LocalDate latestOnOrBefore(LocalDate start, FrequencyType type, int interval, LocalDate date) {
        if (date.isBefore(start)) {
            return null;
        }
        long k = indexOnOrAfter(start, type, interval, date);
        LocalDate occ = occurrence(start, type, interval, k);
        return occ.isEqual(date) ? occ : occurrence(start, type, interval, k - 1);
    }

    /** Smallest k such that occurrence(k) is on or after {@code date}. */
    static long indexOnOrAfter(LocalDate start, FrequencyType type, int interval, LocalDate date) {
        if (!date.isAfter(start)) {
            return 0;
        }
        long units = switch (type) {
            case DAILY, CUSTOM_DAYS -> ChronoUnit.DAYS.between(start, date);
            case WEEKLY -> ChronoUnit.WEEKS.between(start, date);
            case MONTHLY -> ChronoUnit.MONTHS.between(start, date);
        };
        long k = Math.max(0, units / interval - 1);
        while (occurrence(start, type, interval, k).isBefore(date)) {
            k++;
        }
        while (k > 0 && !occurrence(start, type, interval, k - 1).isBefore(date)) {
            k--;
        }
        return k;
    }
}

package com.assetproof.maintenance;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RecurrenceCalculatorTest {

    @Test
    void dailyRecurrence() {
        LocalDate start = LocalDate.of(2026, 1, 1);
        assertEquals(LocalDate.of(2026, 1, 4), RecurrenceCalculator.occurrence(start, FrequencyType.DAILY, 1, 3));
        assertEquals(LocalDate.of(2026, 1, 7), RecurrenceCalculator.firstOnOrAfter(start, FrequencyType.DAILY, 3,
                LocalDate.of(2026, 1, 6)));
    }

    @Test
    void weeklyRecurrence() {
        LocalDate start = LocalDate.of(2026, 1, 1);
        assertEquals(LocalDate.of(2026, 1, 15), RecurrenceCalculator.firstOnOrAfter(start, FrequencyType.WEEKLY, 2,
                LocalDate.of(2026, 1, 2)));
        assertEquals(LocalDate.of(2026, 1, 8), RecurrenceCalculator.firstAfter(start, FrequencyType.WEEKLY, 1, start));
    }

    @Test
    void monthlyRecurrenceDoesNotDriftAfterShortMonths() {
        LocalDate start = LocalDate.of(2026, 1, 31);
        assertEquals(LocalDate.of(2026, 2, 28), RecurrenceCalculator.occurrence(start, FrequencyType.MONTHLY, 1, 1));
        assertEquals(LocalDate.of(2026, 3, 31), RecurrenceCalculator.occurrence(start, FrequencyType.MONTHLY, 1, 2));
        assertEquals(LocalDate.of(2026, 4, 30), RecurrenceCalculator.firstAfter(start, FrequencyType.MONTHLY, 1,
                LocalDate.of(2026, 3, 31)));
    }

    @Test
    void customDayRecurrence() {
        LocalDate start = LocalDate.of(2026, 1, 1);
        assertEquals(LocalDate.of(2026, 1, 31), RecurrenceCalculator.latestOnOrBefore(start, FrequencyType.CUSTOM_DAYS,
                10, LocalDate.of(2026, 2, 5)));
    }

    @Test
    void latestOnOrBeforeStartIsNull() {
        LocalDate start = LocalDate.of(2026, 5, 1);
        assertNull(RecurrenceCalculator.latestOnOrBefore(start, FrequencyType.DAILY, 1, LocalDate.of(2026, 4, 30)));
        assertEquals(start, RecurrenceCalculator.firstOnOrAfter(start, FrequencyType.DAILY, 1, LocalDate.of(2026, 1, 1)));
    }

    @Test
    void leapYearAndYearBoundaries() {
        LocalDate start = LocalDate.of(2027, 12, 31);
        assertEquals(LocalDate.of(2028, 2, 29), RecurrenceCalculator.occurrence(start, FrequencyType.MONTHLY, 2, 1));
        assertEquals(LocalDate.of(2028, 1, 1), RecurrenceCalculator.firstAfter(start, FrequencyType.DAILY, 1, start));
    }

    @Test
    void rejectsInvalidInterval() {
        assertThrows(IllegalArgumentException.class,
                () -> RecurrenceCalculator.occurrence(LocalDate.now(), FrequencyType.DAILY, 0, 1));
    }

    @Test
    void matchesBruteForceEnumeration() {
        Random random = new Random(42);
        for (int i = 0; i < 5000; i++) {
            FrequencyType type = FrequencyType.values()[random.nextInt(4)];
            int interval = 1 + random.nextInt(6);
            LocalDate start = LocalDate.of(2024, 1, 1).plusDays(random.nextInt(800));
            LocalDate query = start.plusDays(random.nextInt(900) - 30);
            LocalDate first = null;
            LocalDate latest = null;
            for (long k = 0; ; k++) {
                LocalDate occ = RecurrenceCalculator.occurrence(start, type, interval, k);
                if (!occ.isAfter(query)) latest = occ;
                if (!occ.isBefore(query)) {
                    first = occ;
                    break;
                }
            }
            assertEquals(first, RecurrenceCalculator.firstOnOrAfter(start, type, interval, query));
            assertEquals(latest, RecurrenceCalculator.latestOnOrBefore(start, type, interval, query));
        }
    }
}

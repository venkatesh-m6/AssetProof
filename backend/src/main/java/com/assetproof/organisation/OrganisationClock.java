package com.assetproof.organisation;

import com.assetproof.common.ApiException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

/**
 * Resolves "today" in an organisation's time zone. Overdue is derived from due date
 * and status (BR-022), so the calendar date must follow the organisation's local time.
 */
@Component
public class OrganisationClock {

    private final OrganisationRepository organisations;
    private final Clock clock;

    @Autowired
    public OrganisationClock(OrganisationRepository organisations) {
        this(organisations, Clock.systemUTC());
    }

    OrganisationClock(OrganisationRepository organisations, Clock clock) {
        this.organisations = organisations;
        this.clock = clock;
    }

    public ZoneId zoneOf(UUID organisationId) {
        Organisation org = organisations.findById(organisationId)
                .orElseThrow(() -> ApiException.notFound("Organisation"));
        return parseZone(org.getTimezone());
    }

    public LocalDate today(UUID organisationId) {
        return LocalDate.now(clock.withZone(zoneOf(organisationId)));
    }

    public LocalDate today(ZoneId zone) {
        return LocalDate.now(clock.withZone(zone));
    }

    public static ZoneId parseZone(String timezone) {
        try {
            return ZoneId.of(timezone);
        } catch (DateTimeException | NullPointerException e) {
            return ZoneId.of("UTC");
        }
    }

    public static void validateZone(String timezone) {
        try {
            ZoneId.of(timezone);
        } catch (DateTimeException | NullPointerException e) {
            throw ApiException.validation("Unknown time zone: " + timezone);
        }
    }
}

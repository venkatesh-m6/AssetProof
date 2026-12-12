package com.assetproof.location;

import com.assetproof.audit.AuditService;
import com.assetproof.common.ApiException;
import com.assetproof.organisation.OrganisationClock;
import com.assetproof.security.AccessPolicy;
import com.assetproof.security.AuthenticatedUser;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Location management (FR-003). Admin creates and manages all locations;
 * a Manager may update only locations assigned to them.
 */
@Service
public class LocationService {

    private final LocationRepository locations;
    private final AccessPolicy access;
    private final AuditService audit;

    public LocationService(LocationRepository locations, AccessPolicy access, AuditService audit) {
        this.locations = locations;
        this.access = access;
        this.audit = audit;
    }

    public record LocationRequest(@NotBlank @Size(max = 150) String name,
                                  String address,
                                  @Size(max = 100) String city,
                                  @Size(max = 100) String region,
                                  @NotBlank @Size(max = 100) String country,
                                  @Size(max = 80) String timezone,
                                  Location.Status status) {
    }

    public record LocationResponse(UUID id, String name, String address, String city, String region, String country,
                                   String timezone, Location.Status status, Instant createdAt, Instant updatedAt) {
        public static LocationResponse from(Location l) {
            return new LocationResponse(l.getId(), l.getName(), l.getAddress(), l.getCity(), l.getRegion(),
                    l.getCountry(), l.getTimezone(), l.getStatus(), l.getCreatedAt(), l.getUpdatedAt());
        }
    }

    @Transactional
    public LocationResponse create(AuthenticatedUser me, LocationRequest req) {
        access.requireAdmin(me);
        validateTimezone(req.timezone());
        if (locations.existsByOrganisationIdAndNameIgnoreCase(me.organisationId(), req.name().trim())) {
            throw ApiException.conflict("A location with this name already exists");
        }
        Location l = new Location();
        l.setOrganisationId(me.organisationId());
        apply(l, req);
        l = locations.save(l);
        audit.record("LOCATION_CREATED", "LOCATION", l.getId(), null, Map.of("name", l.getName()));
        return LocationResponse.from(l);
    }

    @Transactional(readOnly = true)
    public List<LocationResponse> list(AuthenticatedUser me) {
        AccessPolicy.LocationScope scope = access.scopeOf(me);
        List<Location> result = scope.all()
                ? locations.findByOrganisationIdOrderByName(me.organisationId())
                : scope.ids().isEmpty() ? List.of()
                : locations.findByOrganisationIdAndIdInOrderByName(me.organisationId(), scope.ids());
        return result.stream().map(LocationResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public LocationResponse get(AuthenticatedUser me, UUID id) {
        Location l = load(me, id);
        access.requireLocation(me, l.getId());
        return LocationResponse.from(l);
    }

    @Transactional
    public LocationResponse update(AuthenticatedUser me, UUID id, LocationRequest req) {
        Location l = load(me, id);
        access.requireManagerForLocation(me, l.getId());
        validateTimezone(req.timezone());
        if (locations.existsByOrganisationIdAndNameIgnoreCaseAndIdNot(me.organisationId(), req.name().trim(), id)) {
            throw ApiException.conflict("A location with this name already exists");
        }
        Map<String, Object> changes = new LinkedHashMap<>();
        diff(changes, "name", l.getName(), req.name());
        diff(changes, "address", l.getAddress(), req.address());
        diff(changes, "city", l.getCity(), req.city());
        diff(changes, "region", l.getRegion(), req.region());
        diff(changes, "country", l.getCountry(), req.country());
        diff(changes, "timezone", l.getTimezone(), req.timezone());
        if (req.status() != null && req.status() != l.getStatus()) {
            if (!me.isAdmin()) {
                throw ApiException.forbidden("Only an Admin can change a location's status");
            }
            diff(changes, "status", l.getStatus().name(), req.status().name());
        }
        apply(l, req);
        locations.save(l);
        audit.record("LOCATION_UPDATED", "LOCATION", l.getId(), null, changes);
        return LocationResponse.from(l);
    }

    public Location load(AuthenticatedUser me, UUID id) {
        return locations.findByIdAndOrganisationId(id, me.organisationId())
                .orElseThrow(() -> ApiException.notFound("Location"));
    }

    private static void apply(Location l, LocationRequest req) {
        l.setName(req.name().trim());
        l.setAddress(blankToNull(req.address()));
        l.setCity(blankToNull(req.city()));
        l.setRegion(blankToNull(req.region()));
        l.setCountry(req.country().trim());
        l.setTimezone(blankToNull(req.timezone()));
        if (req.status() != null) {
            l.setStatus(req.status());
        }
    }

    private static void validateTimezone(String tz) {
        if (tz != null && !tz.isBlank()) {
            OrganisationClock.validateZone(tz);
        }
    }

    private static void diff(Map<String, Object> changes, String field, Object from, Object to) {
        Object normalisedTo = to instanceof String s ? blankToNull(s) : to;
        if (!Objects.equals(from, normalisedTo)) {
            Map<String, Object> change = new LinkedHashMap<>();
            change.put("from", from);
            change.put("to", normalisedTo);
            changes.put(field, change);
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}

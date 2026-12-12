package com.assetproof.security;

import com.assetproof.common.ApiException;
import com.assetproof.user.Role;
import com.assetproof.user.UserLocationRepository;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Central role and location authorisation rules (SRS 3.5, 13.2, BR-005, BR-006).
 * Organisation scoping is applied by every repository query using the caller's
 * organisation ID; this component adds role and location checks.
 */
@Component
public class AccessPolicy {

    private final UserLocationRepository userLocations;

    public AccessPolicy(UserLocationRepository userLocations) {
        this.userLocations = userLocations;
    }

    /** The set of locations a user may access. Admins have organisation-wide access. */
    public record LocationScope(boolean all, Set<UUID> ids) {
        public boolean allows(UUID locationId) {
            return all || ids.contains(locationId);
        }

        /** Restricts an optional requested location filter to the permitted scope. */
        public Collection<UUID> effectiveFilter(UUID requested) {
            if (requested != null) {
                if (!allows(requested)) {
                    throw ApiException.forbidden("You are not authorised for this location");
                }
                return Set.of(requested);
            }
            return all ? null : ids;
        }
    }

    public LocationScope scopeOf(AuthenticatedUser user) {
        if (user.role() == Role.ADMIN) {
            return new LocationScope(true, Set.of());
        }
        return new LocationScope(false, new HashSet<>(userLocations.findLocationIdsByUserId(user.userId())));
    }

    public void requireAdmin(AuthenticatedUser user) {
        if (user.role() != Role.ADMIN) {
            throw ApiException.forbidden("Only an Admin can perform this action");
        }
    }

    public void requireManager(AuthenticatedUser user) {
        if (!user.canManage()) {
            throw ApiException.forbidden("Only an Admin or Facility Manager can perform this action");
        }
    }

    public void requireLocation(AuthenticatedUser user, UUID locationId) {
        if (!scopeOf(user).allows(locationId)) {
            throw ApiException.forbidden("You are not authorised for this location");
        }
    }

    /** Admin anywhere in the organisation, or a Manager assigned to the location. */
    public void requireManagerForLocation(AuthenticatedUser user, UUID locationId) {
        requireManager(user);
        requireLocation(user, locationId);
    }
}

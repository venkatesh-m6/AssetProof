package com.assetproof.user;

import com.assetproof.audit.AuditService;
import com.assetproof.common.ApiException;
import com.assetproof.common.PageResponse;
import com.assetproof.location.Location;
import com.assetproof.location.LocationRepository;
import com.assetproof.security.AccessPolicy;
import com.assetproof.security.AuthService;
import com.assetproof.security.AuthenticatedUser;
import com.assetproof.security.PasswordPolicy;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import jakarta.persistence.criteria.Predicate;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * User management (FR-004). Admins create users with a temporary password; the user must
 * change it at first login. Users are never deleted, so history keeps its references (BR-020).
 */
@Service
public class UserService {

    private static final String TEMP_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository users;
    private final UserLocationRepository userLocations;
    private final LocationRepository locations;
    private final PasswordEncoder passwordEncoder;
    private final AccessPolicy access;
    private final AuditService audit;

    public UserService(UserRepository users, UserLocationRepository userLocations, LocationRepository locations,
                       PasswordEncoder passwordEncoder, AccessPolicy access, AuditService audit) {
        this.users = users;
        this.userLocations = userLocations;
        this.locations = locations;
        this.passwordEncoder = passwordEncoder;
        this.access = access;
        this.audit = audit;
    }

    public record CreateUserRequest(@NotBlank @Size(max = 150) String fullName,
                                    @NotBlank @Email @Size(max = 255) String email,
                                    @NotNull Role role,
                                    @Size(max = 72) String temporaryPassword,
                                    List<UUID> locationIds) {
    }

    public record UpdateUserRequest(@NotBlank @Size(max = 150) String fullName, @NotNull Role role) {
    }

    public record StatusRequest(@NotNull User.Status status) {
    }

    public record LocationsRequest(@NotNull List<UUID> locationIds) {
    }

    public record ResetPasswordRequest(@Size(max = 72) String temporaryPassword) {
    }

    public record UserResponse(UUID id, String fullName, String email, Role role, User.Status status,
                               boolean mustChangePassword, List<UUID> locationIds, Instant lastLoginAt,
                               Instant createdAt) {
    }

    /** Returned once when a temporary password is set, so the Admin can hand it over. */
    public record UserWithTemporaryPassword(UserResponse user, String temporaryPassword) {
    }

    public record TechnicianOption(UUID id, String fullName, String email) {
    }

    @Transactional
    public UserWithTemporaryPassword create(AuthenticatedUser me, CreateUserRequest req) {
        access.requireAdmin(me);
        String email = AuthService.normaliseEmail(req.email());
        if (users.existsByEmailIgnoreCase(email)) {
            throw new ApiException(HttpStatus.CONFLICT, "EMAIL_IN_USE", "An account with this email already exists");
        }
        String temp = resolveTemporaryPassword(req.temporaryPassword());
        Set<UUID> locationIds = validateLocations(me, req.role(), req.locationIds());

        User user = new User();
        user.setOrganisationId(me.organisationId());
        user.setFullName(req.fullName().trim());
        user.setEmail(email);
        user.setRole(req.role());
        user.setStatus(User.Status.ACTIVE);
        user.setPasswordHash(passwordEncoder.encode(temp));
        user.setMustChangePassword(true);
        user = users.save(user);
        for (UUID locationId : locationIds) {
            userLocations.save(new UserLocation(user.getId(), locationId, me.organisationId()));
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("email", email);
        summary.put("role", req.role().name());
        summary.put("locationIds", locationIds.stream().map(UUID::toString).toList());
        audit.record("USER_CREATED", "USER", user.getId(), null, summary);
        return new UserWithTemporaryPassword(toResponse(user, new ArrayList<>(locationIds)), temp);
    }

    @Transactional(readOnly = true)
    public PageResponse<UserResponse> list(AuthenticatedUser me, Role role, User.Status status, String search,
                                           Integer page, Integer size) {
        access.requireAdmin(me);
        String pattern = search == null || search.isBlank() ? null : "%" + search.trim().toLowerCase() + "%";
        Specification<User> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            p.add(cb.equal(root.get("organisationId"), me.organisationId()));
            if (role != null) p.add(cb.equal(root.get("role"), role));
            if (status != null) p.add(cb.equal(root.get("status"), status));
            if (pattern != null) {
                p.add(cb.or(cb.like(cb.lower(root.<String>get("fullName")), pattern),
                        cb.like(cb.lower(root.<String>get("email")), pattern)));
            }
            return cb.and(p.toArray(new Predicate[0]));
        };
        Page<User> result = users.findAll(spec, PageResponse.pageable(page, size, Sort.by("fullName")));
        Map<UUID, List<UUID>> locs = userLocations.findByUserIdIn(result.getContent().stream().map(User::getId).toList())
                .stream().collect(Collectors.groupingBy(UserLocation::getUserId,
                        Collectors.mapping(UserLocation::getLocationId, Collectors.toList())));
        return PageResponse.of(result, u -> toResponse(u, locs.getOrDefault(u.getId(), List.of())));
    }

    @Transactional(readOnly = true)
    public UserResponse get(AuthenticatedUser me, UUID id) {
        access.requireAdmin(me);
        User user = load(me, id);
        return toResponse(user, userLocations.findLocationIdsByUserId(id));
    }

    /** Active technicians authorised for a location; used by Admins and Managers when assigning work. */
    @Transactional(readOnly = true)
    public List<TechnicianOption> techniciansForLocation(AuthenticatedUser me, UUID locationId) {
        access.requireManagerForLocation(me, locationId);
        return users.findByRoleStatusAndLocation(me.organisationId(), Role.TECHNICIAN, User.Status.ACTIVE, locationId)
                .stream().map(u -> new TechnicianOption(u.getId(), u.getFullName(), u.getEmail())).toList();
    }

    @Transactional
    public UserResponse update(AuthenticatedUser me, UUID id, UpdateUserRequest req) {
        access.requireAdmin(me);
        User user = load(me, id);
        Map<String, Object> changes = new LinkedHashMap<>();
        if (!user.getFullName().equals(req.fullName().trim())) {
            changes.put("fullName", Map.of("from", user.getFullName(), "to", req.fullName().trim()));
        }
        if (user.getRole() != req.role()) {
            if (user.getRole() == Role.ADMIN && user.isActive()) {
                ensureAnotherActiveAdmin(me, user);
            }
            changes.put("role", Map.of("from", user.getRole().name(), "to", req.role().name()));
            user.setRole(req.role());
            user.revokeAllTokens(); // role changes take effect immediately
        }
        user.setFullName(req.fullName().trim());
        users.save(user);
        if (!changes.isEmpty()) {
            audit.record("USER_UPDATED", "USER", user.getId(), null, changes);
        }
        return toResponse(user, userLocations.findLocationIdsByUserId(id));
    }

    @Transactional
    public UserResponse changeStatus(AuthenticatedUser me, UUID id, User.Status status) {
        access.requireAdmin(me);
        if (status == User.Status.INVITED) {
            throw ApiException.validation("Status must be ACTIVE or DEACTIVATED");
        }
        User user = load(me, id);
        if (user.getStatus() == status) {
            return toResponse(user, userLocations.findLocationIdsByUserId(id));
        }
        if (status == User.Status.DEACTIVATED) {
            if (user.getId().equals(me.userId())) {
                throw ApiException.validation("You cannot deactivate your own account");
            }
            if (user.getRole() == Role.ADMIN) {
                ensureAnotherActiveAdmin(me, user);
            }
            user.revokeAllTokens();
        }
        User.Status previous = user.getStatus();
        user.setStatus(status);
        users.save(user);
        audit.record(status == User.Status.DEACTIVATED ? "USER_DEACTIVATED" : "USER_REACTIVATED", "USER",
                user.getId(), null, Map.of("from", previous.name(), "to", status.name()));
        return toResponse(user, userLocations.findLocationIdsByUserId(id));
    }

    @Transactional
    public UserResponse updateLocations(AuthenticatedUser me, UUID id, List<UUID> locationIds) {
        access.requireAdmin(me);
        User user = load(me, id);
        Set<UUID> requested = validateLocations(me, user.getRole(), locationIds);
        List<UUID> before = userLocations.findLocationIdsByUserId(id);
        userLocations.deleteByUserId(id);
        userLocations.flush();
        for (UUID locationId : requested) {
            userLocations.save(new UserLocation(id, locationId, me.organisationId()));
        }
        audit.record("USER_LOCATIONS_UPDATED", "USER", id, null, Map.of(
                "from", before.stream().map(UUID::toString).toList(),
                "to", requested.stream().map(UUID::toString).toList()));
        return toResponse(user, new ArrayList<>(requested));
    }

    @Transactional
    public UserWithTemporaryPassword resetPassword(AuthenticatedUser me, UUID id, String temporaryPassword) {
        access.requireAdmin(me);
        User user = load(me, id);
        String temp = resolveTemporaryPassword(temporaryPassword);
        user.setPasswordHash(passwordEncoder.encode(temp));
        user.setMustChangePassword(true);
        user.revokeAllTokens();
        users.save(user);
        audit.record("USER_PASSWORD_RESET", "USER", id, null, Map.of());
        return new UserWithTemporaryPassword(toResponse(user, userLocations.findLocationIdsByUserId(id)), temp);
    }

    private User load(AuthenticatedUser me, UUID id) {
        return users.findByIdAndOrganisationId(id, me.organisationId())
                .orElseThrow(() -> ApiException.notFound("User"));
    }

    private void ensureAnotherActiveAdmin(AuthenticatedUser me, User target) {
        long activeAdmins = users.countByOrganisationIdAndRoleAndStatus(me.organisationId(), Role.ADMIN,
                User.Status.ACTIVE);
        if (activeAdmins <= 1 && target.isActive()) {
            throw ApiException.validation("The organisation must keep at least one active Admin");
        }
    }

    private Set<UUID> validateLocations(AuthenticatedUser me, Role role, List<UUID> requested) {
        if (role == Role.ADMIN || requested == null || requested.isEmpty()) {
            return new LinkedHashSet<>();
        }
        Set<UUID> ids = new LinkedHashSet<>(requested);
        List<Location> found = locations.findByOrganisationIdAndIdInOrderByName(me.organisationId(), ids);
        Set<UUID> foundIds = found.stream().map(Location::getId).collect(Collectors.toCollection(HashSet::new));
        if (!foundIds.containsAll(ids)) {
            throw ApiException.validation("One or more locations do not belong to this organisation");
        }
        return ids;
    }

    private static String resolveTemporaryPassword(String provided) {
        if (provided != null && !provided.isBlank()) {
            PasswordPolicy.validate(provided);
            return provided;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 10; i++) {
            sb.append(TEMP_ALPHABET.charAt(RANDOM.nextInt(TEMP_ALPHABET.length())));
        }
        // guarantee the policy: at least one letter and one digit
        sb.append(RANDOM.nextInt(10));
        sb.append(TEMP_ALPHABET.charAt(RANDOM.nextInt(24)));
        return sb.toString();
    }

    private static UserResponse toResponse(User u, List<UUID> locationIds) {
        return new UserResponse(u.getId(), u.getFullName(), u.getEmail(), u.getRole(), u.getStatus(),
                u.isMustChangePassword(), u.getRole() == Role.ADMIN ? List.of() : locationIds, u.getLastLoginAt(),
                u.getCreatedAt());
    }
}

package com.assetproof.security;

import com.assetproof.audit.AuditLog;
import com.assetproof.audit.AuditService;
import com.assetproof.common.ApiException;
import com.assetproof.organisation.Organisation;
import com.assetproof.organisation.OrganisationClock;
import com.assetproof.organisation.OrganisationRepository;
import com.assetproof.user.Role;
import com.assetproof.user.User;
import com.assetproof.user.UserLocationRepository;
import com.assetproof.user.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Registration, login, logout and password changes (FR-001, FR-002).
 */
@Service
public class AuthService {

    private final OrganisationRepository organisations;
    private final UserRepository users;
    private final UserLocationRepository userLocations;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final LoginAttemptService loginAttempts;
    private final AuditService audit;

    public AuthService(OrganisationRepository organisations, UserRepository users,
                       UserLocationRepository userLocations, PasswordEncoder passwordEncoder, JwtService jwtService,
                       LoginAttemptService loginAttempts, AuditService audit) {
        this.organisations = organisations;
        this.users = users;
        this.userLocations = userLocations;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.loginAttempts = loginAttempts;
        this.audit = audit;
    }

    public record AuthResult(String token, Instant expiresAt, CurrentUserView user) {
    }

    public record CurrentUserView(UUID id, UUID organisationId, String organisationName, String organisationTimezone,
                                  String fullName, String email, Role role, boolean mustChangePassword,
                                  List<UUID> locationIds) {
    }

    @Transactional
    public AuthResult register(AuthController.RegisterRequest req) {
        String email = normaliseEmail(req.adminEmail());
        PasswordPolicy.validate(req.password());
        OrganisationClock.validateZone(req.timezone());
        if (users.existsByEmailIgnoreCase(email)) {
            throw new ApiException(HttpStatus.CONFLICT, "EMAIL_IN_USE", "An account with this email already exists");
        }

        Organisation org = new Organisation();
        org.setName(req.organisationName().trim());
        org.setCountry(req.country().trim());
        org.setTimezone(req.timezone());
        org = organisations.save(org);

        User admin = new User();
        admin.setOrganisationId(org.getId());
        admin.setFullName(req.adminName().trim());
        admin.setEmail(email);
        admin.setPasswordHash(passwordEncoder.encode(req.password()));
        admin.setRole(Role.ADMIN);
        admin.setStatus(User.Status.ACTIVE);
        admin.setMustChangePassword(false);
        admin.setLastLoginAt(Instant.now());
        admin = users.save(admin);

        Map<String, Object> orgSummary = new LinkedHashMap<>();
        orgSummary.put("name", org.getName());
        orgSummary.put("country", org.getCountry());
        orgSummary.put("timezone", org.getTimezone());
        audit.recordAs(org.getId(), admin.getId(), AuditLog.Channel.WEB, "ORGANISATION_CREATED", "ORGANISATION",
                org.getId(), null, orgSummary);
        audit.recordAs(org.getId(), admin.getId(), AuditLog.Channel.WEB, "USER_CREATED", "USER", admin.getId(), null,
                Map.of("email", email, "role", Role.ADMIN.name(), "initialAdmin", true));

        JwtService.IssuedToken token = jwtService.issueAccessToken(admin);
        return new AuthResult(token.token(), token.expiresAt(), view(admin, org));
    }

    @Transactional
    public AuthResult login(String rawEmail, String password) {
        String email = normaliseEmail(rawEmail);
        if (loginAttempts.isBlocked(email)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_ATTEMPTS",
                    "Too many failed sign-in attempts. Try again later.");
        }
        User user = users.findByEmailIgnoreCase(email).orElse(null);
        boolean valid = user != null && user.getPasswordHash() != null
                && passwordEncoder.matches(password, user.getPasswordHash())
                && user.isActive();
        if (!valid) {
            loginAttempts.recordFailure(email);
            throw ApiException.unauthorized("Invalid email or password");
        }
        loginAttempts.recordSuccess(email);
        user.setLastLoginAt(Instant.now());
        users.save(user);
        Organisation org = organisations.findById(user.getOrganisationId())
                .orElseThrow(() -> ApiException.notFound("Organisation"));
        JwtService.IssuedToken token = jwtService.issueAccessToken(user);
        return new AuthResult(token.token(), token.expiresAt(), view(user, org));
    }

    /** Logout revokes all web tokens for the user; MCP connection tokens are revoked separately. */
    @Transactional
    public void logout(AuthenticatedUser me) {
        User user = loadUser(me);
        user.setTokenVersion(user.getTokenVersion() + 1);
        users.save(user);
    }

    @Transactional
    public AuthResult changePassword(AuthenticatedUser me, String currentPassword, String newPassword) {
        User user = loadUser(me);
        if (user.getPasswordHash() == null || !passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw ApiException.validation("Current password is incorrect");
        }
        PasswordPolicy.validate(newPassword);
        if (passwordEncoder.matches(newPassword, user.getPasswordHash())) {
            throw ApiException.validation("New password must be different from the current password");
        }
        boolean wasTemporary = user.isMustChangePassword();
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setMustChangePassword(false);
        user.revokeAllTokens();
        users.save(user);
        audit.record("USER_PASSWORD_CHANGED", "USER", user.getId(), null, Map.of("wasTemporary", wasTemporary));
        Organisation org = organisations.findById(user.getOrganisationId())
                .orElseThrow(() -> ApiException.notFound("Organisation"));
        JwtService.IssuedToken token = jwtService.issueAccessToken(user);
        return new AuthResult(token.token(), token.expiresAt(), view(user, org));
    }

    @Transactional(readOnly = true)
    public CurrentUserView me(AuthenticatedUser me) {
        User user = loadUser(me);
        Organisation org = organisations.findById(user.getOrganisationId())
                .orElseThrow(() -> ApiException.notFound("Organisation"));
        return view(user, org);
    }

    /** Issues a long-lived token for Claude's MCP connection (SRS 11.2). */
    @Transactional
    public JwtService.IssuedToken issueMcpToken(AuthenticatedUser me) {
        User user = loadUser(me);
        audit.record("MCP_TOKEN_ISSUED", "USER", user.getId(), null, Map.of());
        return jwtService.issueMcpToken(user);
    }

    @Transactional
    public void revokeMcpTokens(AuthenticatedUser me) {
        User user = loadUser(me);
        user.setMcpTokenVersion(user.getMcpTokenVersion() + 1);
        users.save(user);
        audit.record("MCP_TOKENS_REVOKED", "USER", user.getId(), null, Map.of());
    }

    private User loadUser(AuthenticatedUser me) {
        return users.findByIdAndOrganisationId(me.userId(), me.organisationId())
                .orElseThrow(() -> ApiException.unauthorized("Account not found"));
    }

    private CurrentUserView view(User user, Organisation org) {
        List<UUID> locationIds = user.getRole() == Role.ADMIN ? List.of()
                : userLocations.findLocationIdsByUserId(user.getId());
        return new CurrentUserView(user.getId(), org.getId(), org.getName(), org.getTimezone(), user.getFullName(),
                user.getEmail(), user.getRole(), user.isMustChangePassword(), locationIds);
    }

    public static String normaliseEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }
}

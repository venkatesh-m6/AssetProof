package com.assetproof.security;

import com.assetproof.audit.AuditLog;
import com.assetproof.common.ApiResponse;
import com.assetproof.user.User;
import com.assetproof.user.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Authenticates Bearer JWTs for both the REST API and the MCP endpoint.
 * The user is reloaded on every request so deactivated users and revoked tokens
 * are rejected immediately (FR-004: deactivated users cannot authenticate).
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    public static final String MCP_PATH = "/mcp";

    private static final Set<String> PASSWORD_CHANGE_ALLOWED = Set.of(
            "/api/v1/auth/me", "/api/v1/auth/change-password", "/api/v1/auth/logout");

    private final JwtService jwtService;
    private final UserRepository users;
    private final ObjectMapper objectMapper;

    public JwtAuthenticationFilter(JwtService jwtService, UserRepository users, ObjectMapper objectMapper) {
        this.jwtService = jwtService;
        this.users = users;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            chain.doFilter(request, response);
            return;
        }
        String path = request.getRequestURI().substring(request.getContextPath().length());
        boolean mcpRequest = path.equals(MCP_PATH) || path.startsWith(MCP_PATH + "/");

        Optional<JwtService.TokenClaims> claims = jwtService.verify(header.substring(7).trim());
        if (claims.isEmpty()) {
            chain.doFilter(request, response); // stays anonymous -> 401 from the entry point
            return;
        }
        JwtService.TokenClaims c = claims.get();
        // MCP tokens are only valid for the MCP endpoint.
        if (JwtService.TYPE_MCP.equals(c.type()) && !mcpRequest) {
            chain.doFilter(request, response);
            return;
        }
        Optional<User> found = users.findById(c.userId());
        if (found.isEmpty()) {
            chain.doFilter(request, response);
            return;
        }
        User user = found.get();
        int expectedVersion = JwtService.TYPE_MCP.equals(c.type()) ? user.getMcpTokenVersion() : user.getTokenVersion();
        if (!user.isActive() || !user.getOrganisationId().equals(c.organisationId())
                || expectedVersion != c.tokenVersion()) {
            chain.doFilter(request, response);
            return;
        }

        AuthenticatedUser principal = new AuthenticatedUser(user.getId(), user.getOrganisationId(), user.getRole(),
                user.getEmail(), user.getFullName(), user.isMustChangePassword(),
                mcpRequest ? AuditLog.Channel.MCP : AuditLog.Channel.WEB);

        if (user.isMustChangePassword() && !PASSWORD_CHANGE_ALLOWED.contains(path)) {
            writeError(response, "PASSWORD_CHANGE_REQUIRED",
                    "You must change your temporary password before continuing");
            return;
        }

        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(principal, null,
                List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name())));
        SecurityContextHolder.getContext().setAuthentication(auth);
        chain.doFilter(request, response);
    }

    private void writeError(HttpServletResponse response, String code, String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), ApiResponse.failure(code, message, null));
    }
}

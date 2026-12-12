package com.assetproof.security;

import com.assetproof.config.AppProperties;
import com.assetproof.user.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;
import java.util.UUID;

/**
 * Issues and verifies HMAC-signed JWTs.
 * <ul>
 *   <li>{@code access} tokens: short-lived, used by the web application.</li>
 *   <li>{@code mcp} tokens: longer-lived, used by Claude's MCP connection; accepted only on /mcp.</li>
 * </ul>
 * Every token carries the user's token version; logout, deactivation and password
 * changes increment it, which revokes all earlier tokens.
 */
@Service
public class JwtService {

    public static final String TYPE_ACCESS = "access";
    public static final String TYPE_MCP = "mcp";

    private static final Logger log = LoggerFactory.getLogger(JwtService.class);

    private final SecretKey key;
    private final AppProperties.Jwt config;

    public JwtService(AppProperties properties) {
        this.config = properties.jwt();
        this.key = resolveKey(config.secret());
    }

    public record IssuedToken(String token, Instant expiresAt) {
    }

    public record TokenClaims(UUID userId, UUID organisationId, int tokenVersion, String type) {
    }

    public IssuedToken issueAccessToken(User user) {
        return issue(user, TYPE_ACCESS, Duration.ofMinutes(config.accessTokenMinutes()));
    }

    public IssuedToken issueMcpToken(User user) {
        return issue(user, TYPE_MCP, Duration.ofDays(config.mcpTokenDays()));
    }

    private IssuedToken issue(User user, String type, Duration ttl) {
        int version = TYPE_MCP.equals(type) ? user.getMcpTokenVersion() : user.getTokenVersion();
        Instant now = Instant.now();
        Instant expires = now.plus(ttl);
        String token = Jwts.builder()
                .issuer(config.issuer())
                .subject(user.getId().toString())
                .claim("org", user.getOrganisationId().toString())
                .claim("ver", version)
                .claim("typ", type)
                .id(UUID.randomUUID().toString())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expires))
                .signWith(key)
                .compact();
        return new IssuedToken(token, expires);
    }

    public Optional<TokenClaims> verify(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(key)
                    .requireIssuer(config.issuer())
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            UUID userId = UUID.fromString(claims.getSubject());
            UUID orgId = UUID.fromString(claims.get("org", String.class));
            Integer version = claims.get("ver", Integer.class);
            String type = claims.get("typ", String.class);
            if (version == null || type == null) {
                return Optional.empty();
            }
            return Optional.of(new TokenClaims(userId, orgId, version, type));
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private static SecretKey resolveKey(String secret) {
        if (secret == null || secret.isBlank()) {
            log.warn("JWT_SECRET is not set. Using a random key for this process only: tokens will not survive "
                    + "a restart. Set JWT_SECRET (base64, at least 32 bytes) in every non-development environment.");
            byte[] random = new byte[48];
            new SecureRandom().nextBytes(random);
            return Keys.hmacShaKeyFor(random);
        }
        byte[] bytes;
        try {
            bytes = Decoders.BASE64.decode(secret);
        } catch (RuntimeException e) {
            throw new IllegalStateException("JWT_SECRET must be base64 encoded");
        }
        if (bytes.length < 32) {
            throw new IllegalStateException("JWT_SECRET must decode to at least 32 bytes");
        }
        return Keys.hmacShaKeyFor(bytes);
    }
}

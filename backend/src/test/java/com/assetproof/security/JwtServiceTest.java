package com.assetproof.security;

import com.assetproof.config.AppProperties;
import com.assetproof.user.Role;
import com.assetproof.user.User;
import org.junit.jupiter.api.Test;

import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JwtServiceTest {

    private static AppProperties props(String secret) {
        return new AppProperties(new AppProperties.Jwt(secret, 60, 30, "assetproof"),
                new AppProperties.Cors(List.of()), new AppProperties.Scheduler(false, "0 0 * * * *", false),
                new AppProperties.Security(5, 15));
    }

    private static User user() {
        User u = new User();
        u.setId(UUID.randomUUID());
        u.setOrganisationId(UUID.randomUUID());
        u.setRole(Role.ADMIN);
        u.setTokenVersion(3);
        u.setMcpTokenVersion(7);
        return u;
    }

    @Test
    void issuesAndVerifiesAccessAndMcpTokens() {
        JwtService jwt = new JwtService(props(Base64.getEncoder().encodeToString(new byte[48])));
        User u = user();
        JwtService.TokenClaims access = jwt.verify(jwt.issueAccessToken(u).token()).orElseThrow();
        assertEquals(u.getId(), access.userId());
        assertEquals(u.getOrganisationId(), access.organisationId());
        assertEquals(3, access.tokenVersion());
        assertEquals(JwtService.TYPE_ACCESS, access.type());
        JwtService.TokenClaims mcp = jwt.verify(jwt.issueMcpToken(u).token()).orElseThrow();
        assertEquals(7, mcp.tokenVersion());
        assertEquals(JwtService.TYPE_MCP, mcp.type());
    }

    @Test
    void rejectsTamperedOrForeignTokens() {
        JwtService jwt = new JwtService(props(Base64.getEncoder().encodeToString(new byte[48])));
        byte[] other = new byte[48];
        other[0] = 1;
        JwtService foreign = new JwtService(props(Base64.getEncoder().encodeToString(other)));
        String token = foreign.issueAccessToken(user()).token();
        assertTrue(jwt.verify(token).isEmpty());
        assertTrue(jwt.verify("not-a-token").isEmpty());
    }

    @Test
    void rejectsShortSecrets() {
        assertThrows(IllegalStateException.class,
                () -> new JwtService(props(Base64.getEncoder().encodeToString(new byte[16]))));
    }
}

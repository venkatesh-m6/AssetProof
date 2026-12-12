package com.assetproof;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.PostgreSQLContainer;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * Boots the full application against a real PostgreSQL (Testcontainers; Docker required).
 * <p>
 * The container is a singleton shared by every integration test class: it is started once here and removed by
 * Testcontainers when the JVM exits. It must not be managed per class with {@code @Testcontainers}/{@code @Container}:
 * that stops it after the first test class while Spring keeps the cached application context, so later classes
 * would connect to a stopped database.
 */
@SpringBootTest(properties = {
        "assetproof.scheduler.enabled=false",
        "assetproof.scheduler.run-on-startup=false",
        "assetproof.jwt.secret=dGVzdC1zZWNyZXQtdGVzdC1zZWNyZXQtdGVzdC1zZWNyZXQtdGVzdC1zZWNyZXQ=",
        "assetproof.security.login-max-failures=1000"
})
@AutoConfigureMockMvc
public abstract class IntegrationTestBase {

    public static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    static {
        POSTGRES.start();
    }

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected ObjectMapper mapper;

    protected record Response(int status, JsonNode body) {
        public JsonNode data() {
            return body.path("data");
        }

        public String errorCode() {
            return body.path("error").path("code").asText();
        }
    }

    /** A signed-in organisation admin. */
    protected record Org(String token, UUID orgId, UUID adminId) {
    }

    protected static LocalDate today() {
        return LocalDate.now(ZONE);
    }

    protected static String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    protected Response call(MockHttpServletRequestBuilder builder, String token, Object body) throws Exception {
        if (token != null) builder.header("Authorization", "Bearer " + token);
        if (body != null) builder.contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(body));
        MvcResult result = mvc.perform(builder).andReturn();
        String content = result.getResponse().getContentAsString();
        return new Response(result.getResponse().getStatus(),
                content.isBlank() ? mapper.createObjectNode() : mapper.readTree(content));
    }

    protected Response getJson(String url, String token) throws Exception {
        return call(get(url), token, null);
    }

    protected Response postJson(String url, String token, Object body) throws Exception {
        return call(post(url), token, body);
    }

    protected Response putJson(String url, String token, Object body) throws Exception {
        return call(put(url), token, body);
    }

    protected Response patchJson(String url, String token, Object body) throws Exception {
        return call(patch(url), token, body);
    }

    protected Org registerOrg() throws Exception {
        String email = unique("admin") + "@example.com";
        Response r = postJson("/api/v1/auth/register", null, Map.of(
                "organisationName", unique("Org"), "adminName", "Asha Admin", "adminEmail", email,
                "password", "Admin1234", "country", "India", "timezone", ZONE.getId()));
        if (r.status() != 201) throw new AssertionError("register failed: " + r.body());
        return new Org(r.data().path("token").asText(), UUID.fromString(r.data().path("user").path("organisationId").asText()),
                UUID.fromString(r.data().path("user").path("id").asText()));
    }

    protected UUID createLocation(String token, String name) throws Exception {
        Response r = postJson("/api/v1/locations", token, Map.of("name", name, "country", "India"));
        if (r.status() != 201) throw new AssertionError("location failed: " + r.body());
        return UUID.fromString(r.data().path("id").asText());
    }

    /** Creates a user with a temporary password, then completes the mandatory first-login change. */
    protected String createUserAndLogin(String adminToken, String role, UUID... locations) throws Exception {
        String email = unique(role.toLowerCase()) + "@example.com";
        Response created = postJson("/api/v1/users", adminToken, Map.of("fullName", role + " User", "email", email,
                "role", role, "locationIds", java.util.List.of(locations)));
        if (created.status() != 201) throw new AssertionError("user failed: " + created.body());
        String temp = created.data().path("temporaryPassword").asText();
        Response login = postJson("/api/v1/auth/login", null, Map.of("email", email, "password", temp));
        String tempToken = login.data().path("token").asText();
        Response changed = postJson("/api/v1/auth/change-password", tempToken,
                Map.of("currentPassword", temp, "newPassword", "Changed1234"));
        if (changed.status() != 200) throw new AssertionError("password change failed: " + changed.body());
        return changed.data().path("token").asText();
    }

    protected UUID userId(String token) throws Exception {
        return UUID.fromString(getJson("/api/v1/auth/me", token).data().path("id").asText());
    }

    protected UUID createAsset(String token, UUID locationId, String code) throws Exception {
        Response r = postJson("/api/v1/assets", token, Map.of("locationId", locationId, "assetCode", code,
                "name", "Generator " + code, "category", "Power"));
        if (r.status() != 201) throw new AssertionError("asset failed: " + r.body());
        return UUID.fromString(r.data().path("id").asText());
    }
}

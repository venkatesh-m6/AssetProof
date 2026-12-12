package com.assetproof.security;

import com.assetproof.common.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

/**
 * Authentication endpoints (SRS 10.1) plus first-login password change and MCP token management.
 */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    public record RegisterRequest(@NotBlank @Size(max = 150) String organisationName,
                                  @NotBlank @Size(max = 150) String adminName,
                                  @NotBlank @Email @Size(max = 255) String adminEmail,
                                  @NotBlank @Size(min = 8, max = 72) String password,
                                  @NotBlank @Size(max = 100) String country,
                                  @NotBlank @Size(max = 80) String timezone) {
    }

    public record LoginRequest(@NotBlank @Email String email, @NotBlank String password) {
    }

    public record ChangePasswordRequest(@NotBlank String currentPassword,
                                        @NotBlank @Size(min = 8, max = 72) String newPassword) {
    }

    public record McpTokenResponse(String token, Instant expiresAt, String endpointPath) {
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<AuthService.AuthResult> register(@Valid @RequestBody RegisterRequest req) {
        return ApiResponse.ok("Organisation registered", authService.register(req));
    }

    @PostMapping("/login")
    public ApiResponse<AuthService.AuthResult> login(@Valid @RequestBody LoginRequest req) {
        return ApiResponse.ok(authService.login(req.email(), req.password()));
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout() {
        authService.logout(CurrentUser.get());
    }

    @GetMapping("/me")
    public ApiResponse<AuthService.CurrentUserView> me() {
        return ApiResponse.ok(authService.me(CurrentUser.get()));
    }

    @PostMapping("/change-password")
    public ApiResponse<AuthService.AuthResult> changePassword(@Valid @RequestBody ChangePasswordRequest req) {
        return ApiResponse.ok("Password changed",
                authService.changePassword(CurrentUser.get(), req.currentPassword(), req.newPassword()));
    }

    @PostMapping("/mcp-token")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<McpTokenResponse> mcpToken() {
        JwtService.IssuedToken token = authService.issueMcpToken(CurrentUser.get());
        return ApiResponse.ok("MCP token issued", new McpTokenResponse(token.token(), token.expiresAt(), "/mcp"));
    }

    @PostMapping("/mcp-token/revoke")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeMcpTokens() {
        authService.revokeMcpTokens(CurrentUser.get());
    }
}

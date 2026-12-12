package com.assetproof.security;

import com.assetproof.audit.AuditLog;
import com.assetproof.user.Role;

import java.util.UUID;

/**
 * Trusted identity of the caller, built server-side from a verified JWT and the database.
 * Organisation and user identity never come from request bodies or MCP tool arguments (FR-020).
 */
public record AuthenticatedUser(UUID userId,
                                UUID organisationId,
                                Role role,
                                String email,
                                String fullName,
                                boolean mustChangePassword,
                                AuditLog.Channel channel) {

    public boolean isAdmin() {
        return role == Role.ADMIN;
    }

    public boolean canManage() {
        return role.canManageOperations();
    }
}

package com.assetproof.user;

/**
 * The four AssetProof roles (SRS section 3).
 */
public enum Role {
    ADMIN,
    MANAGER,
    TECHNICIAN,
    VIEWER;

    public boolean canManageOperations() {
        return this == ADMIN || this == MANAGER;
    }
}

package com.assetproof.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * User-to-location authorisation (SRS 9.1 UserLocation, BR-006, BR-007).
 */
@Entity
@Table(name = "user_locations")
@IdClass(UserLocation.Key.class)
@Getter
@Setter
public class UserLocation {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Id
    @Column(name = "location_id")
    private UUID locationId;

    @Column(name = "organisation_id", nullable = false)
    private UUID organisationId;

    @Column(name = "assigned_at", nullable = false)
    private Instant assignedAt;

    public UserLocation() {
    }

    public UserLocation(UUID userId, UUID locationId, UUID organisationId) {
        this.userId = userId;
        this.locationId = locationId;
        this.organisationId = organisationId;
        this.assignedAt = Instant.now();
    }

    public static class Key implements Serializable {
        private UUID userId;
        private UUID locationId;

        public Key() {
        }

        public Key(UUID userId, UUID locationId) {
            this.userId = userId;
            this.locationId = locationId;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Key k)) return false;
            return Objects.equals(userId, k.userId) && Objects.equals(locationId, k.locationId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(userId, locationId);
        }
    }
}

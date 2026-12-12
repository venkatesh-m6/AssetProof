package com.assetproof.audit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Append-only audit record (FR-018). Marked immutable for Hibernate; the database
 * also rejects UPDATE/DELETE through a trigger.
 */
@Entity
@Immutable
@Table(name = "audit_logs")
@Getter
@Setter
public class AuditLog {

    public enum Channel { WEB, MCP, SYSTEM }

    @Id
    private UUID id;

    @Column(name = "organisation_id", nullable = false)
    private UUID organisationId;

    @Column(name = "actor_user_id")
    private UUID actorUserId;

    @Column(nullable = false, length = 100)
    private String action;

    @Column(name = "entity_type", nullable = false, length = 50)
    private String entityType;

    @Column(name = "entity_id", nullable = false)
    private UUID entityId;

    @Column(name = "asset_id")
    private UUID assetId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Channel channel;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "change_summary", nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> changeSummary;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}

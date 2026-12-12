package com.assetproof.audit;

import com.assetproof.security.AuthenticatedUser;
import com.assetproof.security.CurrentUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Records important business actions (FR-018). Runs inside the caller's transaction,
 * so an audit entry exists only if the business change committed (SRS 6.3).
 */
@Service
public class AuditService {

    private final AuditLogRepository repository;

    public AuditService(AuditLogRepository repository) {
        this.repository = repository;
    }

    /** Records an action performed by the authenticated user (web or MCP channel). */
    @Transactional(propagation = Propagation.REQUIRED)
    public void record(String action, String entityType, UUID entityId, UUID assetId, Map<String, Object> summary) {
        AuthenticatedUser me = CurrentUser.get();
        save(me.organisationId(), me.userId(), me.channel(), action, entityType, entityId, assetId, summary);
    }

    /** Records an action for an explicit actor, used before a security context exists (registration). */
    @Transactional(propagation = Propagation.REQUIRED)
    public void recordAs(UUID organisationId, UUID actorId, AuditLog.Channel channel, String action,
                         String entityType, UUID entityId, UUID assetId, Map<String, Object> summary) {
        save(organisationId, actorId, channel, action, entityType, entityId, assetId, summary);
    }

    /** Records an automatic action performed by the scheduler. */
    @Transactional(propagation = Propagation.REQUIRED)
    public void recordSystem(UUID organisationId, String action, String entityType, UUID entityId, UUID assetId,
                             Map<String, Object> summary) {
        save(organisationId, null, AuditLog.Channel.SYSTEM, action, entityType, entityId, assetId, summary);
    }

    private void save(UUID organisationId, UUID actorId, AuditLog.Channel channel, String action, String entityType,
                      UUID entityId, UUID assetId, Map<String, Object> summary) {
        AuditLog log = new AuditLog();
        log.setId(UUID.randomUUID());
        log.setOrganisationId(organisationId);
        log.setActorUserId(actorId);
        log.setChannel(channel);
        log.setAction(action);
        log.setEntityType(entityType);
        log.setEntityId(entityId);
        log.setAssetId(assetId);
        log.setChangeSummary(summary == null ? new LinkedHashMap<>() : new LinkedHashMap<>(summary));
        log.setCreatedAt(Instant.now());
        repository.save(log);
    }
}

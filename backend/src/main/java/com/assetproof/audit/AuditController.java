package com.assetproof.audit;

import com.assetproof.common.ApiException;
import com.assetproof.common.ApiResponse;
import com.assetproof.common.PageResponse;
import com.assetproof.security.AuthenticatedUser;
import com.assetproof.security.CurrentUser;
import com.assetproof.user.Role;
import com.assetproof.user.User;
import com.assetproof.user.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import jakarta.persistence.criteria.Predicate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Audit history (SRS 12.2 Audit History). Restricted to Admins (SRS 3.1, 13.5).
 */
@RestController
@RequestMapping("/api/v1/audit-logs")
public class AuditController {

    private final AuditLogRepository repository;
    private final AuditViews views;

    public AuditController(AuditLogRepository repository, AuditViews views) {
        this.repository = repository;
        this.views = views;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public ApiResponse<PageResponse<AuditViews.AuditEntry>> list(@RequestParam(required = false) String entityType,
                                                                 @RequestParam(required = false) UUID entityId,
                                                                 @RequestParam(required = false) UUID actorId,
                                                                 @RequestParam(required = false) String action,
                                                                 @RequestParam(required = false) AuditLog.Channel channel,
                                                                 @RequestParam(required = false) Integer page,
                                                                 @RequestParam(required = false) Integer size) {
        AuthenticatedUser me = CurrentUser.get();
        if (me.role() != Role.ADMIN) {
            throw ApiException.forbidden("Only an Admin can view audit records");
        }
        String type = blankToNull(entityType);
        String act = blankToNull(action);
        // Predicates are added only for supplied filters (avoids untyped NULL parameters on PostgreSQL).
        Specification<AuditLog> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            p.add(cb.equal(root.get("organisationId"), me.organisationId()));
            if (type != null) p.add(cb.equal(root.get("entityType"), type));
            if (entityId != null) p.add(cb.equal(root.get("entityId"), entityId));
            if (actorId != null) p.add(cb.equal(root.get("actorUserId"), actorId));
            if (act != null) p.add(cb.equal(root.get("action"), act));
            if (channel != null) p.add(cb.equal(root.get("channel"), channel));
            return cb.and(p.toArray(new Predicate[0]));
        };
        Page<AuditLog> result = repository.findAll(spec,
                PageResponse.pageable(page, size, Sort.by(Sort.Direction.DESC, "createdAt")));
        return ApiResponse.ok(views.toPage(result));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    /** Converts audit rows to API entries with actor names resolved in one query. */
    @Component
    public static class AuditViews {
        private final UserRepository users;

        public AuditViews(UserRepository users) {
            this.users = users;
        }

        public record AuditEntry(UUID id, String action, String entityType, UUID entityId, UUID assetId,
                                 UUID actorUserId, String actorName, AuditLog.Channel channel,
                                 Map<String, Object> changeSummary, Instant createdAt) {
        }

        public PageResponse<AuditEntry> toPage(Page<AuditLog> page) {
            List<AuditEntry> items = toEntries(page.getContent());
            return new PageResponse<>(items, page.getNumber(), page.getSize(), page.getTotalElements(),
                    page.getTotalPages());
        }

        public List<AuditEntry> toEntries(Collection<AuditLog> logs) {
            if (logs.isEmpty()) return List.of();
            UUID orgId = logs.iterator().next().getOrganisationId();
            List<UUID> actorIds = logs.stream().map(AuditLog::getActorUserId).filter(Objects::nonNull).distinct().toList();
            Map<UUID, String> names = actorIds.isEmpty() ? Map.of()
                    : users.findByOrganisationIdAndIdIn(orgId, actorIds).stream()
                    .collect(Collectors.toMap(User::getId, User::getFullName, (a, b) -> a));
            Function<UUID, String> nameOf = id -> id == null ? "System" : names.getOrDefault(id, "Unknown user");
            return logs.stream().map(l -> new AuditEntry(l.getId(), l.getAction(), l.getEntityType(), l.getEntityId(),
                    l.getAssetId(), l.getActorUserId(), nameOf.apply(l.getActorUserId()), l.getChannel(),
                    l.getChangeSummary(), l.getCreatedAt())).toList();
        }
    }
}

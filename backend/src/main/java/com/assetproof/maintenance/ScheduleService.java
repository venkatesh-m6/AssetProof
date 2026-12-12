package com.assetproof.maintenance;

import com.assetproof.asset.Asset;
import com.assetproof.asset.AssetService;
import com.assetproof.audit.AuditService;
import com.assetproof.common.ApiException;
import com.assetproof.common.PageResponse;
import com.assetproof.location.Location;
import com.assetproof.location.LocationRepository;
import com.assetproof.organisation.OrganisationClock;
import com.assetproof.security.AccessPolicy;
import com.assetproof.security.AuthenticatedUser;
import com.assetproof.user.Role;
import com.assetproof.user.User;
import com.assetproof.user.UserLocationRepository;
import com.assetproof.user.UserRepository;
import com.assetproof.workorder.Priority;
import com.assetproof.workorder.WorkType;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Maintenance schedule management (FR-006). Only Admins and Managers manage schedules (BR-008).
 */
@Service
public class ScheduleService {

    private final MaintenanceScheduleRepository schedules;
    private final AssetService assetService;
    private final LocationRepository locations;
    private final UserRepository users;
    private final UserLocationRepository userLocations;
    private final OrganisationClock clock;
    private final AccessPolicy access;
    private final AuditService audit;

    public ScheduleService(MaintenanceScheduleRepository schedules, AssetService assetService,
                           LocationRepository locations, UserRepository users, UserLocationRepository userLocations,
                           OrganisationClock clock, AccessPolicy access, AuditService audit) {
        this.schedules = schedules;
        this.assetService = assetService;
        this.locations = locations;
        this.users = users;
        this.userLocations = userLocations;
        this.clock = clock;
        this.access = access;
        this.audit = audit;
    }

    public record ChecklistItemInput(@NotBlank @Size(max = 250) String description, Boolean required) {
    }

    public record ScheduleRequest(@NotNull UUID assetId,
                                  @NotBlank @Size(max = 150) String name,
                                  @Size(max = 5000) String description,
                                  WorkType workType,
                                  Priority priority,
                                  @NotNull FrequencyType frequencyType,
                                  @Min(1) @Max(3650) Integer intervalValue,
                                  @NotNull LocalDate startDate,
                                  @Valid @Size(max = 100) List<ChecklistItemInput> checklistItems,
                                  UUID defaultAssigneeId) {
    }

    public record ScheduleResponse(UUID id, UUID assetId, String assetCode, String assetName, UUID locationId,
                                   String locationName, String name, String description, WorkType workType,
                                   Priority priority, FrequencyType frequencyType, int intervalValue,
                                   LocalDate startDate, LocalDate nextDueDate, String timezone,
                                   List<MaintenanceSchedule.ChecklistTemplateItem> checklistItems,
                                   UUID defaultAssigneeId, String defaultAssigneeName,
                                   MaintenanceSchedule.Status status, String pauseReason, UUID createdBy,
                                   Instant createdAt, Instant updatedAt) {
    }

    @Transactional
    public ScheduleResponse create(AuthenticatedUser me, ScheduleRequest req) {
        Asset asset = assetService.load(me, req.assetId());
        access.requireManagerForLocation(me, asset.getLocationId());
        if (asset.getStatus() != Asset.Status.ACTIVE) {
            throw ApiException.validation("Schedules can only be created for active assets");
        }
        ZoneId zone = zoneFor(me, asset);
        MaintenanceSchedule s = new MaintenanceSchedule();
        s.setOrganisationId(me.organisationId());
        s.setAssetId(asset.getId());
        s.setTimezone(zone.getId());
        s.setCreatedBy(me.userId());
        s.setStatus(MaintenanceSchedule.Status.ACTIVE);
        apply(me, asset, s, req);
        s.setNextDueDate(firstDueFrom(s, clock.today(zone)));
        s = schedules.save(s);
        audit.record("SCHEDULE_CREATED", "SCHEDULE", s.getId(), asset.getId(), describe(s));
        return toResponses(me, List.of(s)).get(0);
    }

    @Transactional(readOnly = true)
    public PageResponse<ScheduleResponse> list(AuthenticatedUser me, UUID assetId, UUID locationId,
                                               MaintenanceSchedule.Status status, Integer page, Integer size) {
        AccessPolicy.LocationScope scope = access.scopeOf(me);
        Collection<UUID> locationFilter = scope.effectiveFilter(locationId);
        if (locationFilter != null && locationFilter.isEmpty()) {
            return PageResponse.of(List.of(), page == null ? 0 : page, size == null ? 20 : size, 0);
        }
        Specification<MaintenanceSchedule> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            p.add(cb.equal(root.get("organisationId"), me.organisationId()));
            if (assetId != null) p.add(cb.equal(root.get("assetId"), assetId));
            if (status != null) p.add(cb.equal(root.get("status"), status));
            if (locationFilter != null) {
                Subquery<UUID> sub = query.subquery(UUID.class);
                Root<Asset> a = sub.from(Asset.class);
                sub.select(a.<UUID>get("id")).where(a.get("locationId").in(locationFilter));
                p.add(root.get("assetId").in(sub));
            }
            return cb.and(p.toArray(new Predicate[0]));
        };
        Page<MaintenanceSchedule> result = schedules.findAll(spec,
                PageResponse.pageable(page, size, Sort.by("nextDueDate", "name")));
        List<ScheduleResponse> items = toResponses(me, result.getContent());
        return new PageResponse<>(items, result.getNumber(), result.getSize(), result.getTotalElements(),
                result.getTotalPages());
    }

    @Transactional(readOnly = true)
    public ScheduleResponse get(AuthenticatedUser me, UUID id) {
        MaintenanceSchedule s = load(me, id);
        Asset asset = assetService.load(me, s.getAssetId());
        access.requireLocation(me, asset.getLocationId());
        return toResponses(me, List.of(s)).get(0);
    }

    @Transactional
    public ScheduleResponse update(AuthenticatedUser me, UUID id, ScheduleRequest req) {
        MaintenanceSchedule s = load(me, id);
        Asset asset = assetService.load(me, s.getAssetId());
        access.requireManagerForLocation(me, asset.getLocationId());
        if (!asset.getId().equals(req.assetId())) {
            throw ApiException.validation("A schedule cannot be moved to a different asset; create a new schedule");
        }
        Map<String, Object> before = describe(s);
        boolean recurrenceChanged = s.getFrequencyType() != req.frequencyType()
                || s.getIntervalValue() != (req.intervalValue() == null ? 1 : req.intervalValue())
                || !s.getStartDate().equals(req.startDate());
        apply(me, asset, s, req);
        if (recurrenceChanged) {
            s.setNextDueDate(firstDueFrom(s, clock.today(OrganisationClock.parseZone(s.getTimezone()))));
        }
        schedules.save(s);
        Map<String, Object> after = describe(s);
        Map<String, Object> changes = new LinkedHashMap<>();
        for (String key : after.keySet()) {
            if (!Objects.equals(before.get(key), after.get(key))) {
                Map<String, Object> c = new LinkedHashMap<>();
                c.put("from", before.get(key));
                c.put("to", after.get(key));
                changes.put(key, c);
            }
        }
        if (!changes.isEmpty()) {
            audit.record("SCHEDULE_UPDATED", "SCHEDULE", s.getId(), asset.getId(), changes);
        }
        return toResponses(me, List.of(s)).get(0);
    }

    @Transactional
    public ScheduleResponse pause(AuthenticatedUser me, UUID id) {
        MaintenanceSchedule s = load(me, id);
        Asset asset = assetService.load(me, s.getAssetId());
        access.requireManagerForLocation(me, asset.getLocationId());
        if (s.getStatus() == MaintenanceSchedule.Status.PAUSED) {
            throw ApiException.invalidTransition("Schedule is already paused");
        }
        s.setStatus(MaintenanceSchedule.Status.PAUSED);
        s.setPauseReason(MaintenanceSchedule.PAUSE_REASON_MANUAL);
        schedules.save(s);
        audit.record("SCHEDULE_PAUSED", "SCHEDULE", s.getId(), asset.getId(),
                Map.of("reason", MaintenanceSchedule.PAUSE_REASON_MANUAL));
        return toResponses(me, List.of(s)).get(0);
    }

    /** Resumes from today: occurrences missed while paused are not back-filled. */
    @Transactional
    public ScheduleResponse resume(AuthenticatedUser me, UUID id) {
        MaintenanceSchedule s = load(me, id);
        Asset asset = assetService.load(me, s.getAssetId());
        access.requireManagerForLocation(me, asset.getLocationId());
        if (s.getStatus() == MaintenanceSchedule.Status.ACTIVE) {
            throw ApiException.invalidTransition("Schedule is already active");
        }
        if (asset.getStatus() != Asset.Status.ACTIVE) {
            throw ApiException.validation("Reactivate the asset before resuming its schedules");
        }
        LocalDate today = clock.today(OrganisationClock.parseZone(s.getTimezone()));
        if (s.getNextDueDate().isBefore(today)) {
            s.setNextDueDate(firstDueFrom(s, today));
        }
        s.setStatus(MaintenanceSchedule.Status.ACTIVE);
        s.setPauseReason(null);
        schedules.save(s);
        audit.record("SCHEDULE_RESUMED", "SCHEDULE", s.getId(), asset.getId(),
                Map.of("nextDueDate", s.getNextDueDate().toString()));
        return toResponses(me, List.of(s)).get(0);
    }

    private MaintenanceSchedule load(AuthenticatedUser me, UUID id) {
        return schedules.findByIdAndOrganisationId(id, me.organisationId())
                .orElseThrow(() -> ApiException.notFound("Schedule"));
    }

    private ZoneId zoneFor(AuthenticatedUser me, Asset asset) {
        Location location = locations.findByIdAndOrganisationId(asset.getLocationId(), me.organisationId())
                .orElseThrow(() -> ApiException.notFound("Location"));
        if (location.getTimezone() != null && !location.getTimezone().isBlank()) {
            return OrganisationClock.parseZone(location.getTimezone());
        }
        return clock.zoneOf(me.organisationId());
    }

    static LocalDate firstDueFrom(MaintenanceSchedule s, LocalDate today) {
        return RecurrenceCalculator.firstOnOrAfter(s.getStartDate(), s.getFrequencyType(), s.getIntervalValue(), today);
    }

    private void apply(AuthenticatedUser me, Asset asset, MaintenanceSchedule s, ScheduleRequest req) {
        WorkType workType = req.workType() == null ? WorkType.PREVENTIVE_MAINTENANCE : req.workType();
        if (workType != WorkType.PREVENTIVE_MAINTENANCE && workType != WorkType.INSPECTION) {
            throw ApiException.validation("Schedules generate preventive maintenance or inspection work only");
        }
        List<MaintenanceSchedule.ChecklistTemplateItem> checklist = req.checklistItems() == null ? List.of()
                : req.checklistItems().stream()
                .map(i -> new MaintenanceSchedule.ChecklistTemplateItem(i.description().trim(),
                        i.required() == null || i.required()))
                .toList();
        if (workType == WorkType.INSPECTION && checklist.isEmpty()) {
            throw ApiException.validation("Inspection schedules need at least one checklist item");
        }
        if (req.defaultAssigneeId() != null) {
            User tech = users.findByIdAndOrganisationId(req.defaultAssigneeId(), me.organisationId())
                    .orElseThrow(() -> ApiException.validation("Default assignee not found"));
            if (tech.getRole() != Role.TECHNICIAN || !tech.isActive()
                    || !userLocations.existsByUserIdAndLocationId(tech.getId(), asset.getLocationId())) {
                throw ApiException.validation("Default assignee must be an active technician authorised for the asset's location");
            }
        }
        s.setName(req.name().trim());
        s.setDescription(req.description() == null || req.description().isBlank() ? null : req.description().trim());
        s.setWorkType(workType);
        s.setPriority(req.priority() == null ? Priority.MEDIUM : req.priority());
        s.setFrequencyType(req.frequencyType());
        s.setIntervalValue(req.intervalValue() == null ? 1 : req.intervalValue());
        s.setStartDate(req.startDate());
        s.setChecklistTemplate(new ArrayList<>(checklist));
        s.setDefaultAssignee(req.defaultAssigneeId());
    }

    private static Map<String, Object> describe(MaintenanceSchedule s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", s.getName());
        m.put("workType", s.getWorkType().name());
        m.put("priority", s.getPriority().name());
        m.put("frequencyType", s.getFrequencyType().name());
        m.put("intervalValue", s.getIntervalValue());
        m.put("startDate", s.getStartDate().toString());
        m.put("nextDueDate", s.getNextDueDate() == null ? null : s.getNextDueDate().toString());
        m.put("checklistItemCount", s.getChecklistTemplate() == null ? 0 : s.getChecklistTemplate().size());
        m.put("defaultAssignee", s.getDefaultAssignee() == null ? null : s.getDefaultAssignee().toString());
        return m;
    }

    List<ScheduleResponse> toResponses(AuthenticatedUser me, List<MaintenanceSchedule> list) {
        if (list.isEmpty()) return List.of();
        List<UUID> assetIds = list.stream().map(MaintenanceSchedule::getAssetId).distinct().toList();
        Map<UUID, Asset> assets = assetIds.stream().map(id -> assetService.load(me, id))
                .collect(Collectors.toMap(Asset::getId, Function.identity()));
        List<UUID> locationIds = assets.values().stream().map(Asset::getLocationId).distinct().toList();
        Map<UUID, String> locationNames = locations.findByOrganisationIdAndIdInOrderByName(me.organisationId(), locationIds)
                .stream().collect(Collectors.toMap(Location::getId, Location::getName));
        List<UUID> assigneeIds = list.stream().map(MaintenanceSchedule::getDefaultAssignee).filter(Objects::nonNull)
                .distinct().toList();
        Map<UUID, String> assigneeNames = assigneeIds.isEmpty() ? Map.of()
                : users.findByOrganisationIdAndIdIn(me.organisationId(), assigneeIds).stream()
                .collect(Collectors.toMap(User::getId, User::getFullName));
        return list.stream().map(s -> {
            Asset a = assets.get(s.getAssetId());
            return new ScheduleResponse(s.getId(), a.getId(), a.getAssetCode(), a.getName(), a.getLocationId(),
                    locationNames.get(a.getLocationId()), s.getName(), s.getDescription(), s.getWorkType(),
                    s.getPriority(), s.getFrequencyType(), s.getIntervalValue(), s.getStartDate(), s.getNextDueDate(),
                    s.getTimezone(), s.getChecklistTemplate(), s.getDefaultAssignee(),
                    s.getDefaultAssignee() == null ? null : assigneeNames.get(s.getDefaultAssignee()), s.getStatus(),
                    s.getPauseReason(), s.getCreatedBy(), s.getCreatedAt(), s.getUpdatedAt());
        }).toList();
    }
}

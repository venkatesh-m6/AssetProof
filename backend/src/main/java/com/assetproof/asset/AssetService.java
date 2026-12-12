package com.assetproof.asset;

import com.assetproof.audit.AuditService;
import com.assetproof.common.ApiException;
import com.assetproof.common.PageResponse;
import com.assetproof.location.Location;
import com.assetproof.location.LocationRepository;
import com.assetproof.maintenance.MaintenanceSchedule;
import com.assetproof.maintenance.MaintenanceScheduleRepository;
import com.assetproof.security.AccessPolicy;
import com.assetproof.security.AuthenticatedUser;
import com.assetproof.workorder.WorkOrderRepository;
import com.assetproof.workorder.WorkOrderStatus;
import jakarta.persistence.criteria.Predicate;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Equipment register (FR-005, FR-022). Assets are never physically deleted.
 */
@Service
public class AssetService {

    private final AssetRepository assets;
    private final LocationRepository locations;
    private final MaintenanceScheduleRepository schedules;
    private final WorkOrderRepository workOrders;
    private final AccessPolicy access;
    private final AuditService audit;

    public AssetService(AssetRepository assets, LocationRepository locations, MaintenanceScheduleRepository schedules,
                        WorkOrderRepository workOrders, AccessPolicy access, AuditService audit) {
        this.assets = assets;
        this.locations = locations;
        this.schedules = schedules;
        this.workOrders = workOrders;
        this.access = access;
        this.audit = audit;
    }

    public record AssetRequest(@NotNull UUID locationId,
                               @NotBlank @Size(max = 80) String assetCode,
                               @NotBlank @Size(max = 150) String name,
                               @NotBlank @Size(max = 100) String category,
                               @Size(max = 150) String manufacturer,
                               @Size(max = 150) String model,
                               @Size(max = 150) String serialNumber,
                               LocalDate installationDate,
                               LocalDate purchaseDate,
                               LocalDate warrantyEndDate,
                               @Size(max = 150) String supplier,
                               @Size(max = 5000) String description) {
    }

    public record StatusRequest(@NotNull Asset.Status status, @Size(max = 1000) String reason) {
    }

    public record AssetResponse(UUID id, UUID locationId, String locationName, String assetCode, String name,
                                String category, String manufacturer, String model, String serialNumber,
                                LocalDate installationDate, LocalDate purchaseDate, LocalDate warrantyEndDate,
                                String supplier, String description, Asset.Status status, Instant createdAt,
                                Instant updatedAt) {
    }

    @Transactional
    public AssetResponse create(AuthenticatedUser me, AssetRequest req) {
        Location location = loadLocation(me, req.locationId());
        access.requireManagerForLocation(me, location.getId());
        if (location.getStatus() != Location.Status.ACTIVE) {
            throw ApiException.validation("Assets cannot be added to a deactivated location");
        }
        validateDates(req);
        String code = req.assetCode().trim();
        if (assets.existsByOrganisationIdAndAssetCodeIgnoreCase(me.organisationId(), code)) {
            throw new ApiException(HttpStatus.CONFLICT, "DUPLICATE_ASSET_CODE", "Asset code already exists");
        }
        Asset a = new Asset();
        a.setOrganisationId(me.organisationId());
        apply(a, req);
        a.setStatus(Asset.Status.ACTIVE);
        a = assets.save(a);
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("assetCode", a.getAssetCode());
        summary.put("name", a.getName());
        summary.put("locationId", a.getLocationId().toString());
        audit.record("ASSET_CREATED", "ASSET", a.getId(), a.getId(), summary);
        return toResponse(a, location.getName());
    }

    @Transactional(readOnly = true)
    public PageResponse<AssetResponse> list(AuthenticatedUser me, UUID locationId, String category,
                                            Asset.Status status, String search, Integer page, Integer size) {
        AccessPolicy.LocationScope scope = access.scopeOf(me);
        Collection<UUID> locationFilter = scope.effectiveFilter(locationId);
        if (locationFilter != null && locationFilter.isEmpty()) {
            return PageResponse.of(List.of(), page == null ? 0 : page, size == null ? 20 : size, 0);
        }
        String pattern = search == null || search.isBlank() ? null : "%" + search.trim().toLowerCase() + "%";
        String categoryFilter = category == null || category.isBlank() ? null : category.trim().toLowerCase();
        Specification<Asset> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            p.add(cb.equal(root.get("organisationId"), me.organisationId()));
            if (locationFilter != null) p.add(root.get("locationId").in(locationFilter));
            if (categoryFilter != null) p.add(cb.equal(cb.lower(root.<String>get("category")), categoryFilter));
            if (status != null) p.add(cb.equal(root.get("status"), status));
            if (pattern != null) {
                p.add(cb.or(cb.like(cb.lower(root.<String>get("name")), pattern),
                        cb.like(cb.lower(root.<String>get("assetCode")), pattern),
                        cb.like(cb.lower(root.<String>get("serialNumber")), pattern)));
            }
            return cb.and(p.toArray(new Predicate[0]));
        };
        Page<Asset> result = assets.findAll(spec, PageResponse.pageable(page, size, Sort.by("assetCode")));
        Map<UUID, String> locationNames = locationNames(me, result.getContent().stream().map(Asset::getLocationId).toList());
        return PageResponse.of(result, a -> toResponse(a, locationNames.get(a.getLocationId())));
    }

    @Transactional(readOnly = true)
    public AssetResponse get(AuthenticatedUser me, UUID id) {
        Asset a = loadForRead(me, id);
        return toResponse(a, loadLocation(me, a.getLocationId()).getName());
    }

    @Transactional(readOnly = true)
    public List<String> categories(AuthenticatedUser me) {
        return assets.findCategories(me.organisationId());
    }

    @Transactional
    public AssetResponse update(AuthenticatedUser me, UUID id, AssetRequest req) {
        Asset a = load(me, id);
        access.requireManagerForLocation(me, a.getLocationId());
        validateDates(req);
        Location target = loadLocation(me, req.locationId());
        boolean moving = !target.getId().equals(a.getLocationId());
        if (moving) {
            access.requireManagerForLocation(me, target.getId());
            if (target.getStatus() != Location.Status.ACTIVE) {
                throw ApiException.validation("Assets cannot be moved to a deactivated location");
            }
        }
        String code = req.assetCode().trim();
        if (assets.existsByOrganisationIdAndAssetCodeIgnoreCaseAndIdNot(me.organisationId(), code, id)) {
            throw new ApiException(HttpStatus.CONFLICT, "DUPLICATE_ASSET_CODE", "Asset code already exists");
        }
        Map<String, Object> changes = diff(a, req);
        apply(a, req);
        assets.save(a);
        if (moving) {
            workOrders.moveOutstandingWork(a.getId(), target.getId(), WorkOrderStatus.NON_FINAL);
        }
        if (!changes.isEmpty()) {
            audit.record("ASSET_UPDATED", "ASSET", a.getId(), a.getId(), changes);
        }
        return toResponse(a, target.getName());
    }

    /**
     * Status changes: deactivate, retire, reactivate (FR-005, FR-022).
     * Retiring pauses every active schedule so no new scheduled work is generated (BR-012).
     * Reactivating does not resume schedules automatically; they are resumed explicitly.
     */
    @Transactional
    public AssetResponse changeStatus(AuthenticatedUser me, UUID id, Asset.Status target, String reason) {
        Asset a = load(me, id);
        access.requireManagerForLocation(me, a.getLocationId());
        Asset.Status from = a.getStatus();
        if (from == target) {
            throw ApiException.invalidTransition("Asset is already " + target);
        }
        a.setStatus(target);
        assets.save(a);

        List<String> pausedSchedules = new ArrayList<>();
        if (target == Asset.Status.RETIRED) {
            for (MaintenanceSchedule s : schedules.findByAssetIdAndStatus(a.getId(), MaintenanceSchedule.Status.ACTIVE)) {
                s.setStatus(MaintenanceSchedule.Status.PAUSED);
                s.setPauseReason(MaintenanceSchedule.PAUSE_REASON_ASSET_RETIRED);
                schedules.save(s);
                pausedSchedules.add(s.getId().toString());
                audit.record("SCHEDULE_PAUSED", "SCHEDULE", s.getId(), a.getId(),
                        Map.of("reason", MaintenanceSchedule.PAUSE_REASON_ASSET_RETIRED));
            }
        }
        String action = switch (target) {
            case RETIRED -> "ASSET_RETIRED";
            case DEACTIVATED -> "ASSET_DEACTIVATED";
            case ACTIVE -> from == Asset.Status.RETIRED ? "ASSET_REACTIVATED" : "ASSET_ACTIVATED";
        };
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("from", from.name());
        summary.put("to", target.name());
        if (reason != null && !reason.isBlank()) summary.put("reason", reason.trim());
        if (!pausedSchedules.isEmpty()) summary.put("pausedScheduleIds", pausedSchedules);
        audit.record(action, "ASSET", a.getId(), a.getId(), summary);
        return toResponse(a, loadLocation(me, a.getLocationId()).getName());
    }

    /** Loads an asset the caller may view (any role, restricted to permitted locations). */
    public Asset loadForRead(AuthenticatedUser me, UUID id) {
        Asset a = load(me, id);
        access.requireLocation(me, a.getLocationId());
        return a;
    }

    public Asset load(AuthenticatedUser me, UUID id) {
        return assets.findByIdAndOrganisationId(id, me.organisationId())
                .orElseThrow(() -> ApiException.notFound("Asset"));
    }

    private Location loadLocation(AuthenticatedUser me, UUID id) {
        return locations.findByIdAndOrganisationId(id, me.organisationId())
                .orElseThrow(() -> ApiException.notFound("Location"));
    }

    private Map<UUID, String> locationNames(AuthenticatedUser me, Collection<UUID> ids) {
        if (ids.isEmpty()) return Map.of();
        return locations.findByOrganisationIdAndIdInOrderByName(me.organisationId(), ids.stream().distinct().toList())
                .stream().collect(Collectors.toMap(Location::getId, Location::getName));
    }

    private static void validateDates(AssetRequest req) {
        LocalDate today = LocalDate.now().plusDays(1);
        if (req.purchaseDate() != null && req.purchaseDate().isAfter(today)) {
            throw ApiException.validation("Purchase date cannot be in the future");
        }
        if (req.installationDate() != null && req.purchaseDate() != null
                && req.installationDate().isBefore(req.purchaseDate())) {
            throw ApiException.validation("Installation date cannot be before the purchase date");
        }
        if (req.warrantyEndDate() != null && req.purchaseDate() != null
                && req.warrantyEndDate().isBefore(req.purchaseDate())) {
            throw ApiException.validation("Warranty end date cannot be before the purchase date");
        }
    }

    private static void apply(Asset a, AssetRequest req) {
        a.setLocationId(req.locationId());
        a.setAssetCode(req.assetCode().trim());
        a.setName(req.name().trim());
        a.setCategory(req.category().trim());
        a.setManufacturer(blankToNull(req.manufacturer()));
        a.setModel(blankToNull(req.model()));
        a.setSerialNumber(blankToNull(req.serialNumber()));
        a.setInstallationDate(req.installationDate());
        a.setPurchaseDate(req.purchaseDate());
        a.setWarrantyEndDate(req.warrantyEndDate());
        a.setSupplier(blankToNull(req.supplier()));
        a.setDescription(blankToNull(req.description()));
    }

    private static Map<String, Object> diff(Asset a, AssetRequest req) {
        Map<String, Object> changes = new LinkedHashMap<>();
        put(changes, "locationId", a.getLocationId(), req.locationId());
        put(changes, "assetCode", a.getAssetCode(), req.assetCode().trim());
        put(changes, "name", a.getName(), req.name().trim());
        put(changes, "category", a.getCategory(), req.category().trim());
        put(changes, "manufacturer", a.getManufacturer(), blankToNull(req.manufacturer()));
        put(changes, "model", a.getModel(), blankToNull(req.model()));
        put(changes, "serialNumber", a.getSerialNumber(), blankToNull(req.serialNumber()));
        put(changes, "installationDate", a.getInstallationDate(), req.installationDate());
        put(changes, "purchaseDate", a.getPurchaseDate(), req.purchaseDate());
        put(changes, "warrantyEndDate", a.getWarrantyEndDate(), req.warrantyEndDate());
        put(changes, "supplier", a.getSupplier(), blankToNull(req.supplier()));
        put(changes, "description", a.getDescription(), blankToNull(req.description()));
        return changes;
    }

    private static void put(Map<String, Object> changes, String field, Object from, Object to) {
        if (!Objects.equals(from, to)) {
            Map<String, Object> c = new LinkedHashMap<>();
            c.put("from", from == null ? null : from.toString());
            c.put("to", to == null ? null : to.toString());
            changes.put(field, c);
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static AssetResponse toResponse(Asset a, String locationName) {
        return new AssetResponse(a.getId(), a.getLocationId(), locationName, a.getAssetCode(), a.getName(),
                a.getCategory(), a.getManufacturer(), a.getModel(), a.getSerialNumber(), a.getInstallationDate(),
                a.getPurchaseDate(), a.getWarrantyEndDate(), a.getSupplier(), a.getDescription(), a.getStatus(),
                a.getCreatedAt(), a.getUpdatedAt());
    }
}

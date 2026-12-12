package com.assetproof.workorder;

import com.assetproof.asset.Asset;
import com.assetproof.asset.AssetRepository;
import com.assetproof.location.Location;
import com.assetproof.location.LocationRepository;
import com.assetproof.user.User;
import com.assetproof.user.UserRepository;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Builds work-order responses with asset, location and user names resolved in batch queries.
 */
@Component
public class WorkOrderViews {

    private final AssetRepository assets;
    private final LocationRepository locations;
    private final UserRepository users;

    public WorkOrderViews(AssetRepository assets, LocationRepository locations, UserRepository users) {
        this.assets = assets;
        this.locations = locations;
        this.users = users;
    }

    public List<WorkOrderDtos.WorkOrderResponse> toResponses(UUID orgId, Collection<WorkOrder> list, LocalDate today) {
        if (list.isEmpty()) return List.of();
        Map<UUID, Asset> assetMap = assets.findByOrganisationIdAndIdIn(orgId,
                        list.stream().map(WorkOrder::getAssetId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(Asset::getId, Function.identity()));
        Map<UUID, String> locationNames = locations.findByOrganisationIdAndIdInOrderByName(orgId,
                        list.stream().map(WorkOrder::getLocationId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(Location::getId, Location::getName));
        Map<UUID, String> userNames = userNames(orgId, list.stream()
                .flatMap(w -> Stream.of(w.getAssignedTo(), w.getCreatedBy(), w.getSubmittedBy()))
                .filter(Objects::nonNull).collect(Collectors.toSet()));
        return list.stream().map(w -> {
            Asset a = assetMap.get(w.getAssetId());
            return new WorkOrderDtos.WorkOrderResponse(w.getId(), w.getWorkOrderNumber(), w.getTitle(),
                    w.getDescription(), w.getWorkType(), w.getPriority(), w.getStatus(), w.isOverdue(today),
                    w.getDueDate(), w.getSource(), w.getAssetId(), a == null ? null : a.getAssetCode(),
                    a == null ? null : a.getName(), w.getLocationId(), locationNames.get(w.getLocationId()),
                    w.getScheduleId(), w.getScheduledOccurrenceDate(), w.getOriginWorkOrderId(), w.getAssignedTo(),
                    name(userNames, w.getAssignedTo()), w.getInspectionOutcome(), w.getCompletionNotes(),
                    w.getCreatedBy(), w.getCreatedBy() == null ? "System (scheduler)" : name(userNames, w.getCreatedBy()),
                    w.getSubmittedBy(), name(userNames, w.getSubmittedBy()), w.getSubmittedAt(), w.getCompletedAt(),
                    w.getCancelledAt(), w.getReopenCount(), w.getCreatedAt(), w.getUpdatedAt());
        }).toList();
    }

    public WorkOrderDtos.WorkOrderResponse toResponse(UUID orgId, WorkOrder w, LocalDate today) {
        return toResponses(orgId, List.of(w), today).get(0);
    }

    public Map<UUID, String> userNames(UUID orgId, Set<UUID> ids) {
        if (ids.isEmpty()) return Map.of();
        return users.findByOrganisationIdAndIdIn(orgId, new HashSet<>(ids)).stream()
                .collect(Collectors.toMap(User::getId, User::getFullName));
    }

    private static String name(Map<UUID, String> names, UUID id) {
        return id == null ? null : names.getOrDefault(id, "Unknown user");
    }
}

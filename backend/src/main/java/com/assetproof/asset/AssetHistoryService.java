package com.assetproof.asset;

import com.assetproof.audit.AuditController;
import com.assetproof.audit.AuditLog;
import com.assetproof.audit.AuditLogRepository;
import com.assetproof.common.PageResponse;
import com.assetproof.security.AuthenticatedUser;
import com.assetproof.user.Role;
import com.assetproof.workorder.WorkOrderRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * Asset service history (FR-017): maintenance, inspections, repairs, submissions, reviews,
 * reopening, asset status changes and schedule changes, newest first. Built from the
 * append-only audit trail, so retiring an asset or deactivating a user never erases it.
 * Technicians see only the history of work assigned to them (SRS 3.5).
 */
@Service
public class AssetHistoryService {

    private final AssetService assetService;
    private final AuditLogRepository auditLogs;
    private final WorkOrderRepository workOrders;
    private final AuditController.AuditViews views;

    public AssetHistoryService(AssetService assetService, AuditLogRepository auditLogs, WorkOrderRepository workOrders,
                               AuditController.AuditViews views) {
        this.assetService = assetService;
        this.auditLogs = auditLogs;
        this.workOrders = workOrders;
        this.views = views;
    }

    @Transactional(readOnly = true)
    public PageResponse<AuditController.AuditViews.AuditEntry> history(AuthenticatedUser me, UUID assetId,
                                                                        Integer page, Integer size) {
        Asset asset = assetService.loadForRead(me, assetId);
        Pageable pageable = PageResponse.pageable(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<AuditLog> result;
        if (me.role() == Role.TECHNICIAN) {
            List<UUID> mine = workOrders.findIdsByAssetIdAndAssignedTo(asset.getId(), me.userId());
            if (mine.isEmpty()) {
                return PageResponse.of(List.of(), pageable.getPageNumber(), pageable.getPageSize(), 0);
            }
            result = auditLogs.findAssetHistoryForWorkOrders(me.organisationId(), asset.getId(), mine, pageable);
        } else {
            result = auditLogs.findByOrganisationIdAndAssetId(me.organisationId(), asset.getId(), pageable);
        }
        return views.toPage(result);
    }
}

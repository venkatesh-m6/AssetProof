package com.assetproof.maintenance;

import com.assetproof.asset.Asset;
import com.assetproof.asset.AssetRepository;
import com.assetproof.audit.AuditService;
import com.assetproof.inspection.ChecklistItem;
import com.assetproof.inspection.ChecklistItemRepository;
import com.assetproof.organisation.OrganisationClock;
import com.assetproof.user.Role;
import com.assetproof.user.User;
import com.assetproof.user.UserLocationRepository;
import com.assetproof.user.UserRepository;
import com.assetproof.workorder.WorkOrder;
import com.assetproof.workorder.WorkOrderRepository;
import com.assetproof.workorder.WorkOrderStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Automatic work-order generation (FR-007).
 *
 * <p>For each active schedule whose next due date has arrived (in the schedule's time zone):
 * <ol>
 *   <li>The schedule row is locked ({@code FOR UPDATE SKIP LOCKED}); concurrent runs skip it.</li>
 *   <li>If the schedule still has outstanding work, nothing is generated: the original overdue
 *       work order stays visible until resolved or cancelled (BR-011).</li>
 *   <li>Otherwise one work order is created for the latest occurrence on or before today, so
 *       several missed periods never produce a backlog of duplicates.</li>
 *   <li>The next due date moves to the following occurrence.</li>
 * </ol>
 * The unique (schedule_id, scheduled_occurrence_date) constraint is the final guard against
 * duplicates (BR-010). Each schedule is processed in its own transaction, so one failure never
 * blocks the others and a retry is always safe (SRS 6.3).
 */
@Service
public class WorkOrderGenerationService {

    private static final Logger log = LoggerFactory.getLogger(WorkOrderGenerationService.class);

    private final MaintenanceScheduleRepository schedules;
    private final AssetRepository assets;
    private final WorkOrderRepository workOrders;
    private final ChecklistItemRepository checklistItems;
    private final UserRepository users;
    private final UserLocationRepository userLocations;
    private final AuditService audit;
    private final TransactionTemplate tx;
    private final Clock clock = Clock.systemUTC();

    public WorkOrderGenerationService(MaintenanceScheduleRepository schedules, AssetRepository assets,
                                      WorkOrderRepository workOrders, ChecklistItemRepository checklistItems,
                                      UserRepository users, UserLocationRepository userLocations, AuditService audit,
                                      PlatformTransactionManager transactionManager) {
        this.schedules = schedules;
        this.assets = assets;
        this.workOrders = workOrders;
        this.checklistItems = checklistItems;
        this.users = users;
        this.userLocations = userLocations;
        this.audit = audit;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public record RunResult(int schedulesChecked, int workOrdersCreated, int skippedOutstanding, int skippedOther,
                            int failures) {
    }

    private enum Outcome { CREATED, OUTSTANDING_WORK, NOT_DUE, ASSET_INACTIVE, LOCKED_OR_GONE, ADVANCED_ONLY }

    public RunResult generateDueWork() {
        return generateDueWork(null);
    }

    /** Runs generation for every organisation, or only for {@code organisationId} when given. */
    public RunResult generateDueWork(UUID organisationId) {
        LocalDate latest = LocalDate.now(clock).plusDays(1);
        List<UUID> candidates = schedules.findDueCandidateIds(MaintenanceSchedule.Status.ACTIVE, latest);
        int created = 0, outstanding = 0, other = 0, failures = 0, checked = 0;
        for (UUID id : candidates) {
            try {
                Outcome outcome = tx.execute(status -> processSchedule(id, organisationId));
                if (outcome == null) continue;
                checked++;
                switch (outcome) {
                    case CREATED -> created++;
                    case OUTSTANDING_WORK -> outstanding++;
                    default -> other++;
                }
            } catch (DataIntegrityViolationException e) {
                // Another run created this occurrence first; the constraint did its job.
                log.info("Duplicate occurrence prevented for schedule {}", id);
                other++;
            } catch (RuntimeException e) {
                failures++;
                log.error("Work generation failed for schedule {}", id, e);
            }
        }
        if (created > 0 || failures > 0) {
            log.info("Scheduler run: {} schedules checked, {} work orders created, {} skipped (outstanding work), "
                    + "{} failures", checked, created, outstanding, failures);
        }
        return new RunResult(checked, created, outstanding, other, failures);
    }

    private Outcome processSchedule(UUID scheduleId, UUID onlyOrganisation) {
        Optional<MaintenanceSchedule> locked = schedules.lockForGeneration(scheduleId);
        if (locked.isEmpty()) {
            return Outcome.LOCKED_OR_GONE;
        }
        MaintenanceSchedule s = locked.get();
        if (onlyOrganisation != null && !onlyOrganisation.equals(s.getOrganisationId())) {
            return null;
        }
        if (s.getStatus() != MaintenanceSchedule.Status.ACTIVE) {
            return Outcome.NOT_DUE;
        }
        LocalDate today = LocalDate.now(clock.withZone(OrganisationClock.parseZone(s.getTimezone())));
        if (s.getNextDueDate().isAfter(today)) {
            return Outcome.NOT_DUE;
        }
        Asset asset = assets.findById(s.getAssetId()).orElse(null);
        if (asset == null || asset.getStatus() != Asset.Status.ACTIVE) {
            return Outcome.ASSET_INACTIVE; // retired or deactivated assets never generate new work (BR-012)
        }
        if (workOrders.existsByScheduleIdAndStatusIn(s.getId(), WorkOrderStatus.NON_FINAL)) {
            return Outcome.OUTSTANDING_WORK;
        }

        LocalDate occurrence = RecurrenceCalculator.latestOnOrBefore(s.getStartDate(), s.getFrequencyType(),
                s.getIntervalValue(), today);
        if (occurrence == null) {
            return Outcome.NOT_DUE;
        }
        LocalDate nextDue = RecurrenceCalculator.firstAfter(s.getStartDate(), s.getFrequencyType(),
                s.getIntervalValue(), occurrence);

        if (workOrders.existsByScheduleIdAndScheduledOccurrenceDate(s.getId(), occurrence)) {
            s.setNextDueDate(nextDue);
            schedules.save(s);
            return Outcome.ADVANCED_ONLY;
        }

        WorkOrder wo = new WorkOrder();
        wo.setOrganisationId(s.getOrganisationId());
        wo.setWorkOrderNumber(workOrders.nextWorkOrderNumber());
        wo.setLocationId(asset.getLocationId());
        wo.setAssetId(asset.getId());
        wo.setScheduleId(s.getId());
        wo.setScheduledOccurrenceDate(occurrence);
        wo.setSource(WorkOrder.Source.SCHEDULED);
        wo.setWorkType(s.getWorkType());
        wo.setTitle(s.getName());
        wo.setDescription(s.getDescription());
        wo.setPriority(s.getPriority());
        wo.setDueDate(occurrence);
        UUID assignee = eligibleDefaultAssignee(s, asset);
        wo.setAssignedTo(assignee);
        wo.setStatus(assignee == null ? WorkOrderStatus.OPEN : WorkOrderStatus.ASSIGNED);
        wo = workOrders.saveAndFlush(wo);

        int order = 0;
        if (s.getChecklistTemplate() != null) {
            for (MaintenanceSchedule.ChecklistTemplateItem t : s.getChecklistTemplate()) {
                ChecklistItem item = new ChecklistItem();
                item.setId(UUID.randomUUID());
                item.setOrganisationId(s.getOrganisationId());
                item.setWorkOrderId(wo.getId());
                item.setDescription(t.description());
                item.setRequired(t.required());
                item.setSortOrder(order++);
                checklistItems.save(item);
            }
        }

        s.setNextDueDate(nextDue);
        schedules.save(s);

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("workOrderNumber", wo.getWorkOrderNumber());
        summary.put("scheduleId", s.getId().toString());
        summary.put("occurrenceDate", occurrence.toString());
        summary.put("workType", wo.getWorkType().name());
        summary.put("status", wo.getStatus().name());
        if (assignee != null) summary.put("assignedTo", assignee.toString());
        summary.put("nextDueDate", nextDue.toString());
        audit.recordSystem(s.getOrganisationId(), "WORK_ORDER_GENERATED", "WORK_ORDER", wo.getId(), asset.getId(),
                summary);
        return Outcome.CREATED;
    }

    private UUID eligibleDefaultAssignee(MaintenanceSchedule s, Asset asset) {
        if (s.getDefaultAssignee() == null) return null;
        Optional<User> user = users.findById(s.getDefaultAssignee());
        if (user.isEmpty()) return null;
        User u = user.get();
        boolean eligible = u.isActive() && u.getRole() == Role.TECHNICIAN
                && u.getOrganisationId().equals(s.getOrganisationId())
                && userLocations.existsByUserIdAndLocationId(u.getId(), asset.getLocationId());
        return eligible ? u.getId() : null;
    }
}

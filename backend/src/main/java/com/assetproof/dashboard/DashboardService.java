package com.assetproof.dashboard;

import com.assetproof.common.PageResponse;
import com.assetproof.organisation.OrganisationClock;
import com.assetproof.security.AccessPolicy;
import com.assetproof.security.AuthenticatedUser;
import com.assetproof.user.Role;
import com.assetproof.workorder.WorkOrderDtos;
import com.assetproof.workorder.WorkOrderService;
import com.assetproof.workorder.WorkOrderStatus;
import com.assetproof.workorder.WorkType;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Operational dashboard (FR-016). Every figure is scoped to the caller's organisation and
 * permitted locations; Technicians see only work assigned to them. Overdue is derived from
 * due date and status at query time (BR-022).
 */
@Service
public class DashboardService {

    public static final int UPCOMING_DAYS = 14;

    private final NamedParameterJdbcTemplate jdbc;
    private final AccessPolicy access;
    private final OrganisationClock clock;
    private final WorkOrderService workOrders;

    public DashboardService(NamedParameterJdbcTemplate jdbc, AccessPolicy access, OrganisationClock clock,
                            WorkOrderService workOrders) {
        this.jdbc = jdbc;
        this.access = access;
        this.clock = clock;
        this.workOrders = workOrders;
    }

    public record Summary(LocalDate today, int upcomingWindowDays, long totalActiveAssets,
                          long assetsRequiringAttention, long openWorkOrders, long assignedWorkOrders,
                          long inProgressWorkOrders, long onHoldWorkOrders, long submittedAwaitingReview,
                          long overdueWorkOrders, long dueToday, long upcomingMaintenance, long upcomingInspections,
                          long completedLast30Days, long failedInspectionsLast30Days) {
    }

    public record UpcomingOccurrence(UUID scheduleId, String scheduleName, WorkType workType, LocalDate nextDueDate,
                                     UUID assetId, String assetCode, String assetName, UUID locationId,
                                     String locationName) {
    }

    public record Upcoming(LocalDate from, LocalDate to, List<WorkOrderDtos.WorkOrderResponse> workOrders,
                           List<UpcomingOccurrence> scheduledOccurrences) {
    }

    private record Scope(String assetClause, String workOrderClause, MapSqlParameterSource params, boolean empty) {
    }

    private Scope scope(AuthenticatedUser me, UUID locationId, LocalDate today) {
        AccessPolicy.LocationScope ls = access.scopeOf(me);
        Collection<UUID> locations = ls.effectiveFilter(locationId);
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("org", me.organisationId())
                .addValue("today", today)
                .addValue("upcomingEnd", today.plusDays(UPCOMING_DAYS))
                .addValue("since", today.minusDays(30))
                .addValue("activeStatuses", WorkOrderStatus.ACTIVE.stream().map(Enum::name).toList());
        if (locations != null && locations.isEmpty()) {
            return new Scope("", "", params, true);
        }
        StringBuilder assetClause = new StringBuilder(" a.organisation_id = :org ");
        StringBuilder woClause = new StringBuilder(" w.organisation_id = :org ");
        if (locations != null) {
            params.addValue("locations", locations);
            assetClause.append(" and a.location_id in (:locations) ");
            woClause.append(" and w.location_id in (:locations) ");
        }
        if (me.role() == Role.TECHNICIAN) {
            params.addValue("me", me.userId());
            woClause.append(" and w.assigned_to = :me ");
        }
        return new Scope(assetClause.toString(), woClause.toString(), params, false);
    }

    @Transactional(readOnly = true)
    public Summary summary(AuthenticatedUser me, UUID locationId) {
        LocalDate today = clock.today(me.organisationId());
        Scope s = scope(me, locationId, today);
        if (s.empty()) {
            return new Summary(today, UPCOMING_DAYS, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
        }
        long activeAssets = count("select count(*) from assets a where" + s.assetClause() + " and a.status = 'ACTIVE'", s);
        long attention = count("""
                select count(*) from assets a where %s and a.status = 'ACTIVE' and (
                  exists (select 1 from work_orders w where w.asset_id = a.id
                          and w.status in (:activeStatuses) and w.due_date < :today)
                  or exists (select 1 from work_orders w where w.asset_id = a.id
                          and w.work_type in ('REPAIR', 'CORRECTIVE_MAINTENANCE')
                          and w.status not in ('COMPLETED', 'CANCELLED'))
                  or exists (select 1 from work_orders w where w.asset_id = a.id
                          and w.work_type = 'INSPECTION' and w.inspection_outcome = 'FAILED'
                          and w.status <> 'CANCELLED'
                          and not exists (select 1 from work_orders r where r.origin_work_order_id = w.id
                                          and r.status <> 'CANCELLED'))
                )""".formatted(s.assetClause()), s);
        String wo = "select count(*) from work_orders w where" + s.workOrderClause();
        long open = count(wo + " and w.status = 'OPEN'", s);
        long assigned = count(wo + " and w.status = 'ASSIGNED'", s);
        long inProgress = count(wo + " and w.status = 'IN_PROGRESS'", s);
        long onHold = count(wo + " and w.status = 'ON_HOLD'", s);
        long submitted = count(wo + " and w.status = 'SUBMITTED'", s);
        long overdue = count(wo + " and w.status in (:activeStatuses) and w.due_date < :today", s);
        long dueToday = count(wo + " and w.status in (:activeStatuses) and w.due_date = :today", s);
        long upcomingMaintenance = upcomingCount(me, s, WorkType.PREVENTIVE_MAINTENANCE);
        long upcomingInspections = upcomingCount(me, s, WorkType.INSPECTION);
        long completed30 = count(wo + " and w.status = 'COMPLETED' and w.completed_at >= cast(:since as date)", s);
        long failed30 = count(wo + " and w.work_type = 'INSPECTION' and w.inspection_outcome = 'FAILED'"
                + " and w.submitted_at >= cast(:since as date)", s);
        return new Summary(today, UPCOMING_DAYS, activeAssets, attention, open, assigned, inProgress, onHold,
                submitted, overdue, dueToday, upcomingMaintenance, upcomingInspections, completed30, failed30);
    }

    /** Outstanding work due in the window plus schedule occurrences that will generate work in it. */
    private long upcomingCount(AuthenticatedUser me, Scope s, WorkType type) {
        MapSqlParameterSource params = s.params().addValue("type", type.name());
        long work = count("select count(*) from work_orders w where" + s.workOrderClause()
                + " and w.work_type = :type and w.status in (:activeStatuses)"
                + " and w.due_date between :today and :upcomingEnd", s);
        if (me.role() == Role.TECHNICIAN) {
            return work; // technicians see only work already assigned to them
        }
        Long scheduled = jdbc.queryForObject("""
                select count(*) from maintenance_schedules ms join assets a on a.id = ms.asset_id
                where %s and ms.status = 'ACTIVE' and a.status = 'ACTIVE' and ms.work_type = :type
                  and ms.next_due_date between :today and :upcomingEnd
                  and not exists (select 1 from work_orders w where w.schedule_id = ms.id
                                  and w.scheduled_occurrence_date = ms.next_due_date)
                """.formatted(s.assetClause()), params, Long.class);
        return work + (scheduled == null ? 0 : scheduled);
    }

    @Transactional(readOnly = true)
    public PageResponse<WorkOrderDtos.WorkOrderResponse> overdue(AuthenticatedUser me, UUID locationId, Integer page,
                                                                 Integer size) {
        WorkOrderService.ListFilter f = new WorkOrderService.ListFilter(null, locationId, null, null, null, null, null,
                true, null, null, null);
        return workOrders.list(me, f, page, size, null);
    }

    @Transactional(readOnly = true)
    public PageResponse<WorkOrderDtos.WorkOrderResponse> pendingReview(AuthenticatedUser me, UUID locationId,
                                                                       Integer page, Integer size) {
        WorkOrderService.ListFilter f = new WorkOrderService.ListFilter(List.of(WorkOrderStatus.SUBMITTED), locationId,
                null, null, null, null, null, null, null, null, null);
        return workOrders.list(me, f, page, size, "updated");
    }

    @Transactional(readOnly = true)
    public Upcoming upcoming(AuthenticatedUser me, UUID locationId, Integer days) {
        int window = days == null || days < 1 ? UPCOMING_DAYS : Math.min(days, 90);
        LocalDate today = clock.today(me.organisationId());
        LocalDate end = today.plusDays(window);
        WorkOrderService.ListFilter f = new WorkOrderService.ListFilter(WorkOrderStatus.ACTIVE, locationId, null, null,
                null, null, null, null, today, end, null);
        List<WorkOrderDtos.WorkOrderResponse> work = workOrders.list(me, f, 0, 50, null).items();
        Scope s = scope(me, locationId, today);
        List<UpcomingOccurrence> occurrences = List.of();
        if (!s.empty() && me.role() != Role.TECHNICIAN) {
            MapSqlParameterSource params = s.params().addValue("upcomingEnd", end);
            occurrences = jdbc.query("""
                    select ms.id, ms.name, ms.work_type, ms.next_due_date, a.id as asset_id, a.asset_code,
                           a.name as asset_name, l.id as location_id, l.name as location_name
                    from maintenance_schedules ms
                    join assets a on a.id = ms.asset_id
                    join locations l on l.id = a.location_id
                    where %s and ms.status = 'ACTIVE' and a.status = 'ACTIVE'
                      and ms.next_due_date between :today and :upcomingEnd
                      and not exists (select 1 from work_orders w where w.schedule_id = ms.id
                                      and w.scheduled_occurrence_date = ms.next_due_date)
                    order by ms.next_due_date, a.asset_code
                    limit 100
                    """.formatted(s.assetClause()), params, (rs, i) -> new UpcomingOccurrence(
                    rs.getObject("id", UUID.class), rs.getString("name"), WorkType.valueOf(rs.getString("work_type")),
                    rs.getObject("next_due_date", LocalDate.class), rs.getObject("asset_id", UUID.class),
                    rs.getString("asset_code"), rs.getString("asset_name"), rs.getObject("location_id", UUID.class),
                    rs.getString("location_name")));
        }
        return new Upcoming(today, end, work, occurrences);
    }

    private long count(String sql, Scope s) {
        Long value = jdbc.queryForObject(sql, s.params(), Long.class);
        return value == null ? 0 : value;
    }
}

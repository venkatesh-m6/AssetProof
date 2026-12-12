package com.assetproof.workorder;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Work-order lifecycle (FR-015). The backend validates every transition against this table.
 *
 * <pre>
 * OPEN -> ASSIGNED -> IN_PROGRESS -> SUBMITTED -> COMPLETED
 * IN_PROGRESS <-> ON_HOLD
 * SUBMITTED -> IN_PROGRESS   (returned for correction)
 * COMPLETED -> IN_PROGRESS   (reopened by Admin/Manager)
 * OPEN | ASSIGNED | IN_PROGRESS | ON_HOLD -> CANCELLED
 * </pre>
 */
public enum WorkOrderStatus {
    OPEN,
    ASSIGNED,
    IN_PROGRESS,
    ON_HOLD,
    SUBMITTED,
    COMPLETED,
    CANCELLED;

    private static final Map<WorkOrderStatus, Set<WorkOrderStatus>> TRANSITIONS = Map.of(
            OPEN, EnumSet.of(ASSIGNED, CANCELLED),
            ASSIGNED, EnumSet.of(ASSIGNED, IN_PROGRESS, CANCELLED),
            IN_PROGRESS, EnumSet.of(ON_HOLD, SUBMITTED, CANCELLED),
            ON_HOLD, EnumSet.of(IN_PROGRESS, CANCELLED),
            SUBMITTED, EnumSet.of(IN_PROGRESS, COMPLETED),
            COMPLETED, EnumSet.of(IN_PROGRESS),
            CANCELLED, EnumSet.noneOf(WorkOrderStatus.class));

    /** Statuses whose work is still outstanding; used for overdue and duplicate-generation checks. */
    public static final Set<WorkOrderStatus> ACTIVE = EnumSet.of(OPEN, ASSIGNED, IN_PROGRESS, ON_HOLD);

    /** Statuses that are not final (still need someone to act). */
    public static final Set<WorkOrderStatus> NON_FINAL = EnumSet.of(OPEN, ASSIGNED, IN_PROGRESS, ON_HOLD, SUBMITTED);

    public boolean canTransitionTo(WorkOrderStatus target) {
        return TRANSITIONS.get(this).contains(target);
    }

    public boolean isFinal() {
        return this == COMPLETED || this == CANCELLED;
    }
}

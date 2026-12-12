package com.assetproof.workorder;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkOrderStatusTest {

    @ParameterizedTest
    @CsvSource({"OPEN,ASSIGNED", "ASSIGNED,IN_PROGRESS", "IN_PROGRESS,SUBMITTED", "SUBMITTED,COMPLETED",
            "IN_PROGRESS,ON_HOLD", "ON_HOLD,IN_PROGRESS", "SUBMITTED,IN_PROGRESS", "COMPLETED,IN_PROGRESS",
            "OPEN,CANCELLED", "ASSIGNED,CANCELLED", "IN_PROGRESS,CANCELLED", "ON_HOLD,CANCELLED"})
    void allowsSpecifiedTransitions(WorkOrderStatus from, WorkOrderStatus to) {
        assertTrue(from.canTransitionTo(to));
    }

    @ParameterizedTest
    @CsvSource({"OPEN,IN_PROGRESS", "OPEN,COMPLETED", "ASSIGNED,SUBMITTED", "IN_PROGRESS,COMPLETED",
            "SUBMITTED,CANCELLED", "COMPLETED,CANCELLED", "CANCELLED,OPEN", "CANCELLED,IN_PROGRESS",
            "ON_HOLD,SUBMITTED"})
    void rejectsOtherTransitions(WorkOrderStatus from, WorkOrderStatus to) {
        assertFalse(from.canTransitionTo(to));
    }

    @Test
    void overdueIsDerivedFromDueDateAndStatus() {
        LocalDate today = LocalDate.of(2026, 6, 10);
        WorkOrder wo = new WorkOrder();
        wo.setDueDate(today.minusDays(1));
        wo.setStatus(WorkOrderStatus.IN_PROGRESS);
        assertTrue(wo.isOverdue(today));
        wo.setStatus(WorkOrderStatus.SUBMITTED);
        assertFalse(wo.isOverdue(today), "submitted work waits for review and is not overdue");
        wo.setStatus(WorkOrderStatus.OPEN);
        wo.setDueDate(today);
        assertFalse(wo.isOverdue(today), "work due today is not yet overdue");
        assertEquals(4, WorkOrderStatus.ACTIVE.size());
    }
}

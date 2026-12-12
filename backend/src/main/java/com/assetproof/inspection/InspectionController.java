package com.assetproof.inspection;

import com.assetproof.common.ApiResponse;
import com.assetproof.security.CurrentUser;
import com.assetproof.workorder.WorkOrderDtos;
import com.assetproof.workorder.WorkOrderService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Inspection endpoints (SRS 10.6): checklist retrieval, result recording and repair creation.
 */
@RestController
@RequestMapping("/api/v1/work-orders/{id}")
public class InspectionController {

    private final WorkOrderService workOrders;

    public InspectionController(WorkOrderService workOrders) {
        this.workOrders = workOrders;
    }

    public record ResultsRequest(@NotEmpty @Size(max = 200) @Valid List<WorkOrderDtos.ResultInput> results) {
    }

    @GetMapping("/checklist")
    public ApiResponse<List<WorkOrderDtos.ChecklistItemView>> checklist(@PathVariable UUID id) {
        return ApiResponse.ok(workOrders.detail(CurrentUser.get(), id).checklist());
    }

    @PutMapping("/inspection-results")
    public ApiResponse<List<WorkOrderDtos.ChecklistItemView>> saveResults(@PathVariable UUID id,
                                                                          @Valid @RequestBody ResultsRequest req) {
        return ApiResponse.ok("Inspection results saved",
                workOrders.recordResults(CurrentUser.get(), id, req.results()).checklist());
    }

    @PostMapping("/repair-work-order")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<WorkOrderDtos.WorkOrderResponse> createRepair(
            @PathVariable UUID id, @Valid @RequestBody(required = false) WorkOrderDtos.RepairRequest req) {
        return ApiResponse.ok("Repair work order created", workOrders.createRepair(CurrentUser.get(), id, req));
    }
}

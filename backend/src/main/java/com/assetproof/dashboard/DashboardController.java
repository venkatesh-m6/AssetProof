package com.assetproof.dashboard;

import com.assetproof.common.ApiResponse;
import com.assetproof.common.PageResponse;
import com.assetproof.security.CurrentUser;
import com.assetproof.workorder.WorkOrderDtos;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/dashboard")
public class DashboardController {

    private final DashboardService service;

    public DashboardController(DashboardService service) {
        this.service = service;
    }

    @GetMapping("/summary")
    public ApiResponse<DashboardService.Summary> summary(@RequestParam(required = false) UUID locationId) {
        return ApiResponse.ok(service.summary(CurrentUser.get(), locationId));
    }

    @GetMapping("/overdue")
    public ApiResponse<PageResponse<WorkOrderDtos.WorkOrderResponse>> overdue(
            @RequestParam(required = false) UUID locationId, @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return ApiResponse.ok(service.overdue(CurrentUser.get(), locationId, page, size));
    }

    @GetMapping("/upcoming")
    public ApiResponse<DashboardService.Upcoming> upcoming(@RequestParam(required = false) UUID locationId,
                                                           @RequestParam(required = false) Integer days) {
        return ApiResponse.ok(service.upcoming(CurrentUser.get(), locationId, days));
    }

    @GetMapping("/pending-review")
    public ApiResponse<PageResponse<WorkOrderDtos.WorkOrderResponse>> pendingReview(
            @RequestParam(required = false) UUID locationId, @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return ApiResponse.ok(service.pendingReview(CurrentUser.get(), locationId, page, size));
    }
}

package com.assetproof.maintenance;

import com.assetproof.common.ApiResponse;
import com.assetproof.common.PageResponse;
import com.assetproof.security.AccessPolicy;
import com.assetproof.security.AuthenticatedUser;
import com.assetproof.security.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/schedules")
public class ScheduleController {

    private final ScheduleService service;
    private final WorkOrderGenerationService generation;
    private final AccessPolicy access;

    public ScheduleController(ScheduleService service, WorkOrderGenerationService generation, AccessPolicy access) {
        this.service = service;
        this.generation = generation;
        this.access = access;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ScheduleService.ScheduleResponse> create(@Valid @RequestBody ScheduleService.ScheduleRequest req) {
        return ApiResponse.ok("Schedule created", service.create(CurrentUser.get(), req));
    }

    @GetMapping
    public ApiResponse<PageResponse<ScheduleService.ScheduleResponse>> list(
            @RequestParam(required = false) UUID assetId,
            @RequestParam(required = false) UUID locationId,
            @RequestParam(required = false) MaintenanceSchedule.Status status,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return ApiResponse.ok(service.list(CurrentUser.get(), assetId, locationId, status, page, size));
    }

    @GetMapping("/{id}")
    public ApiResponse<ScheduleService.ScheduleResponse> get(@PathVariable UUID id) {
        return ApiResponse.ok(service.get(CurrentUser.get(), id));
    }

    @PutMapping("/{id}")
    public ApiResponse<ScheduleService.ScheduleResponse> update(@PathVariable UUID id,
                                                                @Valid @RequestBody ScheduleService.ScheduleRequest req) {
        return ApiResponse.ok("Schedule updated", service.update(CurrentUser.get(), id, req));
    }

    @PostMapping("/{id}/pause")
    public ApiResponse<ScheduleService.ScheduleResponse> pause(@PathVariable UUID id) {
        return ApiResponse.ok("Schedule paused", service.pause(CurrentUser.get(), id));
    }

    @PostMapping("/{id}/resume")
    public ApiResponse<ScheduleService.ScheduleResponse> resume(@PathVariable UUID id) {
        return ApiResponse.ok("Schedule resumed", service.resume(CurrentUser.get(), id));
    }

    /**
     * Runs the generator now for the caller's organisation instead of waiting for the next
     * scheduled run. Admin only; safe to repeat (no duplicates are ever created).
     */
    @PostMapping("/run-generation")
    public ApiResponse<WorkOrderGenerationService.RunResult> runGeneration() {
        AuthenticatedUser me = CurrentUser.get();
        access.requireAdmin(me);
        return ApiResponse.ok(generation.generateDueWork(me.organisationId()));
    }
}

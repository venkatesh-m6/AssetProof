package com.assetproof.asset;

import com.assetproof.audit.AuditController;
import com.assetproof.common.ApiResponse;
import com.assetproof.common.PageResponse;
import com.assetproof.security.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/assets")
public class AssetController {

    private final AssetService service;
    private final AssetHistoryService historyService;

    public AssetController(AssetService service, AssetHistoryService historyService) {
        this.service = service;
        this.historyService = historyService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<AssetService.AssetResponse> create(@Valid @RequestBody AssetService.AssetRequest req) {
        return ApiResponse.ok("Asset created successfully", service.create(CurrentUser.get(), req));
    }

    @GetMapping
    public ApiResponse<PageResponse<AssetService.AssetResponse>> list(@RequestParam(required = false) UUID locationId,
                                                                      @RequestParam(required = false) String category,
                                                                      @RequestParam(required = false) Asset.Status status,
                                                                      @RequestParam(required = false) String search,
                                                                      @RequestParam(required = false) Integer page,
                                                                      @RequestParam(required = false) Integer size) {
        return ApiResponse.ok(service.list(CurrentUser.get(), locationId, category, status, search, page, size));
    }

    @GetMapping("/categories")
    public ApiResponse<List<String>> categories() {
        return ApiResponse.ok(service.categories(CurrentUser.get()));
    }

    @GetMapping("/{id}")
    public ApiResponse<AssetService.AssetResponse> get(@PathVariable UUID id) {
        return ApiResponse.ok(service.get(CurrentUser.get(), id));
    }

    @PutMapping("/{id}")
    public ApiResponse<AssetService.AssetResponse> update(@PathVariable UUID id,
                                                          @Valid @RequestBody AssetService.AssetRequest req) {
        return ApiResponse.ok("Asset updated", service.update(CurrentUser.get(), id, req));
    }

    @PatchMapping("/{id}/status")
    public ApiResponse<AssetService.AssetResponse> status(@PathVariable UUID id,
                                                          @Valid @RequestBody AssetService.StatusRequest req) {
        return ApiResponse.ok("Asset status updated",
                service.changeStatus(CurrentUser.get(), id, req.status(), req.reason()));
    }

    @GetMapping("/{id}/history")
    public ApiResponse<PageResponse<AuditController.AuditViews.AuditEntry>> history(
            @PathVariable UUID id, @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return ApiResponse.ok(historyService.history(CurrentUser.get(), id, page, size));
    }
}

package com.assetproof.location;

import com.assetproof.common.ApiResponse;
import com.assetproof.security.CurrentUser;
import jakarta.validation.Valid;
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

@RestController
@RequestMapping("/api/v1/locations")
public class LocationController {

    private final LocationService service;

    public LocationController(LocationService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<LocationService.LocationResponse> create(@Valid @RequestBody LocationService.LocationRequest req) {
        return ApiResponse.ok("Location created", service.create(CurrentUser.get(), req));
    }

    @GetMapping
    public ApiResponse<List<LocationService.LocationResponse>> list() {
        return ApiResponse.ok(service.list(CurrentUser.get()));
    }

    @GetMapping("/{id}")
    public ApiResponse<LocationService.LocationResponse> get(@PathVariable UUID id) {
        return ApiResponse.ok(service.get(CurrentUser.get(), id));
    }

    @PutMapping("/{id}")
    public ApiResponse<LocationService.LocationResponse> update(@PathVariable UUID id,
                                                                @Valid @RequestBody LocationService.LocationRequest req) {
        return ApiResponse.ok("Location updated", service.update(CurrentUser.get(), id, req));
    }
}

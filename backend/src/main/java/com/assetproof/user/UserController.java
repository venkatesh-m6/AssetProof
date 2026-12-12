package com.assetproof.user;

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
@RequestMapping("/api/v1/users")
public class UserController {

    private final UserService service;

    public UserController(UserService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<UserService.UserWithTemporaryPassword> create(@Valid @RequestBody UserService.CreateUserRequest req) {
        return ApiResponse.ok("User created. Share the temporary password securely; it is shown only once.",
                service.create(CurrentUser.get(), req));
    }

    @GetMapping
    public ApiResponse<PageResponse<UserService.UserResponse>> list(@RequestParam(required = false) Role role,
                                                                    @RequestParam(required = false) User.Status status,
                                                                    @RequestParam(required = false) String search,
                                                                    @RequestParam(required = false) Integer page,
                                                                    @RequestParam(required = false) Integer size) {
        return ApiResponse.ok(service.list(CurrentUser.get(), role, status, search, page, size));
    }

    @GetMapping("/technicians")
    public ApiResponse<List<UserService.TechnicianOption>> technicians(@RequestParam UUID locationId) {
        return ApiResponse.ok(service.techniciansForLocation(CurrentUser.get(), locationId));
    }

    @GetMapping("/{id}")
    public ApiResponse<UserService.UserResponse> get(@PathVariable UUID id) {
        return ApiResponse.ok(service.get(CurrentUser.get(), id));
    }

    @PutMapping("/{id}")
    public ApiResponse<UserService.UserResponse> update(@PathVariable UUID id,
                                                        @Valid @RequestBody UserService.UpdateUserRequest req) {
        return ApiResponse.ok("User updated", service.update(CurrentUser.get(), id, req));
    }

    @PatchMapping("/{id}/status")
    public ApiResponse<UserService.UserResponse> status(@PathVariable UUID id,
                                                        @Valid @RequestBody UserService.StatusRequest req) {
        return ApiResponse.ok("User status updated", service.changeStatus(CurrentUser.get(), id, req.status()));
    }

    @PutMapping("/{id}/locations")
    public ApiResponse<UserService.UserResponse> locations(@PathVariable UUID id,
                                                           @Valid @RequestBody UserService.LocationsRequest req) {
        return ApiResponse.ok("Location assignments updated",
                service.updateLocations(CurrentUser.get(), id, req.locationIds()));
    }

    @PostMapping("/{id}/reset-password")
    public ApiResponse<UserService.UserWithTemporaryPassword> resetPassword(
            @PathVariable UUID id, @Valid @RequestBody(required = false) UserService.ResetPasswordRequest req) {
        return ApiResponse.ok("Temporary password set. It is shown only once.",
                service.resetPassword(CurrentUser.get(), id, req == null ? null : req.temporaryPassword()));
    }
}

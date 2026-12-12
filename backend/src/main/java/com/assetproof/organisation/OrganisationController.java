package com.assetproof.organisation;

import com.assetproof.audit.AuditService;
import com.assetproof.common.ApiException;
import com.assetproof.common.ApiResponse;
import com.assetproof.security.AuthenticatedUser;
import com.assetproof.security.CurrentUser;
import com.assetproof.user.Role;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Organisation details. Any member can read; only Admin can manage (SRS 3.1, 3.5).
 */
@RestController
@RequestMapping("/api/v1/organisation")
public class OrganisationController {

    private final OrganisationRepository organisations;
    private final AuditService audit;

    public OrganisationController(OrganisationRepository organisations, AuditService audit) {
        this.organisations = organisations;
        this.audit = audit;
    }

    public record OrganisationResponse(UUID id, String name, String country, String timezone, String status,
                                       Instant createdAt) {
        static OrganisationResponse from(Organisation o) {
            return new OrganisationResponse(o.getId(), o.getName(), o.getCountry(), o.getTimezone(), o.getStatus(),
                    o.getCreatedAt());
        }
    }

    public record UpdateOrganisationRequest(@NotBlank @Size(max = 150) String name,
                                            @NotBlank @Size(max = 100) String country,
                                            @NotBlank @Size(max = 80) String timezone) {
    }

    @GetMapping
    public ApiResponse<OrganisationResponse> get() {
        AuthenticatedUser me = CurrentUser.get();
        return ApiResponse.ok(OrganisationResponse.from(load(me.organisationId())));
    }

    @PutMapping
    @Transactional
    public ApiResponse<OrganisationResponse> update(@Valid @RequestBody UpdateOrganisationRequest req) {
        AuthenticatedUser me = CurrentUser.get();
        if (me.role() != Role.ADMIN) {
            throw ApiException.forbidden("Only an Admin can manage organisation details");
        }
        OrganisationClock.validateZone(req.timezone());
        Organisation org = load(me.organisationId());
        Map<String, Object> changes = new LinkedHashMap<>();
        if (!req.name().equals(org.getName())) changes.put("name", Map.of("from", org.getName(), "to", req.name()));
        if (!req.country().equals(org.getCountry())) changes.put("country", Map.of("from", org.getCountry(), "to", req.country()));
        if (!req.timezone().equals(org.getTimezone())) changes.put("timezone", Map.of("from", org.getTimezone(), "to", req.timezone()));
        org.setName(req.name().trim());
        org.setCountry(req.country().trim());
        org.setTimezone(req.timezone());
        organisations.save(org);
        audit.record("ORGANISATION_UPDATED", "ORGANISATION", org.getId(), null, changes);
        return ApiResponse.ok("Organisation updated", OrganisationResponse.from(org));
    }

    private Organisation load(UUID id) {
        return organisations.findById(id).orElseThrow(() -> ApiException.notFound("Organisation"));
    }
}

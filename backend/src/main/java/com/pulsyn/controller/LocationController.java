package com.pulsyn.controller;

import com.pulsyn.dto.ResourceDtos;
import com.pulsyn.exception.ApiException;
import com.pulsyn.model.Location;
import com.pulsyn.repository.AuditLogRepository;
import com.pulsyn.repository.LocationRepository;
import com.pulsyn.security.SecurityUtils;
import com.pulsyn.security.UserPrincipal;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/locations")
@Tag(name = "Locations")
public class LocationController {

    private final LocationRepository locationRepo;
    private final AuditLogRepository auditRepo;

    public LocationController(LocationRepository locationRepo, AuditLogRepository auditRepo) {
        this.locationRepo = locationRepo;
        this.auditRepo = auditRepo;
    }

    @GetMapping
    public List<Location> list() {
        return locationRepo.findAllByOrg(SecurityUtils.currentUser().organisationId());
    }

    @PostMapping
    public ResponseEntity<Location> create(@Valid @RequestBody ResourceDtos.LocationRequest req, HttpServletRequest httpReq) {
        UserPrincipal user = SecurityUtils.currentUser();
        Long id = locationRepo.create(
                user.organisationId(),
                req.name().trim(),
                req.code().trim().toUpperCase(),
                trimOrNull(req.city()),
                trimOrNull(req.country()),
                trimOrNull(req.address()),
                trimOrNull(req.ispName()),
                trimOrNull(req.gatewayIp()),
                req.expectedBandwidthMbps()
        );
        auditRepo.record(user.organisationId(), user.userId(), "USER", user.email(),
                "LOCATION_CREATED", "LOCATION", String.valueOf(id), httpReq.getRemoteAddr(), null);
        Location created = locationRepo.findByIdAndOrg(id, user.organisationId())
                .orElseThrow(() -> ApiException.notFound("Location not found after creation."));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id, HttpServletRequest httpReq) {
        UserPrincipal user = SecurityUtils.currentUser();
        int deleted = locationRepo.deleteByIdAndOrg(id, user.organisationId());
        if (deleted == 0) throw ApiException.notFound("Location not found.");
        auditRepo.record(user.organisationId(), user.userId(), "USER", user.email(),
                "LOCATION_DELETED", "LOCATION", String.valueOf(id), httpReq.getRemoteAddr(), null);
        return ResponseEntity.noContent().build();
    }

    private String trimOrNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }
}

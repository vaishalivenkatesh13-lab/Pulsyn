package com.pulsyn.controller;

import com.pulsyn.dto.ProbeDtos;
import com.pulsyn.dto.ResourceDtos;
import com.pulsyn.exception.ApiException;
import com.pulsyn.model.NetworkTarget;
import com.pulsyn.monitoring.MonitoringCoordinator;
import com.pulsyn.networking.ProbeMeasurement;
import com.pulsyn.networking.TracerouteService;
import com.pulsyn.repository.AuditLogRepository;
import com.pulsyn.repository.LocationRepository;
import com.pulsyn.repository.TargetRepository;
import com.pulsyn.security.SecurityUtils;
import com.pulsyn.security.TargetSafetyValidator;
import com.pulsyn.security.UserPrincipal;
import com.pulsyn.service.ProbeIngestionService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/targets")
@Tag(name = "Network Targets")
public class TargetController {

    private final TargetRepository targetRepo;
    private final LocationRepository locationRepo;
    private final TargetSafetyValidator safetyValidator;
    private final MonitoringCoordinator monitoringCoordinator;
    private final ProbeIngestionService ingestionService;
    private final TracerouteService tracerouteService;
    private final AuditLogRepository auditRepo;

    public TargetController(TargetRepository targetRepo,
                            LocationRepository locationRepo,
                            TargetSafetyValidator safetyValidator,
                            MonitoringCoordinator monitoringCoordinator,
                            ProbeIngestionService ingestionService,
                            TracerouteService tracerouteService,
                            AuditLogRepository auditRepo) {
        this.targetRepo = targetRepo;
        this.locationRepo = locationRepo;
        this.safetyValidator = safetyValidator;
        this.monitoringCoordinator = monitoringCoordinator;
        this.ingestionService = ingestionService;
        this.tracerouteService = tracerouteService;
        this.auditRepo = auditRepo;
    }

    @GetMapping
    public List<NetworkTarget> list() {
        return targetRepo.findAllByOrg(SecurityUtils.currentUser().organisationId());
    }

    @PostMapping
    public ResponseEntity<NetworkTarget> create(@Valid @RequestBody ResourceDtos.TargetRequest req, HttpServletRequest httpReq) {
        UserPrincipal user = SecurityUtils.currentUser();
        locationRepo.findByIdAndOrg(req.locationId(), user.organisationId())
                .orElseThrow(() -> ApiException.notFound("Location not found for your organisation."));

        String mode = req.executionMode() == null ? "CLOUD" : req.executionMode().toUpperCase();
        String type = req.targetType().toUpperCase();
        safetyValidator.validateTarget(req.host(), req.port(), type, mode, req.urlPath());

        Long id = targetRepo.create(
                user.organisationId(),
                req.locationId(),
                req.name().trim(),
                type,
                req.host().trim(),
                req.port(),
                req.urlPath() == null || req.urlPath().isBlank() ? null : req.urlPath().trim(),
                req.expectedStatusCode() == null ? 200 : req.expectedStatusCode(),
                req.intervalSeconds() == null ? 30 : req.intervalSeconds(),
                req.timeoutMs() == null ? 5000 : req.timeoutMs(),
                req.latencyThresholdMs() == null ? 300 : req.latencyThresholdMs(),
                req.failureThreshold() == null ? 3 : req.failureThreshold(),
                req.recoveryThreshold() == null ? 2 : req.recoveryThreshold(),
                mode,
                req.enabled() == null || req.enabled(),
                Boolean.TRUE.equals(req.critical())
        );

        auditRepo.record(user.organisationId(), user.userId(), "USER", user.email(),
                "TARGET_CREATED", "TARGET", String.valueOf(id), httpReq.getRemoteAddr(), null);
        NetworkTarget created = targetRepo.findByIdAndOrg(id, user.organisationId())
                .orElseThrow(() -> ApiException.notFound("Target not found after creation."));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/{id}")
    public NetworkTarget update(@PathVariable Long id, @Valid @RequestBody ResourceDtos.TargetRequest req, HttpServletRequest httpReq) {
        UserPrincipal user = SecurityUtils.currentUser();
        targetRepo.findByIdAndOrg(id, user.organisationId())
                .orElseThrow(() -> ApiException.notFound("Target not found."));
        locationRepo.findByIdAndOrg(req.locationId(), user.organisationId())
                .orElseThrow(() -> ApiException.notFound("Location not found."));

        String mode = req.executionMode() == null ? "CLOUD" : req.executionMode().toUpperCase();
        String type = req.targetType().toUpperCase();
        safetyValidator.validateTarget(req.host(), req.port(), type, mode, req.urlPath());

        targetRepo.update(
                id, user.organisationId(), req.locationId(), req.name().trim(), type, req.host().trim(),
                req.port(), req.urlPath() == null || req.urlPath().isBlank() ? null : req.urlPath().trim(),
                req.expectedStatusCode() == null ? 200 : req.expectedStatusCode(),
                req.intervalSeconds() == null ? 30 : req.intervalSeconds(),
                req.timeoutMs() == null ? 5000 : req.timeoutMs(),
                req.latencyThresholdMs() == null ? 300 : req.latencyThresholdMs(),
                req.failureThreshold() == null ? 3 : req.failureThreshold(),
                req.recoveryThreshold() == null ? 2 : req.recoveryThreshold(),
                mode,
                req.enabled() == null || req.enabled(),
                Boolean.TRUE.equals(req.critical())
        );
        auditRepo.record(user.organisationId(), user.userId(), "USER", user.email(),
                "TARGET_UPDATED", "TARGET", String.valueOf(id), httpReq.getRemoteAddr(), null);
        return targetRepo.findByIdAndOrg(id, user.organisationId())
                .orElseThrow(() -> ApiException.notFound("Target not found."));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id, HttpServletRequest httpReq) {
        UserPrincipal user = SecurityUtils.currentUser();
        if (targetRepo.deleteByIdAndOrg(id, user.organisationId()) == 0) {
            throw ApiException.notFound("Target not found.");
        }
        auditRepo.record(user.organisationId(), user.userId(), "USER", user.email(),
                "TARGET_DELETED", "TARGET", String.valueOf(id), httpReq.getRemoteAddr(), null);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/run")
    public ProbeDtos.LiveProbeTriggerResponse runNow(@PathVariable Long id) throws Exception {
        UserPrincipal user = SecurityUtils.currentUser();
        NetworkTarget target = targetRepo.findByIdAndOrg(id, user.organisationId())
                .orElseThrow(() -> ApiException.notFound("Target not found."));
        if ("AGENT".equalsIgnoreCase(target.executionMode())) {
            throw ApiException.badRequest("AGENT_ONLY_TARGET", "This target is assigned to an on-premise Monitoring Agent and cannot be probed from the cloud backend.");
        }
        ProbeMeasurement m = monitoringCoordinator.executeSingleNow(target);
        return ingestionService.ingestCloudMeasurement(target, m, "CLOUD");
    }

    @GetMapping("/{id}/traceroute")
    public TracerouteService.TracerouteResult traceroute(@PathVariable Long id,
                                                         @RequestParam(defaultValue = "12") int maxHops) {
        UserPrincipal user = SecurityUtils.currentUser();
        NetworkTarget target = targetRepo.findByIdAndOrg(id, user.organisationId())
                .orElseThrow(() -> ApiException.notFound("Target not found."));
        if ("AGENT".equalsIgnoreCase(target.executionMode())) {
            throw ApiException.badRequest("AGENT_ONLY_TARGET", "Traceroute from cloud is restricted to public CLOUD targets.");
        }
        return tracerouteService.trace(target.host(), maxHops);
    }
}

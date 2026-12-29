package com.pulsyn.controller;

import com.pulsyn.dto.AuthDtos;
import com.pulsyn.exception.ApiException;
import com.pulsyn.model.AuditLog;
import com.pulsyn.model.Organisation;
import com.pulsyn.repository.AuditLogRepository;
import com.pulsyn.repository.OrganisationRepository;
import com.pulsyn.repository.UserRepository;
import com.pulsyn.security.SecurityUtils;
import com.pulsyn.security.UserPrincipal;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/settings")
@Tag(name = "Settings & Audit")
public class SettingsController {

    private final OrganisationRepository orgRepo;
    private final UserRepository userRepo;
    private final AuditLogRepository auditRepo;

    public SettingsController(OrganisationRepository orgRepo,
                              UserRepository userRepo,
                              AuditLogRepository auditRepo) {
        this.orgRepo = orgRepo;
        this.userRepo = userRepo;
        this.auditRepo = auditRepo;
    }

    @GetMapping
    public Organisation getSettings() {
        UserPrincipal user = SecurityUtils.currentUser();
        return orgRepo.findById(user.organisationId())
                .orElseThrow(() -> ApiException.notFound("Organisation not found."));
    }

    @PutMapping
    public Organisation updateSettings(@Valid @RequestBody AuthDtos.UpdateSettingsRequest req, HttpServletRequest httpReq) {
        UserPrincipal user = SecurityUtils.currentUser();
        Organisation current = orgRepo.findById(user.organisationId())
                .orElseThrow(() -> ApiException.notFound("Organisation not found."));

        String name = (req.organisationName() == null || req.organisationName().isBlank()) ? current.name() : req.organisationName().trim();
        String tz = (req.timezone() == null || req.timezone().isBlank()) ? current.timezone() : req.timezone().trim();
        int failTh = req.incidentFailureThreshold() == null ? current.incidentFailureThreshold() : Math.min(20, Math.max(1, req.incidentFailureThreshold()));
        int recTh = req.incidentRecoveryThreshold() == null ? current.incidentRecoveryThreshold() : Math.min(20, Math.max(1, req.incidentRecoveryThreshold()));
        int offlineSec = req.agentOfflineSeconds() == null ? current.agentOfflineSeconds() : Math.min(3600, Math.max(30, req.agentOfflineSeconds()));

        orgRepo.updateSettings(user.organisationId(), name, tz, failTh, recTh, offlineSec);
        auditRepo.record(user.organisationId(), user.userId(), "USER", user.email(),
                "SETTINGS_UPDATED", "ORGANISATION", String.valueOf(user.organisationId()), httpReq.getRemoteAddr(), null);
        return orgRepo.findById(user.organisationId()).orElseThrow();
    }

    @GetMapping("/users")
    public List<Map<String, Object>> listUsers() {
        UserPrincipal user = SecurityUtils.currentUser();
        return userRepo.findAllByOrg(user.organisationId()).stream()
                .map(u -> Map.<String, Object>of(
                        "id", u.id(),
                        "fullName", u.fullName(),
                        "email", u.email(),
                        "role", u.role(),
                        "active", u.active(),
                        "lastLoginAt", u.lastLoginAt() == null ? "" : u.lastLoginAt().toString()
                )).toList();
    }

    @GetMapping("/audit-logs")
    public List<AuditLog> auditLogs(@RequestParam(defaultValue = "50") int limit) {
        int safe = Math.min(200, Math.max(1, limit));
        return auditRepo.findRecentByOrg(SecurityUtils.currentUser().organisationId(), safe);
    }
}

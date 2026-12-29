package com.pulsyn.controller;

import com.pulsyn.dto.IncidentDtos;
import com.pulsyn.dto.ResourceDtos;
import com.pulsyn.exception.ApiException;
import com.pulsyn.model.Incident;
import com.pulsyn.model.IncidentEvidence;
import com.pulsyn.model.ProbeResult;
import com.pulsyn.repository.AuditLogRepository;
import com.pulsyn.repository.IncidentEvidenceRepository;
import com.pulsyn.repository.IncidentRepository;
import com.pulsyn.repository.ProbeResultRepository;
import com.pulsyn.security.SecurityUtils;
import com.pulsyn.security.UserPrincipal;
import com.pulsyn.service.LiveEventWebSocketHandler;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/incidents")
@Tag(name = "Incidents")
public class IncidentController {

    private final IncidentRepository incidentRepo;
    private final IncidentEvidenceRepository evidenceRepo;
    private final ProbeResultRepository probeRepo;
    private final AuditLogRepository auditRepo;
    private final LiveEventWebSocketHandler liveEvents;

    public IncidentController(IncidentRepository incidentRepo,
                              IncidentEvidenceRepository evidenceRepo,
                              ProbeResultRepository probeRepo,
                              AuditLogRepository auditRepo,
                              LiveEventWebSocketHandler liveEvents) {
        this.incidentRepo = incidentRepo;
        this.evidenceRepo = evidenceRepo;
        this.probeRepo = probeRepo;
        this.auditRepo = auditRepo;
        this.liveEvents = liveEvents;
    }

    @GetMapping
    public ResourceDtos.PageResponse<Incident> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String severity,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) Long locationId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "30") int size
    ) {
        UserPrincipal user = SecurityUtils.currentUser();
        int safeSize = Math.min(100, Math.max(1, size));
        int safePage = Math.max(0, page);
        List<Incident> items = incidentRepo.findFiltered(
                user.organisationId(), emptyToNull(status), emptyToNull(severity), emptyToNull(type),
                locationId, safeSize, safePage * safeSize
        );
        long total = incidentRepo.countFiltered(
                user.organisationId(), emptyToNull(status), emptyToNull(severity), emptyToNull(type), locationId
        );
        int totalPages = (int) Math.ceil((double) total / safeSize);
        return new ResourceDtos.PageResponse<>(items, safePage, safeSize, total, totalPages);
    }

    @GetMapping("/{id}")
    public IncidentDtos.IncidentDetailResponse detail(@PathVariable Long id) {
        UserPrincipal user = SecurityUtils.currentUser();
        Incident inc = incidentRepo.findByIdAndOrg(id, user.organisationId())
                .orElseThrow(() -> ApiException.notFound("Incident not found."));
        List<IncidentEvidence> evidence = evidenceRepo.findByIncidentAndOrg(id, user.organisationId());
        List<ProbeResult> probes = inc.targetId() == null ? List.of() :
                probeRepo.findByTargetWindow(
                        user.organisationId(), inc.targetId(),
                        inc.startedAt().minus(Duration.ofMinutes(15)),
                        (inc.resolvedAt() != null ? inc.resolvedAt() : Instant.now()).plus(Duration.ofMinutes(5)),
                        100
                );
        return new IncidentDtos.IncidentDetailResponse(inc, evidence, probes);
    }

    @PostMapping("/{id}/acknowledge")
    public Incident acknowledge(@PathVariable Long id,
                                @RequestBody(required = false) IncidentDtos.AcknowledgeRequest body,
                                HttpServletRequest httpReq) {
        UserPrincipal user = SecurityUtils.currentUser();
        Incident inc = incidentRepo.findByIdAndOrg(id, user.organisationId())
                .orElseThrow(() -> ApiException.notFound("Incident not found."));
        Instant now = Instant.now();
        int updated = incidentRepo.acknowledge(id, user.organisationId(), user.userId(), now);
        if (updated == 0 && "RESOLVED".equalsIgnoreCase(inc.status())) {
            throw ApiException.conflict("ALREADY_RESOLVED", "Cannot acknowledge a resolved incident.");
        }
        String note = (body != null && body.note() != null && !body.note().isBlank()) ? " — " + body.note().trim() : "";
        evidenceRepo.add(id, user.organisationId(), null, "ACKNOWLEDGEMENT",
                "Acknowledged by " + user.fullName() + note, null, now);
        auditRepo.record(user.organisationId(), user.userId(), "USER", user.email(),
                "INCIDENT_ACKNOWLEDGED", "INCIDENT", String.valueOf(id), httpReq.getRemoteAddr(), null);
        liveEvents.publish(user.organisationId(), "INCIDENT_ACKNOWLEDGED", Map.of(
                "incidentId", id,
                "incidentCode", inc.incidentCode(),
                "acknowledgedBy", user.fullName(),
                "status", "ACKNOWLEDGED"
        ));
        return incidentRepo.findByIdAndOrg(id, user.organisationId()).orElse(inc);
    }

    private String emptyToNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim().toUpperCase();
    }
}

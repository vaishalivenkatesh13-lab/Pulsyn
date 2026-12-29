package com.pulsyn.controller;

import com.pulsyn.dto.ProbeDtos;
import com.pulsyn.dto.ResourceDtos;
import com.pulsyn.model.ProbeResult;
import com.pulsyn.repository.ProbeResultRepository;
import com.pulsyn.security.AgentPrincipal;
import com.pulsyn.security.SecurityUtils;
import com.pulsyn.security.UserPrincipal;
import com.pulsyn.service.ProbeIngestionService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

@RestController
@Tag(name = "Probes & Telemetry")
public class ProbeController {

    private final ProbeIngestionService ingestionService;
    private final ProbeResultRepository probeRepo;

    public ProbeController(ProbeIngestionService ingestionService, ProbeResultRepository probeRepo) {
        this.ingestionService = ingestionService;
        this.probeRepo = probeRepo;
    }

    @PostMapping("/api/agent/probe-results")
    public ProbeDtos.ProbeBatchResponse ingestAgentProbes(@Valid @RequestBody ProbeDtos.ProbeBatchRequest request) {
        AgentPrincipal agent = SecurityUtils.currentAgent();
        return ingestionService.ingestAgentBatch(agent.organisationId(), agent.agentId(), agent.locationId(), request);
    }

    @GetMapping("/api/probes/results")
    public ResourceDtos.PageResponse<ProbeResult> queryResults(
            @RequestParam(required = false) Long targetId,
            @RequestParam(required = false) Long locationId,
            @RequestParam(required = false) String probeType,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "24") int hours,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size
    ) {
        UserPrincipal user = SecurityUtils.currentUser();
        int safeSize = Math.min(200, Math.max(1, size));
        int safePage = Math.max(0, page);
        Instant since = hours <= 0 ? null : Instant.now().minus(Duration.ofHours(Math.min(720, hours)));
        List<ProbeResult> items = probeRepo.findFiltered(
                user.organisationId(), targetId, locationId,
                emptyToNull(probeType), emptyToNull(status), since, safeSize, safePage * safeSize
        );
        long total = probeRepo.countFiltered(
                user.organisationId(), targetId, locationId,
                emptyToNull(probeType), emptyToNull(status), since
        );
        int totalPages = (int) Math.ceil((double) total / safeSize);
        return new ResourceDtos.PageResponse<>(items, safePage, safeSize, total, totalPages);
    }

    private String emptyToNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim().toUpperCase();
    }
}

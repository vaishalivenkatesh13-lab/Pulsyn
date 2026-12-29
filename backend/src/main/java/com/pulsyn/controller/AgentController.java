package com.pulsyn.controller;

import com.pulsyn.dto.ResourceDtos;
import com.pulsyn.exception.ApiException;
import com.pulsyn.incident.IncidentEngine;
import com.pulsyn.model.MonitoringAgent;
import com.pulsyn.model.NetworkTarget;
import com.pulsyn.repository.AgentRepository;
import com.pulsyn.repository.AuditLogRepository;
import com.pulsyn.repository.LocationRepository;
import com.pulsyn.repository.TargetRepository;
import com.pulsyn.security.AgentPrincipal;
import com.pulsyn.security.ApiKeyUtil;
import com.pulsyn.security.SecurityUtils;
import com.pulsyn.security.UserPrincipal;
import com.pulsyn.service.LiveEventWebSocketHandler;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@Tag(name = "Monitoring Agents")
public class AgentController {

    private final AgentRepository agentRepo;
    private final LocationRepository locationRepo;
    private final TargetRepository targetRepo;
    private final IncidentEngine incidentEngine;
    private final LiveEventWebSocketHandler liveEvents;
    private final AuditLogRepository auditRepo;

    public AgentController(AgentRepository agentRepo,
                           LocationRepository locationRepo,
                           TargetRepository targetRepo,
                           IncidentEngine incidentEngine,
                           LiveEventWebSocketHandler liveEvents,
                           AuditLogRepository auditRepo) {
        this.agentRepo = agentRepo;
        this.locationRepo = locationRepo;
        this.targetRepo = targetRepo;
        this.incidentEngine = incidentEngine;
        this.liveEvents = liveEvents;
        this.auditRepo = auditRepo;
    }

    public record AgentView(
            Long id,
            Long locationId,
            String locationName,
            String agentUid,
            String name,
            String apiKeyPrefix,
            String hostname,
            String osInfo,
            String agentVersion,
            String status,
            Instant lastHeartbeatAt,
            String lastIp,
            int queuedEventsCount,
            int activeThreads,
            Instant createdAt
    ) {}

    @GetMapping("/api/agents")
    public List<AgentView> list() {
        UserPrincipal user = SecurityUtils.currentUser();
        return agentRepo.findAllByOrg(user.organisationId()).stream().map(this::toView).toList();
    }

    @PostMapping("/api/agents/register")
    public ResponseEntity<ResourceDtos.AgentRegisterResponse> register(@Valid @RequestBody ResourceDtos.AgentRegisterRequest req,
                                                                       HttpServletRequest httpReq) {
        UserPrincipal user = SecurityUtils.currentUser();
        locationRepo.findByIdAndOrg(req.locationId(), user.organisationId())
                .orElseThrow(() -> ApiException.notFound("Location not found for your organisation."));

        String agentUid = "agt-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String rawApiKey = ApiKeyUtil.generateAgentKey();
        String prefix = ApiKeyUtil.extractPrefix(rawApiKey);
        String hash = ApiKeyUtil.sha256Hex(rawApiKey);

        Long id = agentRepo.create(
                user.organisationId(), req.locationId(), agentUid, req.name().trim(),
                hash, prefix, req.hostname(), req.osInfo(), req.agentVersion()
        );
        auditRepo.record(user.organisationId(), user.userId(), "USER", user.email(),
                "AGENT_REGISTERED", "AGENT", String.valueOf(id), httpReq.getRemoteAddr(), null);

        MonitoringAgent created = agentRepo.findByIdAndOrg(id, user.organisationId())
                .orElseThrow(() -> ApiException.notFound("Agent not found after registration."));
        return ResponseEntity.status(HttpStatus.CREATED).body(new ResourceDtos.AgentRegisterResponse(
                created.id(), created.agentUid(), created.name(), created.locationId(),
                rawApiKey, prefix, created.status(),
                "Copy this API key now. It is stored hashed and will not be shown again.",
                created.createdAt()
        ));
    }

    @PostMapping("/api/agents/heartbeat")
    public Map<String, Object> heartbeat(@Valid @RequestBody ResourceDtos.AgentHeartbeatRequest req,
                                         HttpServletRequest httpReq) {
        AgentPrincipal agent = SecurityUtils.currentAgent();
        Instant now = Instant.now();
        String ip = clientIp(httpReq);
        agentRepo.updateHeartbeat(
                agent.agentId(),
                req.hostname(),
                req.osInfo(),
                req.agentVersion(),
                ip,
                req.queuedEventsCount() == null ? 0 : req.queuedEventsCount(),
                req.activeThreads() == null ? 0 : req.activeThreads(),
                now
        );
        incidentEngine.handleAgentRecovered(agent.organisationId(), agent.agentId(), agent.name(), now);
        liveEvents.publish(agent.organisationId(), "AGENT_STATUS", Map.of(
                "agentId", agent.agentId(),
                "agentName", agent.name(),
                "locationId", agent.locationId(),
                "status", "ONLINE",
                "queuedEventsCount", req.queuedEventsCount() == null ? 0 : req.queuedEventsCount(),
                "lastHeartbeatAt", now.toString()
        ));
        return Map.of(
                "status", "ONLINE",
                "agentId", agent.agentId(),
                "serverTime", now.toString()
        );
    }

    @GetMapping("/api/agent/targets")
    public List<NetworkTarget> agentAssignedTargets() {
        AgentPrincipal agent = SecurityUtils.currentAgent();
        return targetRepo.findEnabledByOrgAndLocation(agent.organisationId(), agent.locationId());
    }

    @DeleteMapping("/api/agents/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id, HttpServletRequest httpReq) {
        UserPrincipal user = SecurityUtils.currentUser();
        if (agentRepo.deleteByIdAndOrg(id, user.organisationId()) == 0) {
            throw ApiException.notFound("Agent not found.");
        }
        auditRepo.record(user.organisationId(), user.userId(), "USER", user.email(),
                "AGENT_DELETED", "AGENT", String.valueOf(id), httpReq.getRemoteAddr(), null);
        return ResponseEntity.noContent().build();
    }

    private AgentView toView(MonitoringAgent a) {
        return new AgentView(
                a.id(), a.locationId(), a.locationName(), a.agentUid(), a.name(),
                a.apiKeyPrefix(), a.hostname(), a.osInfo(), a.agentVersion(), a.status(),
                a.lastHeartbeatAt(), a.lastIp(), a.queuedEventsCount(), a.activeThreads(), a.createdAt()
        );
    }

    private String clientIp(HttpServletRequest req) {
        String xf = req.getHeader("X-Forwarded-For");
        return (xf != null && !xf.isBlank()) ? xf.split(",")[0].trim() : req.getRemoteAddr();
    }
}

package com.pulsyn.incident;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pulsyn.diagnosis.DiagnosisResult;
import com.pulsyn.diagnosis.DiagnosticEngine;
import com.pulsyn.model.Incident;
import com.pulsyn.model.Location;
import com.pulsyn.model.NetworkTarget;
import com.pulsyn.model.ProbeResult;
import com.pulsyn.repository.*;
import com.pulsyn.service.LiveEventWebSocketHandler;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class IncidentEngine {

    private static final DateTimeFormatter CODE_FMT = DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final TargetRepository targetRepository;
    private final LocationRepository locationRepository;
    private final ProbeResultRepository probeResultRepository;
    private final IncidentRepository incidentRepository;
    private final IncidentEvidenceRepository evidenceRepository;
    private final DiagnosticEngine diagnosticEngine;
    private final LiveEventWebSocketHandler liveEvents;
    private final ObjectMapper objectMapper;

    public IncidentEngine(TargetRepository targetRepository,
                          LocationRepository locationRepository,
                          ProbeResultRepository probeResultRepository,
                          IncidentRepository incidentRepository,
                          IncidentEvidenceRepository evidenceRepository,
                          DiagnosticEngine diagnosticEngine,
                          LiveEventWebSocketHandler liveEvents,
                          ObjectMapper objectMapper) {
        this.targetRepository = targetRepository;
        this.locationRepository = locationRepository;
        this.probeResultRepository = probeResultRepository;
        this.incidentRepository = incidentRepository;
        this.evidenceRepository = evidenceRepository;
        this.diagnosticEngine = diagnosticEngine;
        this.liveEvents = liveEvents;
        this.objectMapper = objectMapper;
    }

    /**
     * Evaluates a newly persisted probe result inside a transaction.
     * Uses SELECT ... FOR UPDATE on the target row to avoid duplicate incidents
     * under concurrent agent/cloud submissions.
     * Late-arriving results are recorded as evidence without corrupting live state.
     */
    @Transactional
    public void processProbeResult(Long orgId, Long targetId, Long probeResultId, ProbeResult probe, boolean lateArrival) {
        Optional<NetworkTarget> targetOpt = targetRepository.findByIdAndOrgForUpdate(targetId, orgId);
        if (targetOpt.isEmpty()) return;
        NetworkTarget target = targetOpt.get();

        // Neutral ICMP BLOCKED does NOT trigger or resolve outages!
        if ("BLOCKED".equalsIgnoreCase(probe.status())) {
            if (!lateArrival) {
                targetRepository.updateState(targetId, target.consecutiveFailures(), target.consecutiveSuccesses(),
                        "BLOCKED", probe.latencyMs(), probe.measuredAt(), probe.errorMessage());
            }
            return;
        }

        if (lateArrival) {
            attachLateArrivalEvidence(orgId, target, probeResultId, probe);
            return;
        }

        boolean isFailure = !probe.success()
                || "DOWN".equalsIgnoreCase(probe.status())
                || "TIMEOUT".equalsIgnoreCase(probe.status())
                || "ERROR".equalsIgnoreCase(probe.status());
        boolean isDegraded = "DEGRADED".equalsIgnoreCase(probe.status());

        int newFailures = isFailure ? target.consecutiveFailures() + 1 : 0;
        int newSuccesses = (!isFailure && !isDegraded) ? target.consecutiveSuccesses() + 1 : 0;

        targetRepository.updateState(
                targetId,
                newFailures,
                newSuccesses,
                probe.status(),
                probe.latencyMs(),
                probe.measuredAt(),
                isFailure ? probe.errorMessage() : null
        );

        Optional<Incident> activeOpt = incidentRepository.findActiveByTarget(orgId, targetId);

        if (isFailure) {
            if (activeOpt.isPresent()) {
                Incident active = activeOpt.get();
                List<ProbeResult> recent = probeResultRepository.findRecentByLocation(
                        orgId, target.locationId(), probe.measuredAt().minus(Duration.ofMinutes(15)), 40);
                String gateway = locationRepository.findByIdAndOrg(target.locationId(), orgId).map(Location::gatewayIp).orElse(null);
                DiagnosisResult diag = diagnosticEngine.classifyProbeFailure(target, probe, recent, gateway);
                incidentRepository.updateOnFailure(
                        active.id(),
                        active.failedProbeCount() + 1,
                        probe.latencyMs(),
                        diag.classification(),
                        diag.observedFact(),
                        diag.diagnosticInterpretation(),
                        diag.possibleCause(),
                        diag.confidenceLevel(),
                        diag.uncertaintyNote()
                );
                evidenceRepository.add(
                        active.id(), orgId, probeResultId, "PROBE_FAILURE",
                        probe.probeType() + " probe failed (" + probe.status() + ")" + (probe.errorMessage() != null ? ": " + probe.errorMessage() : ""),
                        toJson(probeMeta(probe)),
                        probe.measuredAt()
                );
                liveEvents.publish(orgId, "INCIDENT_UPDATED", Map.of(
                        "incidentId", active.id(),
                        "incidentCode", active.incidentCode(),
                        "status", active.status(),
                        "targetId", targetId,
                        "classification", diag.classification()
                ));
            } else if (newFailures >= target.failureThreshold()) {
                openNetworkIncident(orgId, target, probeResultId, probe, newFailures, "NETWORK_OUTAGE");
            }
        } else if (isDegraded) {
            if (activeOpt.isPresent()) {
                Incident active = activeOpt.get();
                evidenceRepository.add(
                        active.id(), orgId, probeResultId, "DIAGNOSTIC",
                        "Degraded latency observed: " + probe.latencyMs() + " ms (threshold " + target.latencyThresholdMs() + " ms).",
                        toJson(probeMeta(probe)),
                        probe.measuredAt()
                );
            }
        } else {
            // Healthy UP check
            if (activeOpt.isPresent()) {
                Incident active = activeOpt.get();
                evidenceRepository.add(
                        active.id(), orgId, probeResultId, "PROBE_RECOVERY",
                        probe.probeType() + " recovery check succeeded (" + (probe.latencyMs() != null ? probe.latencyMs() + " ms" : "OK") + ") — " + newSuccesses + "/" + target.recoveryThreshold() + " required.",
                        toJson(probeMeta(probe)),
                        probe.measuredAt()
                );
                if (newSuccesses >= target.recoveryThreshold()) {
                    long durationSec = Math.max(0L, Duration.between(active.startedAt(), probe.measuredAt()).getSeconds());
                    incidentRepository.resolve(active.id(), probe.measuredAt(), durationSec);
                    evidenceRepository.add(
                            active.id(), orgId, probeResultId, "PROBE_RECOVERY",
                            "Incident resolved automatically after " + newSuccesses + " consecutive healthy probes (duration: " + durationSec + "s).",
                            null,
                            probe.measuredAt()
                    );
                    liveEvents.publish(orgId, "INCIDENT_RESOLVED", Map.of(
                            "incidentId", active.id(),
                            "incidentCode", active.incidentCode(),
                            "targetId", targetId,
                            "targetName", target.name(),
                            "durationSeconds", durationSec,
                            "resolvedAt", probe.measuredAt().toString()
                    ));
                }
            }
        }
    }

    @Transactional
    public void handleAgentOffline(Long orgId, Long agentId, Long locationId, String agentName,
                                   String locationName, long offlineSeconds, int thresholdSeconds, Instant now) {
        if (incidentRepository.findActiveByAgent(orgId, agentId).isPresent()) {
            return;
        }
        DiagnosisResult diag = diagnosticEngine.classifyAgentOffline(agentName, locationName, offlineSeconds, thresholdSeconds);
        String code = generateCode(now);
        String title = "Monitoring Agent Offline: " + agentName;
        Long incidentId = incidentRepository.create(
                code, orgId, locationId, null, agentId,
                "AGENT_OFFLINE", diag.severity(), title, diag.classification(),
                diag.observedFact(), diag.diagnosticInterpretation(), diag.possibleCause(),
                diag.confidenceLevel(), diag.uncertaintyNote(),
                now.minusSeconds(offlineSeconds), 0, null, null, false
        );
        evidenceRepository.add(incidentId, orgId, null, "AGENT_HEARTBEAT",
                "Heartbeat missed for " + offlineSeconds + "s (threshold " + thresholdSeconds + "s). Marked separately from network outage.",
                toJson(Map.of("offlineSeconds", offlineSeconds, "thresholdSeconds", thresholdSeconds)),
                now);
        liveEvents.publish(orgId, "INCIDENT_OPENED", Map.of(
                "incidentId", incidentId,
                "incidentCode", code,
                "incidentType", "AGENT_OFFLINE",
                "severity", diag.severity(),
                "title", title,
                "agentId", agentId
        ));
    }

    @Transactional
    public void handleAgentRecovered(Long orgId, Long agentId, String agentName, Instant now) {
        incidentRepository.findActiveByAgent(orgId, agentId).ifPresent(active -> {
            long dur = Math.max(0L, Duration.between(active.startedAt(), now).getSeconds());
            incidentRepository.resolve(active.id(), now, dur);
            evidenceRepository.add(active.id(), orgId, null, "AGENT_HEARTBEAT",
                    "Monitoring agent '" + agentName + "' resumed heartbeats. Offline incident resolved (duration: " + dur + "s).",
                    null, now);
            liveEvents.publish(orgId, "INCIDENT_RESOLVED", Map.of(
                    "incidentId", active.id(),
                    "incidentCode", active.incidentCode(),
                    "incidentType", "AGENT_OFFLINE",
                    "agentId", agentId,
                    "durationSeconds", dur
            ));
        });
    }

    private void openNetworkIncident(Long orgId, NetworkTarget target, Long probeResultId, ProbeResult probe,
                                     int consecutiveFailures, String incidentType) {
        List<ProbeResult> recent = probeResultRepository.findRecentByLocation(
                orgId, target.locationId(), probe.measuredAt().minus(Duration.ofMinutes(15)), 40);
        String gateway = locationRepository.findByIdAndOrg(target.locationId(), orgId).map(Location::gatewayIp).orElse(null);
        DiagnosisResult diag = diagnosticEngine.classifyProbeFailure(target, probe, recent, gateway);

        Instant startedAt = probe.measuredAt();
        List<ProbeResult> targetRecent = recent.stream()
                .filter(p -> p.targetId().equals(target.id()) && !p.success())
                .toList();
        if (!targetRecent.isEmpty()) {
            Instant earliest = targetRecent.stream()
                    .limit(consecutiveFailures)
                    .map(ProbeResult::measuredAt)
                    .min(Instant::compareTo)
                    .orElse(probe.measuredAt());
            if (earliest.isBefore(startedAt)) {
                startedAt = earliest;
            }
        }

        BigDecimal peak = targetRecent.stream()
                .map(ProbeResult::latencyMs)
                .filter(v -> v != null)
                .max(BigDecimal::compareTo)
                .orElse(probe.latencyMs());

        String code = generateCode(probe.measuredAt());
        String title = formatTitle(diag.classification(), target);

        Long incidentId = incidentRepository.create(
                code, orgId, target.locationId(), target.id(), probe.agentId(),
                incidentType, diag.severity(), title, diag.classification(),
                diag.observedFact(), diag.diagnosticInterpretation(), diag.possibleCause(),
                diag.confidenceLevel(), diag.uncertaintyNote(),
                startedAt, consecutiveFailures, peak, probe.packetLossPct(), "DEMO".equalsIgnoreCase(probe.source())
        );

        evidenceRepository.add(
                incidentId, orgId, probeResultId, "DIAGNOSTIC",
                "Incident opened after " + consecutiveFailures + " consecutive failures. Classification: " + diag.classification() + " (confidence: " + diag.confidenceLevel() + ").",
                toJson(probeMeta(probe)),
                probe.measuredAt()
        );

        liveEvents.publish(orgId, "INCIDENT_OPENED", Map.of(
                "incidentId", incidentId,
                "incidentCode", code,
                "incidentType", incidentType,
                "severity", diag.severity(),
                "title", title,
                "classification", diag.classification(),
                "targetId", target.id(),
                "targetName", target.name(),
                "locationId", target.locationId()
        ));
    }

    private void attachLateArrivalEvidence(Long orgId, NetworkTarget target, Long probeResultId, ProbeResult probe) {
        if (!probe.success()) {
            incidentRepository.findActiveByTarget(orgId, target.id()).ifPresent(active ->
                    evidenceRepository.add(
                            active.id(), orgId, probeResultId, "PROBE_FAILURE",
                            "[Late-arriving agent buffer] " + probe.probeType() + " failed (" + probe.status() + ") at original measurement time " + probe.measuredAt(),
                            toJson(probeMeta(probe)),
                            probe.measuredAt()
                    )
            );
        }
    }

    private String formatTitle(String classification, NetworkTarget target) {
        return switch (classification) {
            case "LOCAL_GATEWAY_UNREACHABLE" -> "Local Gateway Unreachable — " + target.locationName();
            case "DNS_RESOLUTION_FAILURE" -> "DNS Resolution Failure — " + target.host();
            case "HTTP_APPLICATION_FAILURE" -> "HTTP Application Error — " + target.name();
            case "TCP_CONNECTION_FAILURE" -> "TCP Connection Failure — " + target.name();
            case "INTERMITTENT_CONNECTIVITY" -> "Intermittent Connectivity — " + target.name();
            case "HIGH_LATENCY" -> "High Latency Detected — " + target.name();
            default -> "Connectivity Disruption — " + target.name();
        };
    }

    private String generateCode(Instant at) {
        int suffix = 1000 + RANDOM.nextInt(9000);
        return "INC-" + CODE_FMT.format(at) + "-" + suffix;
    }

    private Map<String, Object> probeMeta(ProbeResult p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("eventId", p.eventId());
        m.put("probeType", p.probeType());
        m.put("status", p.status());
        if (p.latencyMs() != null) m.put("latencyMs", p.latencyMs());
        if (p.dnsLatencyMs() != null) m.put("dnsLatencyMs", p.dnsLatencyMs());
        if (p.tcpLatencyMs() != null) m.put("tcpLatencyMs", p.tcpLatencyMs());
        if (p.httpStatusCode() != null) m.put("httpStatusCode", p.httpStatusCode());
        if (p.resolvedIp() != null) m.put("resolvedIp", p.resolvedIp());
        if (p.errorType() != null) m.put("errorType", p.errorType());
        m.put("source", p.source());
        m.put("lateArrival", p.lateArrival());
        return m;
    }

    private String toJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            return null;
        }
    }
}

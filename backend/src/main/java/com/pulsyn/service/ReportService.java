package com.pulsyn.service;

import com.pulsyn.dto.IncidentDtos;
import com.pulsyn.exception.ApiException;
import com.pulsyn.model.*;
import com.pulsyn.repository.*;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class ReportService {

    private final OrganisationRepository orgRepo;
    private final LocationRepository locationRepo;
    private final IncidentRepository incidentRepo;
    private final IncidentEvidenceRepository evidenceRepo;
    private final ProbeResultRepository probeRepo;

    public ReportService(OrganisationRepository orgRepo,
                         LocationRepository locationRepo,
                         IncidentRepository incidentRepo,
                         IncidentEvidenceRepository evidenceRepo,
                         ProbeResultRepository probeRepo) {
        this.orgRepo = orgRepo;
        this.locationRepo = locationRepo;
        this.incidentRepo = incidentRepo;
        this.evidenceRepo = evidenceRepo;
        this.probeRepo = probeRepo;
    }

    public IncidentDtos.IncidentReportResponse generateIncidentReport(Long orgId, Long incidentId) {
        Incident inc = incidentRepo.findByIdAndOrg(incidentId, orgId)
                .orElseThrow(() -> ApiException.notFound("Incident not found."));
        Organisation org = orgRepo.findById(orgId)
                .orElseThrow(() -> ApiException.notFound("Organisation not found."));
        Location loc = locationRepo.findByIdAndOrg(inc.locationId(), orgId).orElse(null);
        List<IncidentEvidence> timeline = evidenceRepo.findByIncidentAndOrg(incidentId, orgId);

        Instant windowStart = inc.startedAt().minus(Duration.ofMinutes(15));
        Instant windowEnd = (inc.resolvedAt() != null ? inc.resolvedAt() : Instant.now()).plus(Duration.ofMinutes(5));
        List<ProbeResult> windowProbes = inc.targetId() == null ? List.of() :
                probeRepo.findByTargetWindow(orgId, inc.targetId(), windowStart, windowEnd, 500);

        List<ProbeResult> failedProbes = windowProbes.stream().filter(p -> !p.success()).toList();
        Map<String, Long> breakdown = failedProbes.stream()
                .collect(Collectors.groupingBy(ProbeResult::probeType, Collectors.counting()));

        List<BigDecimal> latencies = windowProbes.stream().map(ProbeResult::latencyMs).filter(Objects::nonNull).toList();
        BigDecimal avgLatency = latencies.isEmpty() ? null :
                latencies.stream().reduce(BigDecimal.ZERO, BigDecimal::add).divide(BigDecimal.valueOf(latencies.size()), 2, RoundingMode.HALF_UP);
        BigDecimal peakLatency = latencies.stream().max(BigDecimal::compareTo).orElse(inc.peakLatencyMs());

        List<BigDecimal> losses = windowProbes.stream().map(ProbeResult::packetLossPct).filter(Objects::nonNull).toList();
        BigDecimal avgLoss = losses.isEmpty() ? inc.avgPacketLossPct() :
                losses.stream().reduce(BigDecimal.ZERO, BigDecimal::add).divide(BigDecimal.valueOf(losses.size()), 2, RoundingMode.HALF_UP);

        List<String> dnsObs = windowProbes.stream()
                .filter(p -> "DNS".equalsIgnoreCase(p.probeType()) || p.dnsLatencyMs() != null || p.resolvedIp() != null)
                .limit(12)
                .map(p -> formatProbeObs("DNS", p))
                .toList();

        List<String> tcpObs = windowProbes.stream()
                .filter(p -> "TCP".equalsIgnoreCase(p.probeType()) || p.tcpLatencyMs() != null)
                .limit(12)
                .map(p -> formatProbeObs("TCP", p))
                .toList();

        long dur = inc.durationSeconds() != null ? inc.durationSeconds()
                : Math.max(0L, Duration.between(inc.startedAt(), inc.resolvedAt() != null ? inc.resolvedAt() : Instant.now()).getSeconds());

        return new IncidentDtos.IncidentReportResponse(
                "RPT-" + inc.incidentCode(),
                Instant.now(),
                org.name(),
                inc.incidentCode(),
                inc.incidentType(),
                inc.status(),
                inc.severity(),
                inc.title(),
                inc.locationName(),
                loc == null ? null : loc.city(),
                loc == null ? null : loc.ispName(),
                inc.targetName(),
                inc.targetHost(),
                inc.targetType(),
                inc.agentName(),
                inc.startedAt(),
                inc.resolvedAt(),
                dur,
                formatDuration(dur),
                Math.max(inc.failedProbeCount(), failedProbes.size()),
                avgLatency,
                peakLatency,
                avgLoss,
                breakdown,
                dnsObs,
                tcpObs,
                new IncidentDtos.DiagnosticSummary(
                        inc.classification(),
                        inc.observedFact(),
                        inc.diagnosticInterpretation(),
                        inc.possibleCause(),
                        inc.confidenceLevel(),
                        inc.uncertaintyNote()
                ),
                timeline,
                inc.demo(),
                "This report distinguishes directly observed probe measurements from rule-based diagnostic interpretations. Suspected causes are not confirmed ISP root causes without carrier-side correlation."
        );
    }

    private String formatProbeObs(String layer, ProbeResult p) {
        StringBuilder sb = new StringBuilder(p.measuredAt().toString()).append(" — ").append(layer).append(" ").append(p.status());
        if ("DNS".equals(layer) && p.dnsLatencyMs() != null) sb.append(" (").append(p.dnsLatencyMs()).append(" ms)");
        else if ("TCP".equals(layer) && p.tcpLatencyMs() != null) sb.append(" (").append(p.tcpLatencyMs()).append(" ms)");
        else if (p.latencyMs() != null) sb.append(" (").append(p.latencyMs()).append(" ms)");
        if (p.resolvedIp() != null) sb.append(" -> ").append(p.resolvedIp());
        if (p.errorMessage() != null && !p.errorMessage().isBlank()) sb.append(" | ").append(p.errorMessage());
        return sb.toString();
    }

    private String formatDuration(long seconds) {
        long h = seconds / 3600;
        long m = (seconds % 3600) / 60;
        long s = seconds % 60;
        if (h > 0) return h + "h " + m + "m " + s + "s";
        if (m > 0) return m + "m " + s + "s";
        return s + "s";
    }
}

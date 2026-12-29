package com.pulsyn.service;

import com.pulsyn.dto.IncidentDtos;
import com.pulsyn.model.*;
import com.pulsyn.repository.*;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class DashboardService {

    private static final DateTimeFormatter HOUR_FMT = DateTimeFormatter.ofPattern("HH:00").withZone(ZoneOffset.UTC);

    private final LocationRepository locationRepo;
    private final TargetRepository targetRepo;
    private final AgentRepository agentRepo;
    private final IncidentRepository incidentRepo;
    private final ProbeResultRepository probeRepo;

    public DashboardService(LocationRepository locationRepo,
                            TargetRepository targetRepo,
                            AgentRepository agentRepo,
                            IncidentRepository incidentRepo,
                            ProbeResultRepository probeRepo) {
        this.locationRepo = locationRepo;
        this.targetRepo = targetRepo;
        this.agentRepo = agentRepo;
        this.incidentRepo = incidentRepo;
        this.probeRepo = probeRepo;
    }

    public IncidentDtos.DashboardSummaryResponse getSummary(Long orgId) {
        Instant now = Instant.now();
        Instant since24h = now.minus(Duration.ofHours(24));

        List<Location> locations = locationRepo.findAllByOrg(orgId);
        List<NetworkTarget> targets = targetRepo.findAllByOrg(orgId);
        List<MonitoringAgent> agents = agentRepo.findAllByOrg(orgId);
        List<Incident> incidents24h = incidentRepo.findAllByOrgSince(orgId, since24h);
        List<Incident> activeIncidents = incidentRepo.findFiltered(orgId, null, null, null, null, 200, 0).stream()
                .filter(i -> !"RESOLVED".equalsIgnoreCase(i.status()))
                .toList();
        List<ProbeResult> probes24h = probeRepo.findRecentByOrgSince(orgId, since24h, 5000);

        int targetsUp = 0, targetsDegraded = 0, targetsDown = 0, targetsUnknown = 0, enabledTargets = 0;
        for (NetworkTarget t : targets) {
            if (t.enabled()) enabledTargets++;
            switch (t.lastStatus() == null ? "UNKNOWN" : t.lastStatus().toUpperCase()) {
                case "UP", "BLOCKED" -> targetsUp++;
                case "DEGRADED" -> targetsDegraded++;
                case "DOWN", "TIMEOUT", "ERROR" -> targetsDown++;
                default -> targetsUnknown++;
            }
        }

        int onlineAgents = (int) agents.stream().filter(a -> "ONLINE".equalsIgnoreCase(a.status())).count();
        int offlineAgents = (int) agents.stream().filter(a -> "OFFLINE".equalsIgnoreCase(a.status())).count();

        int openInc = (int) activeIncidents.stream().filter(i -> "OPEN".equalsIgnoreCase(i.status())).count();
        int ackInc = (int) activeIncidents.stream().filter(i -> "ACKNOWLEDGED".equalsIgnoreCase(i.status())).count();
        int resolved24h = (int) incidents24h.stream().filter(i -> "RESOLVED".equalsIgnoreCase(i.status())).count();

        List<ProbeResult> measurableProbes = probes24h.stream()
                .filter(p -> !"BLOCKED".equalsIgnoreCase(p.status()))
                .toList();
        boolean hasDemo = probes24h.stream().anyMatch(p -> "DEMO".equalsIgnoreCase(p.source()))
                || incidents24h.stream().anyMatch(Incident::demo);

        BigDecimal uptimePct = null;
        if (!measurableProbes.isEmpty()) {
            long okCount = measurableProbes.stream().filter(ProbeResult::success).count();
            uptimePct = BigDecimal.valueOf((okCount * 100.0) / measurableProbes.size()).setScale(2, RoundingMode.HALF_UP);
        }

        BigDecimal avgLatency = averageLatency(measurableProbes);

        // Location health cards
        Map<Long, List<NetworkTarget>> targetsByLoc = targets.stream().collect(Collectors.groupingBy(NetworkTarget::locationId));
        Map<Long, List<MonitoringAgent>> agentsByLoc = agents.stream().collect(Collectors.groupingBy(MonitoringAgent::locationId));
        Map<Long, List<ProbeResult>> probesByLoc = measurableProbes.stream().collect(Collectors.groupingBy(ProbeResult::locationId));
        Map<Long, Long> openIncByLoc = activeIncidents.stream().collect(Collectors.groupingBy(Incident::locationId, Collectors.counting()));

        List<IncidentDtos.LocationHealthCard> locCards = locations.stream().map(loc -> {
            List<NetworkTarget> lt = targetsByLoc.getOrDefault(loc.id(), List.of());
            List<MonitoringAgent> la = agentsByLoc.getOrDefault(loc.id(), List.of());
            List<ProbeResult> lp = probesByLoc.getOrDefault(loc.id(), List.of());
            int up = (int) lt.stream().filter(t -> "UP".equalsIgnoreCase(t.lastStatus()) || "BLOCKED".equalsIgnoreCase(t.lastStatus())).count();
            int down = (int) lt.stream().filter(t -> "DOWN".equalsIgnoreCase(t.lastStatus()) || "TIMEOUT".equalsIgnoreCase(t.lastStatus()) || "ERROR".equalsIgnoreCase(t.lastStatus())).count();
            int deg = (int) lt.stream().filter(t -> "DEGRADED".equalsIgnoreCase(t.lastStatus())).count();
            int agOnline = (int) la.stream().filter(a -> "ONLINE".equalsIgnoreCase(a.status())).count();
            int locOpenInc = openIncByLoc.getOrDefault(loc.id(), 0L).intValue();
            BigDecimal locUptime = lp.isEmpty() ? null :
                    BigDecimal.valueOf((lp.stream().filter(ProbeResult::success).count() * 100.0) / lp.size()).setScale(2, RoundingMode.HALF_UP);
            String health = down > 0 ? "OUTAGE"
                    : (la.stream().anyMatch(a -> "OFFLINE".equalsIgnoreCase(a.status())) ? "AGENT_OFFLINE"
                    : (deg > 0 ? "DEGRADED"
                    : (up > 0 ? "HEALTHY" : "NO_DATA")));
            return new IncidentDtos.LocationHealthCard(
                    loc.id(), loc.name(), loc.code(), loc.city(), loc.ispName(),
                    lt.size(), up, down, agOnline, la.size(), locOpenInc,
                    averageLatency(lp), locUptime, health
            );
        }).toList();

        // Build hourly buckets from real stored probe measurements (no fabricated points!)
        Map<String, List<ProbeResult>> probesByHour = new LinkedHashMap<>();
        for (ProbeResult p : measurableProbes) {
            String bucket = HOUR_FMT.format(p.measuredAt());
            probesByHour.computeIfAbsent(bucket, k -> new ArrayList<>()).add(p);
        }

        List<IncidentDtos.TimeSeriesPoint> latencyTrend = new ArrayList<>();
        List<IncidentDtos.TimeSeriesPoint> uptimeTrend = new ArrayList<>();
        for (var e : probesByHour.entrySet()) {
            List<ProbeResult> bucketProbes = e.getValue();
            BigDecimal avg = averageLatency(bucketProbes);
            long ok = bucketProbes.stream().filter(ProbeResult::success).count();
            BigDecimal up = BigDecimal.valueOf((ok * 100.0) / bucketProbes.size()).setScale(2, RoundingMode.HALF_UP);
            latencyTrend.add(new IncidentDtos.TimeSeriesPoint(e.getKey(), avg, bucketProbes.size()));
            uptimeTrend.add(new IncidentDtos.TimeSeriesPoint(e.getKey(), up, bucketProbes.size()));
        }

        Map<String, long[]> incBuckets = new TreeMap<>();
        for (Incident inc : incidents24h) {
            String b = HOUR_FMT.format(inc.startedAt());
            long[] arr = incBuckets.computeIfAbsent(b, k -> new long[3]);
            if ("AGENT_OFFLINE".equalsIgnoreCase(inc.incidentType())) arr[2]++;
            else if ("DEGRADED_LATENCY".equalsIgnoreCase(inc.incidentType())) arr[1]++;
            else arr[0]++;
        }
        List<IncidentDtos.IncidentFreqPoint> incFreq = incBuckets.entrySet().stream()
                .map(e -> new IncidentDtos.IncidentFreqPoint(e.getKey(), e.getValue()[0], e.getValue()[1], e.getValue()[2]))
                .toList();

        List<Incident> recent = incidentRepo.findFiltered(orgId, null, null, null, null, 8, 0);

        return new IncidentDtos.DashboardSummaryResponse(
                locations.size(), targets.size(), enabledTargets,
                targetsUp, targetsDegraded, targetsDown, targetsUnknown,
                agents.size(), onlineAgents, offlineAgents,
                openInc, ackInc, resolved24h,
                uptimePct, avgLatency, probes24h.size(), hasDemo,
                locCards, latencyTrend, uptimeTrend, incFreq, recent, now
        );
    }

    private BigDecimal averageLatency(List<ProbeResult> probes) {
        List<BigDecimal> vals = probes.stream().map(ProbeResult::latencyMs).filter(Objects::nonNull).toList();
        if (vals.isEmpty()) return null;
        BigDecimal sum = vals.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        return sum.divide(BigDecimal.valueOf(vals.size()), 2, RoundingMode.HALF_UP);
    }
}

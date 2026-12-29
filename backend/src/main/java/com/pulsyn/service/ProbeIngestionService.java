package com.pulsyn.service;

import com.pulsyn.config.PulsynProperties;
import com.pulsyn.dto.ProbeDtos;
import com.pulsyn.incident.IncidentEngine;
import com.pulsyn.model.NetworkTarget;
import com.pulsyn.model.ProbeResult;
import com.pulsyn.networking.ProbeMeasurement;
import com.pulsyn.repository.ProbeResultRepository;
import com.pulsyn.repository.TargetRepository;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

@Service
public class ProbeIngestionService {

    private final TargetRepository targetRepository;
    private final ProbeResultRepository probeResultRepository;
    private final IncidentEngine incidentEngine;
    private final LiveEventWebSocketHandler liveEvents;
    private final long lateThresholdSeconds;

    public ProbeIngestionService(TargetRepository targetRepository,
                                 ProbeResultRepository probeResultRepository,
                                 IncidentEngine incidentEngine,
                                 LiveEventWebSocketHandler liveEvents,
                                 PulsynProperties properties) {
        this.targetRepository = targetRepository;
        this.probeResultRepository = probeResultRepository;
        this.incidentEngine = incidentEngine;
        this.liveEvents = liveEvents;
        this.lateThresholdSeconds = properties.getMonitoring().getLateArrivalThresholdSeconds();
    }

    public ProbeDtos.ProbeBatchResponse ingestAgentBatch(Long orgId, Long agentId, Long agentLocationId,
                                                         ProbeDtos.ProbeBatchRequest request) {
        int accepted = 0;
        int duplicates = 0;
        int rejected = 0;
        List<String> reasons = new ArrayList<>();

        // Process in chronological order so buffered replays preserve timeline semantics
        List<ProbeDtos.ProbeEventItem> sorted = request.results().stream()
                .sorted(Comparator.comparing(ProbeDtos.ProbeEventItem::measuredAt))
                .toList();

        Instant now = Instant.now();
        for (ProbeDtos.ProbeEventItem item : sorted) {
            Optional<NetworkTarget> targetOpt = targetRepository.findByIdAndOrg(item.targetId(), orgId);
            if (targetOpt.isEmpty()) {
                rejected++;
                reasons.add("Target " + item.targetId() + " not found for organisation.");
                continue;
            }
            NetworkTarget target = targetOpt.get();
            if (!target.locationId().equals(agentLocationId)) {
                rejected++;
                reasons.add("Target " + item.targetId() + " does not belong to agent's location.");
                continue;
            }

            boolean late = Duration.between(item.measuredAt(), now).getSeconds() > lateThresholdSeconds;
            Optional<Long> inserted = probeResultRepository.insertIfAbsent(
                    item.eventId(), orgId, target.locationId(), target.id(), agentId,
                    item.probeType(), item.status(), item.success(), item.latencyMs(),
                    item.dnsLatencyMs(), item.tcpLatencyMs(), item.httpStatusCode(),
                    item.packetLossPct(), item.resolvedIp(), item.errorType(),
                    item.errorMessage(), "AGENT", item.measuredAt(), late
            );
            if (inserted.isEmpty()) {
                duplicates++;
                continue;
            }

            accepted++;
            Long probeId = inserted.get();
            ProbeResult model = new ProbeResult(
                    probeId, item.eventId(), orgId, target.locationId(), target.locationName(),
                    target.id(), target.name(), target.host(), agentId,
                    item.probeType(), item.status(), item.success(), item.latencyMs(),
                    item.dnsLatencyMs(), item.tcpLatencyMs(), item.httpStatusCode(),
                    item.packetLossPct(), item.resolvedIp(), item.errorType(),
                    item.errorMessage(), "AGENT", item.measuredAt(), now, late
            );
            incidentEngine.processProbeResult(orgId, target.id(), probeId, model, late);
            publishProbeEvent(model);
        }

        return new ProbeDtos.ProbeBatchResponse(request.results().size(), accepted, duplicates, rejected, reasons);
    }

    public ProbeDtos.LiveProbeTriggerResponse ingestCloudMeasurement(NetworkTarget target, ProbeMeasurement m, String source) {
        String eventId = "cld-" + target.id() + "-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        Instant now = Instant.now();
        Optional<Long> inserted = probeResultRepository.insertIfAbsent(
                eventId, target.organisationId(), target.locationId(), target.id(), null,
                m.probeType(), m.status(), m.success(), m.latencyMs(),
                m.dnsLatencyMs(), m.tcpLatencyMs(), m.httpStatusCode(),
                m.packetLossPct(), m.resolvedIp(), m.errorType(),
                m.errorMessage(), source, m.measuredAt(), false
        );
        if (inserted.isPresent()) {
            ProbeResult model = new ProbeResult(
                    inserted.get(), eventId, target.organisationId(), target.locationId(), target.locationName(),
                    target.id(), target.name(), target.host(), null,
                    m.probeType(), m.status(), m.success(), m.latencyMs(),
                    m.dnsLatencyMs(), m.tcpLatencyMs(), m.httpStatusCode(),
                    m.packetLossPct(), m.resolvedIp(), m.errorType(),
                    m.errorMessage(), source, m.measuredAt(), now, false
            );
            incidentEngine.processProbeResult(target.organisationId(), target.id(), inserted.get(), model, false);
            publishProbeEvent(model);
        }
        return new ProbeDtos.LiveProbeTriggerResponse(
                target.id(), m.probeType(), m.status(), m.success(), m.latencyMs(),
                m.httpStatusCode(), m.resolvedIp(), m.errorType(), m.errorMessage(), m.measuredAt(), eventId
        );
    }

    private void publishProbeEvent(ProbeResult p) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("eventId", p.eventId());
        payload.put("targetId", p.targetId());
        payload.put("targetName", p.targetName());
        payload.put("locationId", p.locationId());
        payload.put("locationName", p.locationName());
        payload.put("probeType", p.probeType());
        payload.put("status", p.status());
        payload.put("success", p.success());
        payload.put("latencyMs", p.latencyMs());
        payload.put("httpStatusCode", p.httpStatusCode());
        payload.put("resolvedIp", p.resolvedIp());
        payload.put("source", p.source());
        payload.put("measuredAt", p.measuredAt().toString());
        payload.put("lateArrival", p.lateArrival());
        liveEvents.publish(p.organisationId(), "PROBE_RESULT", payload);
    }
}

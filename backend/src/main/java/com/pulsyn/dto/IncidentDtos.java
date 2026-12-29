package com.pulsyn.dto;

import com.pulsyn.model.Incident;
import com.pulsyn.model.IncidentEvidence;
import com.pulsyn.model.ProbeResult;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class IncidentDtos {
    private IncidentDtos() {}

    public record AcknowledgeRequest(
            String note
    ) {}

    public record IncidentDetailResponse(
            Incident incident,
            List<IncidentEvidence> evidence,
            List<ProbeResult> relatedProbes
    ) {}

    public record IncidentReportResponse(
            String reportId,
            Instant generatedAt,
            String organisationName,
            String incidentCode,
            String incidentType,
            String status,
            String severity,
            String title,
            String locationName,
            String locationCity,
            String locationIsp,
            String affectedTargetName,
            String affectedTargetHost,
            String affectedTargetType,
            String agentName,
            Instant startedAt,
            Instant resolvedAt,
            Long durationSeconds,
            String durationFormatted,
            int failedProbeCount,
            BigDecimal avgLatencyMs,
            BigDecimal peakLatencyMs,
            BigDecimal avgPacketLossPct,
            Map<String, Long> failureBreakdownByProbeType,
            List<String> dnsObservations,
            List<String> tcpObservations,
            DiagnosticSummary diagnostic,
            List<IncidentEvidence> timeline,
            boolean demoData,
            String disclaimer
    ) {}

    public record DiagnosticSummary(
            String classification,
            String observedFact,
            String diagnosticInterpretation,
            String possibleCause,
            String confidenceLevel,
            String uncertaintyNote
    ) {}

    public record DashboardSummaryResponse(
            int totalLocations,
            int totalTargets,
            int enabledTargets,
            int targetsUp,
            int targetsDegraded,
            int targetsDown,
            int targetsUnknown,
            int totalAgents,
            int onlineAgents,
            int offlineAgents,
            int openIncidents,
            int acknowledgedIncidents,
            int resolvedIncidents24h,
            BigDecimal uptimePct24h,
            BigDecimal avgLatencyMs24h,
            long totalProbes24h,
            boolean hasDemoData,
            List<LocationHealthCard> locationHealth,
            List<TimeSeriesPoint> latencyTrend,
            List<TimeSeriesPoint> uptimeTrend,
            List<IncidentFreqPoint> incidentFrequency,
            List<Incident> recentIncidents,
            Instant generatedAt
    ) {}

    public record LocationHealthCard(
            Long locationId,
            String name,
            String code,
            String city,
            String ispName,
            int targetCount,
            int upCount,
            int downCount,
            int onlineAgents,
            int totalAgents,
            int openIncidents,
            BigDecimal avgLatencyMs,
            BigDecimal uptimePct,
            String healthStatus
    ) {}

    public record TimeSeriesPoint(
            String bucket,
            BigDecimal value,
            long sampleCount
    ) {}

    public record IncidentFreqPoint(
            String bucket,
            long outageCount,
            long degradedCount,
            long agentOfflineCount
    ) {}
}

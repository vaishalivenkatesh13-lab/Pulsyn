package com.pulsyn.diagnosis;

import com.pulsyn.model.NetworkTarget;
import com.pulsyn.model.ProbeResult;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Rule-based diagnostic engine.
 * Strictly separates observed measurements from interpretations and possible causes.
 * Never asserts an ISP root cause without direct multi-layer evidence.
 */
@Component
public class DiagnosticEngine {

    public DiagnosisResult classifyProbeFailure(NetworkTarget target,
                                                ProbeResult latest,
                                                List<ProbeResult> recentLocationProbes,
                                                String gatewayIp) {
        String errorType = latest.errorType() == null ? "" : latest.errorType().toUpperCase();
        String host = target.host();
        String severity = target.critical() ? "CRITICAL" : "HIGH";

        boolean gatewayFailed = gatewayIp != null && !gatewayIp.isBlank() && recentLocationProbes.stream()
                .anyMatch(p -> !p.success() && gatewayIp.equalsIgnoreCase(p.targetHost()));

        long distinctTargetsFailing = recentLocationProbes.stream()
                .filter(p -> !p.success() && !"BLOCKED".equalsIgnoreCase(p.status()))
                .map(ProbeResult::targetId)
                .distinct()
                .count();

        long distinctTargetsUp = recentLocationProbes.stream()
                .filter(p -> p.success() && !"BLOCKED".equalsIgnoreCase(p.status()))
                .map(ProbeResult::targetId)
                .distinct()
                .count();

        long recentDnsFailures = recentLocationProbes.stream()
                .filter(p -> !p.success() && ("DNS".equalsIgnoreCase(p.probeType()) || (p.errorType() != null && p.errorType().contains("DNS"))))
                .count();

        long targetRecentFailures = recentLocationProbes.stream()
                .filter(p -> p.targetId().equals(target.id()) && !p.success())
                .count();
        long targetRecentSuccesses = recentLocationProbes.stream()
                .filter(p -> p.targetId().equals(target.id()) && p.success())
                .count();

        // 1. Local gateway unreachable
        if (gatewayFailed || (gatewayIp != null && gatewayIp.equalsIgnoreCase(host) && !latest.success())) {
            return new DiagnosisResult(
                    "LOCAL_GATEWAY_UNREACHABLE",
                    "Probes toward the configured local gateway (" + gatewayIp + ") failed alongside target '" + target.name() + "' (" + latest.status() + ").",
                    "Local LAN-to-router connectivity appears interrupted at this site before traffic reaches external networks.",
                    "Possible local router/switch outage, power loss at network equipment, loose cabling, VLAN misconfiguration, or DHCP failure.",
                    "HIGH",
                    "Confirmed only from the monitoring host's vantage point; a local host firewall or NIC issue could produce identical symptoms.",
                    "CRITICAL"
            );
        }

        // 2. Intermittent connectivity (oscillating pass/fail on the same target)
        if (targetRecentFailures >= 2 && targetRecentSuccesses >= 2 && !"DEGRADED".equalsIgnoreCase(latest.status())) {
            return new DiagnosisResult(
                    "INTERMITTENT_CONNECTIVITY",
                    "Target '" + target.name() + "' recorded " + targetRecentFailures + " failures and " + targetRecentSuccesses + " successful checks in the recent observation window.",
                    "Connectivity is flapping rather than experiencing a sustained outage.",
                    "Possible packet loss, Wi-Fi interference, overloaded router/NAT table, ISP link micro-drops, or upstream congestion.",
                    "MEDIUM",
                    "Alternating results alone cannot isolate whether packet loss originates on the local LAN, Wi-Fi, ISP last mile, or destination server.",
                    target.critical() ? "HIGH" : "MEDIUM"
            );
        }

        // 3. Multiple distinct targets failing simultaneously while gateway is not known failed
        if (distinctTargetsFailing >= 2 && distinctTargetsUp == 0) {
            return new DiagnosisResult(
                    "POSSIBLE_UPSTREAM_PROBLEM",
                    distinctTargetsFailing + " distinct targets at this location failed concurrently with no passing checks in the recent window. Latest: " + latest.probeType() + " " + host + " (" + latest.status() + ").",
                    "Correlated multi-target failures strongly suggest a shared connectivity boundary above any single destination service.",
                    "Possible WAN/ISP uplink interruption, firewall/egress policy block, upstream routing fault, or local router WAN failure.",
                    "MEDIUM",
                    "Pulsyn cannot confirm an ISP-side fault without traceroute/gateway confirmation and ISP NOC correlation.",
                    "CRITICAL"
            );
        }

        // 4. DNS resolution failure
        if ("DNS".equalsIgnoreCase(latest.probeType()) || errorType.contains("DNS") || recentDnsFailures >= 2) {
            return new DiagnosisResult(
                    "DNS_RESOLUTION_FAILURE",
                    "DNS lookup failed for '" + host + "' (" + safeDetail(latest) + "). " + (distinctTargetsUp > 0 ? distinctTargetsUp + " other target(s) remained reachable." : "Check if IP-based TCP targets also succeed."),
                    "Hostname-to-IP resolution could not complete from the monitoring vantage point.",
                    "Possible unreachable DNS resolver, ISP DNS outage, misconfigured local DHCP/DNS settings, DNSSEC validation failure, or domain expiry.",
                    distinctTargetsUp > 0 ? "HIGH" : "MEDIUM",
                    "If IP-literal TCP checks are also failing, DNS failure may be a secondary symptom of general uplink loss.",
                    severity
            );
        }

        // 5. HTTP application failure
        if ("HTTP".equalsIgnoreCase(latest.probeType()) && latest.httpStatusCode() != null) {
            int code = latest.httpStatusCode();
            return new DiagnosisResult(
                    "HTTP_APPLICATION_FAILURE",
                    "TCP/DNS reached '" + host + "'" + (latest.resolvedIp() != null ? " (" + latest.resolvedIp() + ")" : "") + ", and the server responded with HTTP " + code + ".",
                    "Network transport to the destination succeeded; the failure occurred at the HTTP application layer.",
                    code >= 500
                            ? "Possible destination server crash, database outage, upstream proxy error, or maintenance window."
                            : "Possible authentication redirect, misconfigured expected status code, WAF challenge, or changed endpoint path.",
                    "HIGH",
                    "HTTP status codes reflect the remote server's response and do not indicate a local internet disconnection.",
                    code >= 500 ? severity : "MEDIUM"
            );
        }

        // 6. TCP connection failure / timeout
        if ("TCP".equalsIgnoreCase(latest.probeType()) || errorType.startsWith("TCP")) {
            return new DiagnosisResult(
                    "TCP_CONNECTION_FAILURE",
                    "TCP connection to '" + host + "'" + (target.port() != null ? ":" + target.port() : "") + " failed with " + latest.status() + " (" + safeDetail(latest) + ").",
                    "DNS resolved" + (latest.resolvedIp() != null ? " to " + latest.resolvedIp() : "") + ", but the TCP three-way handshake did not complete.",
                    "Possible firewall port block, target service down, intermediate packet drop, or ISP routing issue to that destination.",
                    "MEDIUM",
                    "A single target TCP timeout cannot distinguish between a remote host outage and path-level packet dropping.",
                    severity
            );
        }

        // 7. High latency degradation
        if ("DEGRADED".equalsIgnoreCase(latest.status())) {
            return new DiagnosisResult(
                    "HIGH_LATENCY",
                    "Target '" + target.name() + "' responded in " + latest.latencyMs() + " ms, exceeding the configured threshold of " + target.latencyThresholdMs() + " ms.",
                    "Connectivity succeeded, but response time is significantly degraded compared to the threshold.",
                    "Possible bandwidth saturation, bufferbloat, Wi-Fi congestion, suboptimal routing path, or destination server load.",
                    "MEDIUM",
                    "Latency spikes may originate locally (bulk downloads/backups), across the ISP transit path, or on the remote server.",
                    "MEDIUM"
            );
        }

        // Default fallback
        return new DiagnosisResult(
                "POSSIBLE_UPSTREAM_PROBLEM",
                "Target '" + target.name() + "' (" + host + ") returned " + latest.status() + ": " + safeDetail(latest) + ".",
                "Repeated checks failed to reach the configured target.",
                "Possible remote service outage, path loss, firewall rule change, or local egress issue.",
                "LOW",
                "Insufficient cross-target or gateway evidence to narrow the cause further.",
                severity
        );
    }

    public DiagnosisResult classifyAgentOffline(String agentName, String locationName, long offlineSeconds, int thresholdSeconds) {
        return new DiagnosisResult(
                "AGENT_UNAVAILABLE",
                "Monitoring agent '" + agentName + "' at '" + locationName + "' has not sent a heartbeat for " + offlineSeconds + " seconds (threshold: " + thresholdSeconds + "s).",
                "Telemetry ingestion from this site has stopped. Pulsyn intentionally separates an unavailable agent from a confirmed network outage.",
                "Possible host computer powered off or asleep, agent process stopped, local OS update/restart, or complete site uplink loss preventing heartbeats.",
                "MEDIUM",
                "Without an out-of-band path, Pulsyn cannot confirm whether the site internet failed or only the host running the monitoring agent went offline.",
                "HIGH"
        );
    }

    private String safeDetail(ProbeResult p) {
        if (p.errorMessage() != null && !p.errorMessage().isBlank()) return p.errorMessage();
        if (p.errorType() != null && !p.errorType().isBlank()) return p.errorType();
        return p.status();
    }
}

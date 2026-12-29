package com.pulsyn.diagnosis;

import com.pulsyn.model.NetworkTarget;
import com.pulsyn.model.ProbeResult;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DiagnosticEngineTest {

    private final DiagnosticEngine engine = new DiagnosticEngine();

    private NetworkTarget sampleTarget(Long id, String name, String type, String host, Integer port, boolean critical) {
        return new NetworkTarget(id, 1L, 1L, "HQ", name, type, host, port, "/", 200,
                30, 5000, 300, 3, 2, "AGENT", true, critical,
                3, 0, "DOWN", null, Instant.now(), "err", Instant.now(), Instant.now());
    }

    private ProbeResult sampleProbe(Long targetId, String type, String host, String status, boolean ok,
                                    Integer httpCode, String errorType, String errorMsg, BigDecimal latency) {
        return new ProbeResult(1L, "evt-" + targetId + "-" + Math.random(), 1L, 1L, "HQ",
                targetId, "Target", host, 1L, type, status, ok, latency, null, null,
                httpCode, ok ? BigDecimal.ZERO : new BigDecimal("100.00"), "93.184.216.34",
                errorType, errorMsg, "AGENT", Instant.now(), Instant.now(), false);
    }

    @Test
    void detectsLocalGatewayUnreachable() {
        var target = sampleTarget(1L, "Cloudflare DNS", "TCP", "1.1.1.1", 53, true);
        var failed = sampleProbe(1L, "TCP", "1.1.1.1", "TIMEOUT", false, null, "TCP_TIMEOUT", "timeout", new BigDecimal("5000"));
        var gwFail = sampleProbe(2L, "TCP", "192.168.1.1", "DOWN", false, null, "TCP_CONNECT_ERROR", "no route", null);

        var diag = engine.classifyProbeFailure(target, failed, List.of(failed, gwFail), "192.168.1.1");
        assertThat(diag.classification()).isEqualTo("LOCAL_GATEWAY_UNREACHABLE");
        assertThat(diag.severity()).isEqualTo("CRITICAL");
        assertThat(diag.uncertaintyNote()).isNotBlank();
    }

    @Test
    void detectsDnsResolutionFailureWhenOtherTargetsUp() {
        var target = sampleTarget(1L, "ERP Portal", "DNS", "erp.example.com", null, false);
        var dnsFail = sampleProbe(1L, "DNS", "erp.example.com", "DOWN", false, null, "DNS_RESOLUTION_FAILURE", "UnknownHost", null);
        var otherUp = sampleProbe(2L, "TCP", "1.1.1.1", "UP", true, null, null, null, new BigDecimal("18.5"));

        var diag = engine.classifyProbeFailure(target, dnsFail, List.of(dnsFail, otherUp), "192.168.1.1");
        assertThat(diag.classification()).isEqualTo("DNS_RESOLUTION_FAILURE");
        assertThat(diag.confidenceLevel()).isEqualTo("HIGH");
    }

    @Test
    void detectsHttp500AsApplicationFailureNotInternetOutage() {
        var target = sampleTarget(1L, "Hospital EHR", "HTTP", "ehr.example.org", 443, true);
        var http500 = sampleProbe(1L, "HTTP", "ehr.example.org", "DOWN", false, 500, "HTTP_STATUS_500", "HTTP 500", new BigDecimal("140"));
        var otherUp = sampleProbe(2L, "TCP", "8.8.8.8", "UP", true, null, null, null, new BigDecimal("22"));

        var diag = engine.classifyProbeFailure(target, http500, List.of(http500, otherUp), "192.168.1.1");
        assertThat(diag.classification()).isEqualTo("HTTP_APPLICATION_FAILURE");
        assertThat(diag.diagnosticInterpretation()).contains("application layer");
        assertThat(diag.uncertaintyNote()).contains("do not indicate a local internet disconnection");
    }

    @Test
    void detectsIntermittentConnectivity() {
        var target = sampleTarget(1L, "VPN Gateway", "TCP", "vpn.example.com", 443, false);
        var f1 = sampleProbe(1L, "TCP", "vpn.example.com", "TIMEOUT", false, null, "TCP_TIMEOUT", "timeout", null);
        var f2 = sampleProbe(1L, "TCP", "vpn.example.com", "DOWN", false, null, "TCP_CONNECT_ERROR", "reset", null);
        var s1 = sampleProbe(1L, "TCP", "vpn.example.com", "UP", true, null, null, null, new BigDecimal("35"));
        var s2 = sampleProbe(1L, "TCP", "vpn.example.com", "UP", true, null, null, null, new BigDecimal("41"));

        var diag = engine.classifyProbeFailure(target, f1, List.of(f1, f2, s1, s2), null);
        assertThat(diag.classification()).isEqualTo("INTERMITTENT_CONNECTIVITY");
    }

    @Test
    void classifiesAgentOfflineSeparatelyFromNetworkOutage() {
        var diag = engine.classifyAgentOffline("Branch-North-Agent", "North Clinic", 145, 90);
        assertThat(diag.classification()).isEqualTo("AGENT_UNAVAILABLE");
        assertThat(diag.diagnosticInterpretation()).contains("separates an unavailable agent from a confirmed network outage");
    }
}

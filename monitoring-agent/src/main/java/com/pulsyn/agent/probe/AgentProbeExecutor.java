package com.pulsyn.agent.probe;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.*;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class AgentProbeExecutor {

    private static final Pattern WIN_LOSS = Pattern.compile("Lost\\s*=\\s*\\d+\\s*\\((\\d+)%\\s*loss\\)", Pattern.CASE_INSENSITIVE);
    private static final Pattern NIX_LOSS = Pattern.compile("(\\d+(?:\\.\\d+)?)%\\s*packet loss", Pattern.CASE_INSENSITIVE);

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    public AgentProbeEvent execute(AgentTarget target) {
        String eventId = "agt-" + target.id() + "-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        Instant now = Instant.now();
        String host = target.host().trim();

        // Always refuse cloud metadata endpoints even on local agents
        if (host.equalsIgnoreCase("169.254.169.254") || host.equalsIgnoreCase("metadata.google.internal")) {
            return new AgentProbeEvent(eventId, target.id(), target.targetType(), "ERROR", false,
                    null, null, null, null, null, null, "BLOCKED_TARGET", "Cloud metadata endpoints are forbidden.", now);
        }

        return switch (target.targetType().toUpperCase(Locale.ROOT)) {
            case "TCP" -> probeTcp(eventId, target, now);
            case "DNS" -> probeDns(eventId, target, now);
            case "HTTP" -> probeHttp(eventId, target, now);
            case "ICMP" -> probeIcmp(eventId, target, now);
            default -> new AgentProbeEvent(eventId, target.id(), target.targetType(), "ERROR", false,
                    null, null, null, null, null, null, "UNSUPPORTED_TYPE", "Unsupported type: " + target.targetType(), now);
        };
    }

    private AgentProbeEvent probeTcp(String eventId, AgentTarget t, Instant now) {
        int port = t.port() == null ? 443 : t.port();
        long dnsStart = System.nanoTime();
        InetAddress addr;
        try {
            addr = InetAddress.getByName(t.host());
        } catch (UnknownHostException ex) {
            BigDecimal dns = ms(dnsStart);
            return new AgentProbeEvent(eventId, t.id(), "TCP", "DOWN", false, dns, dns, null, null,
                    new BigDecimal("100.00"), null, "DNS_FAILURE", ex.getMessage(), now);
        }
        BigDecimal dns = ms(dnsStart);
        long tcpStart = System.nanoTime();
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(addr, port), t.timeoutMs());
            BigDecimal tcp = ms(tcpStart);
            String status = tcp.intValue() > t.latencyThresholdMs() ? "DEGRADED" : "UP";
            return new AgentProbeEvent(eventId, t.id(), "TCP", status, true, tcp, dns, tcp, null,
                    BigDecimal.ZERO, addr.getHostAddress(), null, null, now);
        } catch (SocketTimeoutException ex) {
            BigDecimal tcp = ms(tcpStart);
            return new AgentProbeEvent(eventId, t.id(), "TCP", "TIMEOUT", false, tcp, dns, tcp, null,
                    new BigDecimal("100.00"), addr.getHostAddress(), "TCP_TIMEOUT", "Timed out connecting to port " + port, now);
        } catch (Exception ex) {
            BigDecimal tcp = ms(tcpStart);
            return new AgentProbeEvent(eventId, t.id(), "TCP", "DOWN", false, tcp, dns, tcp, null,
                    new BigDecimal("100.00"), addr.getHostAddress(), "TCP_CONNECT_ERROR", safe(ex), now);
        }
    }

    private AgentProbeEvent probeDns(String eventId, AgentTarget t, Instant now) {
        long start = System.nanoTime();
        try {
            InetAddress[] addrs = InetAddress.getAllByName(t.host());
            BigDecimal d = ms(start);
            String ip = addrs.length > 0 ? addrs[0].getHostAddress() : null;
            String status = d.intValue() > t.latencyThresholdMs() ? "DEGRADED" : "UP";
            return new AgentProbeEvent(eventId, t.id(), "DNS", status, true, d, d, null, null,
                    BigDecimal.ZERO, ip, null, null, now);
        } catch (UnknownHostException ex) {
            BigDecimal d = ms(start);
            return new AgentProbeEvent(eventId, t.id(), "DNS", "DOWN", false, d, d, null, null,
                    new BigDecimal("100.00"), null, "DNS_RESOLUTION_FAILURE", safe(ex), now);
        }
    }

    private AgentProbeEvent probeHttp(String eventId, AgentTarget t, Instant now) {
        String scheme = (t.port() != null && t.port() == 80) ? "http" : "https";
        String path = (t.urlPath() == null || t.urlPath().isBlank()) ? "/" : t.urlPath();
        String authority = (t.port() == null || (scheme.equals("https") && t.port() == 443) || (scheme.equals("http") && t.port() == 80))
                ? t.host() : t.host() + ":" + t.port();
        URI uri = URI.create(scheme + "://" + authority + (path.startsWith("/") ? path : "/" + path));

        long dnsStart = System.nanoTime();
        String resolvedIp;
        try {
            resolvedIp = InetAddress.getByName(t.host()).getHostAddress();
        } catch (UnknownHostException ex) {
            BigDecimal dns = ms(dnsStart);
            return new AgentProbeEvent(eventId, t.id(), "HTTP", "DOWN", false, dns, dns, null, null,
                    new BigDecimal("100.00"), null, "DNS_FAILURE", "DNS resolution failed: " + t.host(), now);
        }
        BigDecimal dns = ms(dnsStart);

        HttpRequest req = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofMillis(t.timeoutMs()))
                .header("User-Agent", "Pulsyn-Agent/1.0")
                .GET()
                .build();
        long start = System.nanoTime();
        try {
            HttpResponse<Void> resp = httpClient.send(req, HttpResponse.BodyHandlers.discarding());
            BigDecimal total = ms(start);
            int code = resp.statusCode();
            Integer expected = t.expectedStatusCode();
            boolean ok = expected != null ? (code == expected || (expected == 200 && code >= 200 && code < 400))
                    : (code >= 200 && code < 400);
            if (!ok) {
                return new AgentProbeEvent(eventId, t.id(), "HTTP", "DOWN", false, total, dns, null, code,
                        BigDecimal.ZERO, resolvedIp, "HTTP_STATUS_" + code, "Unexpected HTTP " + code, now);
            }
            String status = total.intValue() > t.latencyThresholdMs() ? "DEGRADED" : "UP";
            return new AgentProbeEvent(eventId, t.id(), "HTTP", status, true, total, dns, null, code,
                    BigDecimal.ZERO, resolvedIp, null, null, now);
        } catch (HttpTimeoutException ex) {
            return new AgentProbeEvent(eventId, t.id(), "HTTP", "TIMEOUT", false, ms(start), dns, null, null,
                    new BigDecimal("100.00"), resolvedIp, "HTTP_TIMEOUT", "Request timed out", now);
        } catch (Exception ex) {
            return new AgentProbeEvent(eventId, t.id(), "HTTP", "DOWN", false, ms(start), dns, null, null,
                    new BigDecimal("100.00"), resolvedIp, "HTTP_ERROR", safe(ex), now);
        }
    }

    private AgentProbeEvent probeIcmp(String eventId, AgentTarget t, Instant now) {
        if (!t.host().matches("^[A-Za-z0-9._:-]+$")) {
            return new AgentProbeEvent(eventId, t.id(), "ICMP", "ERROR", false, null, null, null, null,
                    null, null, "INVALID_HOST", "Invalid host format", now);
        }
        boolean win = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        ProcessBuilder pb = win
                ? new ProcessBuilder("ping", "-n", "2", "-w", String.valueOf(Math.max(1000, t.timeoutMs())), t.host())
                : new ProcessBuilder("ping", "-c", "2", "-W", String.valueOf(Math.max(1, t.timeoutMs() / 1000)), t.host());
        pb.redirectErrorStream(true);
        long start = System.nanoTime();
        try {
            Process p = pb.start();
            StringBuilder out = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String line;
                while ((line = br.readLine()) != null) out.append(line).append('\n');
            }
            if (!p.waitFor(Math.max(3000, t.timeoutMs() + 2500), TimeUnit.MILLISECONDS)) {
                p.destroyForcibly();
                return new AgentProbeEvent(eventId, t.id(), "ICMP", "BLOCKED", true, null, null, null, null,
                        null, null, "ICMP_BLOCKED", "No echo reply; blocked ICMP alone does not confirm outage.", now);
            }
            BigDecimal avg = ms(start).divide(new BigDecimal("2"), 2, RoundingMode.HALF_UP);
            BigDecimal loss = parseLoss(out.toString());
            if (p.exitValue() == 0 && (loss == null || loss.intValue() < 100)) {
                String status = (avg.intValue() > t.latencyThresholdMs() || (loss != null && loss.intValue() > 0)) ? "DEGRADED" : "UP";
                return new AgentProbeEvent(eventId, t.id(), "ICMP", status, true, avg, null, null, null,
                        loss == null ? BigDecimal.ZERO : loss, null, null, null, now);
            }
            return new AgentProbeEvent(eventId, t.id(), "ICMP", "BLOCKED", true, null, null, null, null,
                    loss == null ? new BigDecimal("100.00") : loss, null, "ICMP_BLOCKED",
                    "ICMP unreachable or filtered; treat as neutral signal.", now);
        } catch (Exception ex) {
            return new AgentProbeEvent(eventId, t.id(), "ICMP", "BLOCKED", true, null, null, null, null,
                    null, null, "ICMP_UNAVAILABLE", safe(ex), now);
        }
    }

    private BigDecimal parseLoss(String s) {
        Matcher m1 = WIN_LOSS.matcher(s);
        if (m1.find()) return new BigDecimal(m1.group(1));
        Matcher m2 = NIX_LOSS.matcher(s);
        if (m2.find()) return new BigDecimal(m2.group(1));
        return null;
    }

    private BigDecimal ms(long startNano) {
        return BigDecimal.valueOf((System.nanoTime() - startNano) / 1_000_000.0).setScale(2, RoundingMode.HALF_UP);
    }

    private String safe(Throwable t) {
        return t.getMessage() == null || t.getMessage().isBlank() ? t.getClass().getSimpleName() : t.getMessage();
    }
}

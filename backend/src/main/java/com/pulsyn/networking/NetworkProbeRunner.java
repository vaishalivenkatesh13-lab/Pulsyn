package com.pulsyn.networking;

import com.pulsyn.model.NetworkTarget;
import com.pulsyn.security.TargetSafetyValidator;
import org.springframework.stereotype.Component;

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
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Executes real network probes using Java Socket, InetAddress, HttpClient,
 * and optional bounded ICMP ping. Always checks SSRF safety before cloud probing.
 */
@Component
public class NetworkProbeRunner {

    private static final Pattern WIN_LOSS = Pattern.compile("Lost\\s*=\\s*\\d+\\s*\\((\\d+)%\\s*loss\\)", Pattern.CASE_INSENSITIVE);
    private static final Pattern NIX_LOSS = Pattern.compile("(\\d+(?:\\.\\d+)?)%\\s*packet loss", Pattern.CASE_INSENSITIVE);

    private final TargetSafetyValidator safetyValidator;
    private final HttpClient httpClient;

    public NetworkProbeRunner(TargetSafetyValidator safetyValidator) {
        this.safetyValidator = safetyValidator;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    public ProbeMeasurement execute(NetworkTarget target) {
        Instant started = Instant.now();
        try {
            if (!safetyValidator.allowPrivateForCloud()) {
                safetyValidator.enforcePublicHostOnly(target.host().trim().toLowerCase(Locale.ROOT));
            }
        } catch (RuntimeException blocked) {
            return new ProbeMeasurement(
                    target.targetType(), "ERROR", false, null, null, null, null, null, null,
                    "SSRF_BLOCKED", blocked.getMessage(), started
            );
        }

        return switch (target.targetType().toUpperCase(Locale.ROOT)) {
            case "TCP" -> probeTcp(target.host(), target.port() == null ? 443 : target.port(), target.timeoutMs(), target.latencyThresholdMs(), started);
            case "DNS" -> probeDns(target.host(), target.latencyThresholdMs(), started);
            case "HTTP" -> probeHttp(target.host(), target.port(), target.urlPath(), target.expectedStatusCode(), target.timeoutMs(), target.latencyThresholdMs(), started);
            case "ICMP" -> probeIcmp(target.host(), target.timeoutMs(), target.latencyThresholdMs(), started);
            default -> new ProbeMeasurement(target.targetType(), "ERROR", false, null, null, null, null, null, null,
                    "UNSUPPORTED_TYPE", "Unsupported probe type: " + target.targetType(), started);
        };
    }

    public ProbeMeasurement probeTcp(String host, int port, int timeoutMs, int latencyThresholdMs, Instant measuredAt) {
        long dnsStart = System.nanoTime();
        InetAddress addr;
        try {
            addr = InetAddress.getByName(host);
        } catch (UnknownHostException ex) {
            BigDecimal dnsMs = elapsedMs(dnsStart);
            return new ProbeMeasurement("TCP", "DOWN", false, dnsMs, dnsMs, null, null, new BigDecimal("100.00"),
                    null, "DNS_FAILURE", "Unable to resolve host: " + host, measuredAt);
        }
        BigDecimal dnsMs = elapsedMs(dnsStart);

        if (!safetyValidator.allowPrivateForCloud() && safetyValidator.isUnsafeForCloud(addr)) {
            return new ProbeMeasurement("TCP", "ERROR", false, null, dnsMs, null, null, null,
                    addr.getHostAddress(), "SSRF_BLOCKED", "Resolved IP is private or reserved.", measuredAt);
        }

        long tcpStart = System.nanoTime();
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(addr, port), timeoutMs);
            BigDecimal tcpMs = elapsedMs(tcpStart);
            String status = tcpMs.intValue() > latencyThresholdMs ? "DEGRADED" : "UP";
            return new ProbeMeasurement("TCP", status, true, tcpMs, dnsMs, tcpMs, null, BigDecimal.ZERO,
                    addr.getHostAddress(), null, null, measuredAt);
        } catch (SocketTimeoutException ex) {
            BigDecimal tcpMs = elapsedMs(tcpStart);
            return new ProbeMeasurement("TCP", "TIMEOUT", false, tcpMs, dnsMs, tcpMs, null, new BigDecimal("100.00"),
                    addr.getHostAddress(), "TCP_TIMEOUT", "TCP handshake timed out after " + timeoutMs + "ms on port " + port, measuredAt);
        } catch (Exception ex) {
            BigDecimal tcpMs = elapsedMs(tcpStart);
            return new ProbeMeasurement("TCP", "DOWN", false, tcpMs, dnsMs, tcpMs, null, new BigDecimal("100.00"),
                    addr.getHostAddress(), "TCP_CONNECT_ERROR", safeMsg(ex), measuredAt);
        }
    }

    public ProbeMeasurement probeDns(String host, int latencyThresholdMs, Instant measuredAt) {
        long start = System.nanoTime();
        try {
            InetAddress[] addresses = InetAddress.getAllByName(host);
            BigDecimal ms = elapsedMs(start);
            String ip = addresses.length > 0 ? addresses[0].getHostAddress() : null;
            String status = ms.intValue() > latencyThresholdMs ? "DEGRADED" : "UP";
            return new ProbeMeasurement("DNS", status, true, ms, ms, null, null, BigDecimal.ZERO,
                    ip, null, null, measuredAt);
        } catch (UnknownHostException ex) {
            BigDecimal ms = elapsedMs(start);
            return new ProbeMeasurement("DNS", "DOWN", false, ms, ms, null, null, new BigDecimal("100.00"),
                    null, "DNS_RESOLUTION_FAILURE", "DNS lookup failed for " + host + ": " + safeMsg(ex), measuredAt);
        } catch (Exception ex) {
            BigDecimal ms = elapsedMs(start);
            return new ProbeMeasurement("DNS", "ERROR", false, ms, ms, null, null, null,
                    null, "DNS_ERROR", safeMsg(ex), measuredAt);
        }
    }

    public ProbeMeasurement probeHttp(String host, Integer port, String urlPath, Integer expectedStatus,
                                      int timeoutMs, int latencyThresholdMs, Instant measuredAt) {
        String scheme = (port != null && port == 80) ? "http" : "https";
        String path = (urlPath == null || urlPath.isBlank()) ? "/" : (urlPath.startsWith("/") ? urlPath : "/" + urlPath);
        String authority = (port == null || (scheme.equals("https") && port == 443) || (scheme.equals("http") && port == 80))
                ? host : host + ":" + port;
        URI uri;
        try {
            uri = URI.create(scheme + "://" + authority + path);
        } catch (IllegalArgumentException ex) {
            return new ProbeMeasurement("HTTP", "ERROR", false, null, null, null, null, null,
                    null, "INVALID_URI", safeMsg(ex), measuredAt);
        }

        long dnsStart = System.nanoTime();
        String resolvedIp = null;
        try {
            InetAddress addr = InetAddress.getByName(host);
            resolvedIp = addr.getHostAddress();
            if (!safetyValidator.allowPrivateForCloud() && safetyValidator.isUnsafeForCloud(addr)) {
                return new ProbeMeasurement("HTTP", "ERROR", false, null, elapsedMs(dnsStart), null, null, null,
                        resolvedIp, "SSRF_BLOCKED", "Resolved IP is private or reserved.", measuredAt);
            }
        } catch (UnknownHostException ex) {
            BigDecimal dnsMs = elapsedMs(dnsStart);
            return new ProbeMeasurement("HTTP", "DOWN", false, dnsMs, dnsMs, null, null, new BigDecimal("100.00"),
                    null, "DNS_FAILURE", "DNS lookup failed before HTTP request: " + host, measuredAt);
        }
        BigDecimal dnsMs = elapsedMs(dnsStart);

        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofMillis(timeoutMs))
                .header("User-Agent", "Pulsyn-Monitor/1.0")
                .GET()
                .build();

        long reqStart = System.nanoTime();
        try {
            HttpResponse<Void> resp = httpClient.send(request, HttpResponse.BodyHandlers.discarding());
            BigDecimal totalMs = elapsedMs(reqStart);
            int code = resp.statusCode();
            boolean codeOk = expectedStatus != null ? (code == expectedStatus || (expectedStatus == 200 && code >= 200 && code < 400))
                    : (code >= 200 && code < 400);
            if (!codeOk) {
                return new ProbeMeasurement("HTTP", "DOWN", false, totalMs, dnsMs, null, code, BigDecimal.ZERO,
                        resolvedIp, "HTTP_STATUS_" + code, "Received HTTP " + code + " (expected " + (expectedStatus == null ? "2xx/3xx" : expectedStatus) + ")", measuredAt);
            }
            String status = totalMs.intValue() > latencyThresholdMs ? "DEGRADED" : "UP";
            return new ProbeMeasurement("HTTP", status, true, totalMs, dnsMs, null, code, BigDecimal.ZERO,
                    resolvedIp, null, null, measuredAt);
        } catch (HttpTimeoutException ex) {
            BigDecimal totalMs = elapsedMs(reqStart);
            return new ProbeMeasurement("HTTP", "TIMEOUT", false, totalMs, dnsMs, null, null, new BigDecimal("100.00"),
                    resolvedIp, "HTTP_TIMEOUT", "HTTP request timed out after " + timeoutMs + "ms", measuredAt);
        } catch (Exception ex) {
            BigDecimal totalMs = elapsedMs(reqStart);
            return new ProbeMeasurement("HTTP", "DOWN", false, totalMs, dnsMs, null, null, new BigDecimal("100.00"),
                    resolvedIp, "HTTP_ERROR", safeMsg(ex), measuredAt);
        }
    }

    /**
     * Optional ICMP probe. Note: A blocked ICMP response is reported as BLOCKED (neutral),
     * NOT as a confirmed internet outage.
     */
    public ProbeMeasurement probeIcmp(String host, int timeoutMs, int latencyThresholdMs, Instant measuredAt) {
        if (!host.matches("^[A-Za-z0-9._:-]+$")) {
            return new ProbeMeasurement("ICMP", "ERROR", false, null, null, null, null, null,
                    null, "INVALID_HOST", "Invalid host format for ICMP check.", measuredAt);
        }
        String resolvedIp = null;
        try {
            InetAddress addr = InetAddress.getByName(host);
            resolvedIp = addr.getHostAddress();
            if (!safetyValidator.allowPrivateForCloud() && safetyValidator.isUnsafeForCloud(addr)) {
                return new ProbeMeasurement("ICMP", "ERROR", false, null, null, null, null, null,
                        resolvedIp, "SSRF_BLOCKED", "Resolved IP is private or reserved.", measuredAt);
            }
        } catch (UnknownHostException ex) {
            return new ProbeMeasurement("ICMP", "DOWN", false, null, null, null, null, new BigDecimal("100.00"),
                    null, "DNS_FAILURE", "Unable to resolve host for ICMP probe: " + host, measuredAt);
        }

        boolean isWindows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        ProcessBuilder pb = isWindows
                ? new ProcessBuilder("ping", "-n", "2", "-w", String.valueOf(Math.max(1000, timeoutMs)), host)
                : new ProcessBuilder("ping", "-c", "2", "-W", String.valueOf(Math.max(1, timeoutMs / 1000)), host);
        pb.redirectErrorStream(true);

        long start = System.nanoTime();
        try {
            Process proc = pb.start();
            StringBuilder out = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(proc.getInputStream()))) {
                String line;
                while ((line = br.readLine()) != null) {
                    out.append(line).append('\n');
                }
            }
            boolean finished = proc.waitFor(Math.max(3000, timeoutMs + 2500), TimeUnit.MILLISECONDS);
            if (!finished) {
                proc.destroyForcibly();
                return new ProbeMeasurement("ICMP", "BLOCKED", true, null, null, null, null, null,
                        resolvedIp, "ICMP_TIMEOUT_OR_BLOCKED", "ICMP echo timed out. Note: firewalls frequently block ICMP without indicating an outage.", measuredAt);
            }
            BigDecimal ms = elapsedMs(start).divide(new BigDecimal("2"), 2, RoundingMode.HALF_UP);
            BigDecimal loss = parsePacketLoss(out.toString());
            if (proc.exitValue() == 0 && (loss == null || loss.intValue() < 100)) {
                String status = (ms.intValue() > latencyThresholdMs || (loss != null && loss.intValue() > 0)) ? "DEGRADED" : "UP";
                return new ProbeMeasurement("ICMP", status, true, ms, null, null, null, loss == null ? BigDecimal.ZERO : loss,
                        resolvedIp, null, null, measuredAt);
            }
            return new ProbeMeasurement("ICMP", "BLOCKED", true, null, null, null, null, loss == null ? new BigDecimal("100.00") : loss,
                    resolvedIp, "ICMP_UNREACHABLE_OR_BLOCKED", "No ICMP echo reply received. Blocked ICMP alone does not confirm internet failure.", measuredAt);
        } catch (Exception ex) {
            return new ProbeMeasurement("ICMP", "BLOCKED", true, null, null, null, null, null,
                    resolvedIp, "ICMP_UNAVAILABLE", "ICMP tool unavailable or restricted: " + safeMsg(ex), measuredAt);
        }
    }

    private BigDecimal parsePacketLoss(String text) {
        Matcher m1 = WIN_LOSS.matcher(text);
        if (m1.find()) return new BigDecimal(m1.group(1));
        Matcher m2 = NIX_LOSS.matcher(text);
        if (m2.find()) return new BigDecimal(m2.group(1));
        return null;
    }

    private BigDecimal elapsedMs(long startNano) {
        return BigDecimal.valueOf((System.nanoTime() - startNano) / 1_000_000.0)
                .setScale(2, RoundingMode.HALF_UP);
    }

    private String safeMsg(Throwable t) {
        String msg = t.getMessage();
        return (msg == null || msg.isBlank()) ? t.getClass().getSimpleName() : msg;
    }
}

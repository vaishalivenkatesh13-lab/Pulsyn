package com.pulsyn.networking;

import com.pulsyn.security.TargetSafetyValidator;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

@Service
public class TracerouteService {

    private final TargetSafetyValidator safetyValidator;

    public TracerouteService(TargetSafetyValidator safetyValidator) {
        this.safetyValidator = safetyValidator;
    }

    public TracerouteResult trace(String host, int maxHops) {
        if (host == null || !host.matches("^[A-Za-z0-9._:-]{1,253}$")) {
            throw new IllegalArgumentException("Invalid hostname for traceroute.");
        }
        int boundedHops = Math.min(20, Math.max(3, maxHops));
        if (!safetyValidator.allowPrivateForCloud()) {
            safetyValidator.enforcePublicHostOnly(host.toLowerCase(Locale.ROOT));
        }

        boolean isWindows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        ProcessBuilder pb = isWindows
                ? new ProcessBuilder("tracert", "-d", "-h", String.valueOf(boundedHops), "-w", "1000", host)
                : new ProcessBuilder("traceroute", "-n", "-m", String.valueOf(boundedHops), "-w", "1", host);
        pb.redirectErrorStream(true);

        List<String> hops = new ArrayList<>();
        try {
            Process proc = pb.start();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(proc.getInputStream()))) {
                String line;
                while ((line = br.readLine()) != null && hops.size() < 40) {
                    String trimmed = line.trim();
                    if (!trimmed.isEmpty()) {
                        hops.add(trimmed);
                    }
                }
            }
            boolean done = proc.waitFor(15, TimeUnit.SECONDS);
            if (!done) {
                proc.destroyForcibly();
                hops.add("(Traceroute stopped at 15s safety timeout)");
            }
            return new TracerouteResult(host, boundedHops, hops, Instant.now(), null);
        } catch (Exception ex) {
            return new TracerouteResult(host, boundedHops, hops, Instant.now(),
                    "Traceroute unavailable on this runtime: " + ex.getMessage());
        }
    }

    public record TracerouteResult(String host, int maxHops, List<String> lines, Instant executedAt, String warning) {}
}

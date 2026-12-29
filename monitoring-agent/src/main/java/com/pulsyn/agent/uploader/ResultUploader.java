package com.pulsyn.agent.uploader;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pulsyn.agent.config.AgentConfig;
import com.pulsyn.agent.probe.AgentProbeEvent;
import com.pulsyn.agent.probe.AgentTarget;

import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;

public class ResultUploader {

    private final AgentConfig config;
    private final ObjectMapper mapper;
    private final HttpClient httpClient;
    private final String hostname;
    private final String osInfo;

    public ResultUploader(AgentConfig config, ObjectMapper mapper) {
        this.config = config;
        this.mapper = mapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        this.hostname = resolveHostname();
        this.osInfo = System.getProperty("os.name") + " " + System.getProperty("os.version") + " (" + System.getProperty("os.arch") + ")";
    }

    public List<AgentTarget> fetchTargets() throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(config.backendUrl() + "/api/agent/targets"))
                .timeout(Duration.ofSeconds(15))
                .header("X-Agent-Key", config.agentKey())
                .header("Accept", "application/json")
                .GET()
                .build();
        HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() != 200) {
            throw new IllegalStateException("Failed fetching targets: HTTP " + resp.statusCode());
        }
        return mapper.readValue(resp.body(), new TypeReference<List<AgentTarget>>() {});
    }

    public boolean sendHeartbeat(int queuedCount, int activeThreads) {
        try {
            String json = mapper.writeValueAsString(Map.of(
                    "hostname", hostname,
                    "osInfo", osInfo,
                    "agentVersion", config.agentVersion(),
                    "queuedEventsCount", queuedCount,
                    "activeThreads", activeThreads
            ));
            HttpRequest req = HttpRequest.newBuilder(URI.create(config.backendUrl() + "/api/agents/heartbeat"))
                    .timeout(Duration.ofSeconds(10))
                    .header("X-Agent-Key", config.agentKey())
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json))
                    .build();
            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            return resp.statusCode() >= 200 && resp.statusCode() < 300;
        } catch (Exception ex) {
            System.err.println("[Pulsyn Agent] Heartbeat failed: " + ex.getMessage());
            return false;
        }
    }

    public boolean uploadBatch(List<AgentProbeEvent> events) {
        if (events.isEmpty()) return true;
        try {
            String json = mapper.writeValueAsString(Map.of("results", events));
            HttpRequest req = HttpRequest.newBuilder(URI.create(config.backendUrl() + "/api/agent/probe-results"))
                    .timeout(Duration.ofSeconds(20))
                    .header("X-Agent-Key", config.agentKey())
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json))
                    .build();
            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                System.out.println("[Pulsyn Agent] Uploaded batch of " + events.size() + " event(s): " + resp.body());
                return true;
            }
            System.err.println("[Pulsyn Agent] Batch upload rejected (HTTP " + resp.statusCode() + "): " + resp.body());
            // Keep events on 5xx / 429; drop on permanent 400 payload error only if desired
            return false;
        } catch (Exception ex) {
            System.err.println("[Pulsyn Agent] Backend unreachable during upload; buffering locally: " + ex.getMessage());
            return false;
        }
    }

    private String resolveHostname() {
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (Exception ex) {
            return "unknown-host";
        }
    }
}

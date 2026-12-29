package com.pulsyn.agent.config;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

public record AgentConfig(
        String backendUrl,
        String agentKey,
        String agentVersion,
        int corePoolSize,
        int maxPoolSize,
        int poolQueueCapacity,
        int pollIntervalSeconds,
        int targetRefreshSeconds,
        int heartbeatIntervalSeconds,
        int uploadIntervalSeconds,
        int uploadBatchSize,
        Path queueDir,
        int maxQueuedRecords
) {
    public static AgentConfig load(String[] args) throws IOException {
        Properties props = new Properties();
        Path configPath = args.length > 0 ? Path.of(args[0]) : Path.of("agent.properties");
        if (Files.exists(configPath)) {
            try (InputStream in = Files.newInputStream(configPath)) {
                props.load(in);
            }
        }

        String url = envOrProp("PULSYN_BACKEND_URL", props, "backend.url", "http://localhost:8080");
        if (url.endsWith("/")) url = url.substring(0, url.length() - 1);
        String key = envOrProp("PULSYN_AGENT_KEY", props, "agent.key", "");
        if (key.isBlank()) {
            throw new IllegalArgumentException(
                    "Missing Pulsyn Agent API key. Set PULSYN_AGENT_KEY or 'agent.key' in agent.properties."
            );
        }

        return new AgentConfig(
                url,
                key.trim(),
                envOrProp("PULSYN_AGENT_VERSION", props, "agent.version", "1.0.0"),
                intVal("PULSYN_POOL_CORE", props, "pool.core", 2),
                intVal("PULSYN_POOL_MAX", props, "pool.max", 8),
                intVal("PULSYN_POOL_QUEUE", props, "pool.queue.capacity", 100),
                intVal("PULSYN_POLL_SECONDS", props, "poll.interval.seconds", 15),
                intVal("PULSYN_TARGET_REFRESH_SECONDS", props, "target.refresh.seconds", 60),
                intVal("PULSYN_HEARTBEAT_SECONDS", props, "heartbeat.interval.seconds", 30),
                intVal("PULSYN_UPLOAD_SECONDS", props, "upload.interval.seconds", 10),
                intVal("PULSYN_UPLOAD_BATCH", props, "upload.batch.size", 50),
                Path.of(envOrProp("PULSYN_AGENT_QUEUE_DIR", props, "queue.dir", "./agent-data/queue")),
                intVal("PULSYN_QUEUE_MAX_RECORDS", props, "queue.max.records", 20000)
        );
    }

    private static String envOrProp(String env, Properties props, String key, String fallback) {
        String e = System.getenv(env);
        if (e != null && !e.isBlank()) return e.trim();
        String p = props.getProperty(key);
        return (p != null && !p.isBlank()) ? p.trim() : fallback;
    }

    private static int intVal(String env, Properties props, String key, int fallback) {
        try {
            return Integer.parseInt(envOrProp(env, props, key, String.valueOf(fallback)));
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }
}

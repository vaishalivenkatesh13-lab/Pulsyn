package com.pulsyn.agent.queue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pulsyn.agent.probe.AgentProbeEvent;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;

/**
 * Durable append-only NDJSON local queue that survives restarts and backend outages.
 * Preserves original eventId and measuredAt timestamps for idempotent replay.
 */
public class PersistentLocalQueue {

    private final Path queueFile;
    private final int maxRecords;
    private final ObjectMapper mapper;
    private final Object lock = new Object();
    private int cachedCount = 0;

    public PersistentLocalQueue(Path queueDir, int maxRecords, ObjectMapper mapper) throws IOException {
        Files.createDirectories(queueDir);
        this.queueFile = queueDir.resolve("pending-events.ndjson");
        this.maxRecords = Math.max(100, maxRecords);
        this.mapper = mapper;
        if (Files.exists(queueFile)) {
            try (var lines = Files.lines(queueFile, StandardCharsets.UTF_8)) {
                this.cachedCount = (int) lines.filter(l -> !l.isBlank()).count();
            }
        }
    }

    public void enqueue(AgentProbeEvent event) throws IOException {
        String json = mapper.writeValueAsString(event) + System.lineSeparator();
        synchronized (lock) {
            if (cachedCount >= maxRecords) {
                dropOldestLocked(Math.max(1, maxRecords / 10));
            }
            Files.writeString(queueFile, json, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            cachedCount++;
        }
    }

    public List<AgentProbeEvent> peekBatch(int maxBatch) throws IOException {
        synchronized (lock) {
            if (!Files.exists(queueFile)) return List.of();
            List<String> lines = Files.readAllLines(queueFile, StandardCharsets.UTF_8);
            List<AgentProbeEvent> batch = new ArrayList<>();
            for (String line : lines) {
                if (line.isBlank()) continue;
                try {
                    batch.add(mapper.readValue(line, AgentProbeEvent.class));
                } catch (Exception ignored) {
                    // skip corrupted line gracefully
                }
                if (batch.size() >= maxBatch) break;
            }
            return batch;
        }
    }

    public void removeFirst(int count) throws IOException {
        if (count <= 0) return;
        synchronized (lock) {
            if (!Files.exists(queueFile)) return;
            List<String> lines = Files.readAllLines(queueFile, StandardCharsets.UTF_8);
            List<String> nonEmpty = lines.stream().filter(l -> !l.isBlank()).toList();
            int skip = Math.min(count, nonEmpty.size());
            List<String> remaining = nonEmpty.subList(skip, nonEmpty.size());
            Path tmp = queueFile.resolveSibling("pending-events.tmp");
            if (remaining.isEmpty()) {
                Files.deleteIfExists(queueFile);
                cachedCount = 0;
            } else {
                Files.write(tmp, remaining, StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
                try {
                    Files.move(tmp, queueFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException | AccessDeniedException ex) {
                    Files.move(tmp, queueFile, StandardCopyOption.REPLACE_EXISTING);
                }
                cachedCount = remaining.size();
            }
        }
    }

    public int size() {
        synchronized (lock) {
            return cachedCount;
        }
    }

    private void dropOldestLocked(int toDrop) throws IOException {
        List<String> lines = Files.readAllLines(queueFile, StandardCharsets.UTF_8)
                .stream().filter(l -> !l.isBlank()).toList();
        int skip = Math.min(toDrop, lines.size());
        List<String> keep = lines.subList(skip, lines.size());
        Files.write(queueFile, keep, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
        cachedCount = keep.size();
    }
}

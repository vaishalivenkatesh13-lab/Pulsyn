package com.pulsyn.agent.scheduler;

import com.pulsyn.agent.config.AgentConfig;
import com.pulsyn.agent.probe.AgentProbeEvent;
import com.pulsyn.agent.probe.AgentProbeExecutor;
import com.pulsyn.agent.probe.AgentTarget;
import com.pulsyn.agent.queue.PersistentLocalQueue;
import com.pulsyn.agent.uploader.ResultUploader;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

public class AgentScheduler {

    private final AgentConfig config;
    private final AgentProbeExecutor probeExecutor;
    private final PersistentLocalQueue queue;
    private final ResultUploader uploader;

    private final ThreadPoolExecutor workerPool;
    private final ScheduledExecutorService scheduler;
    private final CopyOnWriteArrayList<AgentTarget> targets = new CopyOnWriteArrayList<>();
    private final Map<Long, Instant> lastRunMap = new ConcurrentHashMap<>();
    private final Set<Long> inFlight = ConcurrentHashMap.newKeySet();

    public AgentScheduler(AgentConfig config,
                          AgentProbeExecutor probeExecutor,
                          PersistentLocalQueue queue,
                          ResultUploader uploader) {
        this.config = config;
        this.probeExecutor = probeExecutor;
        this.queue = queue;
        this.uploader = uploader;

        AtomicInteger idx = new AtomicInteger(1);
        this.workerPool = new ThreadPoolExecutor(
                Math.max(1, config.corePoolSize()),
                Math.max(2, config.maxPoolSize()),
                60, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(Math.max(20, config.poolQueueCapacity())),
                r -> {
                    Thread t = new Thread(r, "pulsyn-agent-probe-" + idx.getAndIncrement());
                    t.setDaemon(true);
                    return t;
                },
                (r, ex) -> System.err.println("[Pulsyn Agent] Worker pool saturated; probe skipped (backpressure).")
        );
        this.scheduler = Executors.newScheduledThreadPool(3, r -> {
            Thread t = new Thread(r, "pulsyn-agent-sched");
            t.setDaemon(true);
            return t;
        });
    }

    public void start() {
        System.out.println("[Pulsyn Agent] Starting — backend=" + config.backendUrl() + ", queueDir=" + config.queueDir());
        refreshTargets();
        sendHeartbeat();

        scheduler.scheduleWithFixedDelay(this::refreshTargets, config.targetRefreshSeconds(), config.targetRefreshSeconds(), TimeUnit.SECONDS);
        scheduler.scheduleWithFixedDelay(this::sendHeartbeat, config.heartbeatIntervalSeconds(), config.heartbeatIntervalSeconds(), TimeUnit.SECONDS);
        scheduler.scheduleWithFixedDelay(this::dispatchProbes, 3, Math.max(5, config.pollIntervalSeconds()), TimeUnit.SECONDS);
        scheduler.scheduleWithFixedDelay(this::flushQueue, 5, Math.max(5, config.uploadIntervalSeconds()), TimeUnit.SECONDS);
    }

    public void shutdown() {
        System.out.println("[Pulsyn Agent] Shutting down gracefully...");
        scheduler.shutdown();
        workerPool.shutdown();
        try {
            if (!scheduler.awaitTermination(10, TimeUnit.SECONDS)) scheduler.shutdownNow();
            if (!workerPool.awaitTermination(10, TimeUnit.SECONDS)) workerPool.shutdownNow();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            scheduler.shutdownNow();
            workerPool.shutdownNow();
        }
        System.out.println("[Pulsyn Agent] Shutdown complete. Buffered events retained on disk: " + queue.size());
    }

    private void refreshTargets() {
        try {
            List<AgentTarget> fetched = uploader.fetchTargets();
            targets.clear();
            targets.addAll(fetched.stream().filter(AgentTarget::enabled).toList());
            System.out.println("[Pulsyn Agent] Synced " + targets.size() + " authorised target(s).");
        } catch (Exception ex) {
            System.err.println("[Pulsyn Agent] Target sync failed (retaining cached " + targets.size() + " target(s)): " + ex.getMessage());
        }
    }

    private void sendHeartbeat() {
        uploader.sendHeartbeat(queue.size(), workerPool.getActiveCount());
    }

    private void dispatchProbes() {
        Instant now = Instant.now();
        for (AgentTarget t : targets) {
            Instant last = lastRunMap.get(t.id());
            if (last != null && Duration.between(last, now).getSeconds() < Math.max(10, t.intervalSeconds())) {
                continue;
            }
            if (!inFlight.add(t.id())) continue; // prevent duplicate concurrent execution

            try {
                CompletableFuture
                        .supplyAsync(() -> probeExecutor.execute(t), workerPool)
                        .orTimeout(Math.max(10000L, t.timeoutMs() + 4000L), TimeUnit.MILLISECONDS)
                        .whenComplete((event, err) -> {
                            try {
                                lastRunMap.put(t.id(), Instant.now());
                                if (err != null) {
                                    System.err.println("[Pulsyn Agent] Probe error for target " + t.id() + ": " + err.getMessage());
                                } else if (event != null) {
                                    queue.enqueue(event);
                                    System.out.println("[Pulsyn Agent] Measured " + t.targetType() + " " + t.host()
                                            + " -> " + event.status() + (event.latencyMs() != null ? " (" + event.latencyMs() + " ms)" : ""));
                                }
                            } catch (Exception qEx) {
                                System.err.println("[Pulsyn Agent] Failed to persist event locally: " + qEx.getMessage());
                            } finally {
                                inFlight.remove(t.id());
                            }
                        });
            } catch (RejectedExecutionException rej) {
                inFlight.remove(t.id());
            }
        }
    }

    private void flushQueue() {
        try {
            int maxLoops = 5;
            while (queue.size() > 0 && maxLoops-- > 0) {
                List<AgentProbeEvent> batch = queue.peekBatch(config.uploadBatchSize());
                if (batch.isEmpty()) break;
                boolean uploaded = uploader.uploadBatch(batch);
                if (!uploaded) break; // retain on disk until backend reconnects
                queue.removeFirst(batch.size());
            }
        } catch (Exception ex) {
            System.err.println("[Pulsyn Agent] Queue flush error: " + ex.getMessage());
        }
    }
}

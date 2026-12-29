package com.pulsyn.monitoring;

import com.pulsyn.config.PulsynProperties;
import com.pulsyn.incident.IncidentEngine;
import com.pulsyn.model.MonitoringAgent;
import com.pulsyn.model.NetworkTarget;
import com.pulsyn.model.Organisation;
import com.pulsyn.networking.NetworkProbeRunner;
import com.pulsyn.networking.ProbeMeasurement;
import com.pulsyn.repository.AgentRepository;
import com.pulsyn.repository.OrganisationRepository;
import com.pulsyn.repository.TargetRepository;
import com.pulsyn.service.LiveEventWebSocketHandler;
import com.pulsyn.service.ProbeIngestionService;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.*;

/**
 * Coordinates cloud-side probe checks and agent heartbeat timeout detection
 * using bounded ThreadPoolExecutor and ScheduledExecutorService.
 * Prevents duplicate scheduling using an in-flight target set.
 */
@Service
public class MonitoringCoordinator {

    private static final Logger log = LoggerFactory.getLogger(MonitoringCoordinator.class);

    private final TargetRepository targetRepo;
    private final AgentRepository agentRepo;
    private final OrganisationRepository orgRepo;
    private final NetworkProbeRunner probeRunner;
    private final ProbeIngestionService ingestionService;
    private final IncidentEngine incidentEngine;
    private final LiveEventWebSocketHandler liveEvents;
    private final PulsynProperties properties;
    private final ThreadPoolExecutor probeExecutor;
    private final ScheduledExecutorService scheduler;

    private final Set<Long> inFlightTargets = ConcurrentHashMap.newKeySet();

    public MonitoringCoordinator(TargetRepository targetRepo,
                                 AgentRepository agentRepo,
                                 OrganisationRepository orgRepo,
                                 NetworkProbeRunner probeRunner,
                                 ProbeIngestionService ingestionService,
                                 IncidentEngine incidentEngine,
                                 LiveEventWebSocketHandler liveEvents,
                                 PulsynProperties properties,
                                 @Qualifier("probeExecutor") ThreadPoolExecutor probeExecutor,
                                 @Qualifier("monitoringScheduler") ScheduledExecutorService scheduler) {
        this.targetRepo = targetRepo;
        this.agentRepo = agentRepo;
        this.orgRepo = orgRepo;
        this.probeRunner = probeRunner;
        this.ingestionService = ingestionService;
        this.incidentEngine = incidentEngine;
        this.liveEvents = liveEvents;
        this.properties = properties;
        this.probeExecutor = probeExecutor;
        this.scheduler = scheduler;
    }

    @PostConstruct
    public void start() {
        var mon = properties.getMonitoring();
        if (mon.isCloudSchedulerEnabled()) {
            scheduler.scheduleWithFixedDelay(this::dispatchDueCloudTargets, 10, Math.max(10, mon.getCloudPollIntervalSeconds()), TimeUnit.SECONDS);
            log.info("Pulsyn cloud probe scheduler active (interval={}s, pool={}-{}, queue={})",
                    mon.getCloudPollIntervalSeconds(), probeExecutor.getCorePoolSize(), probeExecutor.getMaximumPoolSize(),
                    probeExecutor.getQueue().remainingCapacity() + probeExecutor.getQueue().size());
        }
        scheduler.scheduleWithFixedDelay(this::checkOfflineAgents, 20, Math.max(15, mon.getAgentMonitorIntervalSeconds()), TimeUnit.SECONDS);
    }

    public void dispatchDueCloudTargets() {
        try {
            List<NetworkTarget> cloudTargets = targetRepo.findEnabledCloudTargets();
            Instant now = Instant.now();
            for (NetworkTarget target : cloudTargets) {
                boolean due = target.lastCheckedAt() == null
                        || Duration.between(target.lastCheckedAt(), now).getSeconds() >= target.intervalSeconds();
                if (!due) continue;
                if (!inFlightTargets.add(target.id())) continue; // prevent duplicate concurrent scheduling

                try {
                    CompletableFuture
                            .supplyAsync(() -> probeRunner.execute(target), probeExecutor)
                            .orTimeout(Math.max(10000L, target.timeoutMs() + 5000L), TimeUnit.MILLISECONDS)
                            .whenComplete((measurement, error) -> {
                                try {
                                    if (error != null) {
                                        log.warn("Cloud probe task error for target {}: {}", target.id(), error.getMessage());
                                    } else if (measurement != null) {
                                        ingestionService.ingestCloudMeasurement(target, measurement, "CLOUD");
                                    }
                                } catch (Exception ex) {
                                    log.error("Failed persisting cloud probe result for target {}", target.id(), ex);
                                } finally {
                                    inFlightTargets.remove(target.id());
                                }
                            });
                } catch (RejectedExecutionException rej) {
                    inFlightTargets.remove(target.id());
                    log.warn("Cloud probe pool saturated; skipping target {}", target.id());
                }
            }
        } catch (Exception ex) {
            log.error("Error in cloud monitoring cycle", ex);
        }
    }

    public ProbeMeasurement executeSingleNow(NetworkTarget target) throws Exception {
        Future<ProbeMeasurement> future = probeExecutor.submit(() -> probeRunner.execute(target));
        try {
            return future.get(Math.max(10000L, target.timeoutMs() + 5000L), TimeUnit.MILLISECONDS);
        } catch (TimeoutException te) {
            future.cancel(true);
            return new ProbeMeasurement(target.targetType(), "TIMEOUT", false, null, null, null, null,
                    new java.math.BigDecimal("100.00"), null, "EXECUTION_TIMEOUT", "Probe future timed out.", Instant.now());
        }
    }

    public void checkOfflineAgents() {
        try {
            Instant now = Instant.now();
            Map<Long, Integer> orgThresholds = new ConcurrentHashMap<>();
            for (Organisation org : orgRepo.findAll()) {
                orgThresholds.put(org.id(), org.agentOfflineSeconds());
            }
            for (MonitoringAgent agent : agentRepo.findAll()) {
                if (!"ONLINE".equalsIgnoreCase(agent.status()) || agent.lastHeartbeatAt() == null) continue;
                int threshold = orgThresholds.getOrDefault(agent.organisationId(), 90);
                long silentSec = Duration.between(agent.lastHeartbeatAt(), now).getSeconds();
                if (silentSec > threshold) {
                    agentRepo.updateStatus(agent.id(), "OFFLINE");
                    incidentEngine.handleAgentOffline(
                            agent.organisationId(), agent.id(), agent.locationId(),
                            agent.name(), agent.locationName(), silentSec, threshold, now
                    );
                    liveEvents.publish(agent.organisationId(), "AGENT_STATUS", Map.of(
                            "agentId", agent.id(),
                            "agentName", agent.name(),
                            "locationId", agent.locationId(),
                            "status", "OFFLINE",
                            "silentSeconds", silentSec
                    ));
                }
            }
        } catch (Exception ex) {
            log.error("Error checking agent heartbeats", ex);
        }
    }
}

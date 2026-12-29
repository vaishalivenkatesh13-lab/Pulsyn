package com.pulsyn.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.pulsyn.agent.config.AgentConfig;
import com.pulsyn.agent.probe.AgentProbeExecutor;
import com.pulsyn.agent.queue.PersistentLocalQueue;
import com.pulsyn.agent.scheduler.AgentScheduler;
import com.pulsyn.agent.uploader.ResultUploader;

import java.util.concurrent.CountDownLatch;

public class PulsynAgentApplication {

    public static void main(String[] args) throws Exception {
        AgentConfig config = AgentConfig.load(args);
        ObjectMapper mapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

        PersistentLocalQueue queue = new PersistentLocalQueue(config.queueDir(), config.maxQueuedRecords(), mapper);
        AgentProbeExecutor probeExecutor = new AgentProbeExecutor();
        ResultUploader uploader = new ResultUploader(config, mapper);
        AgentScheduler scheduler = new AgentScheduler(config, probeExecutor, queue, uploader);

        CountDownLatch shutdownLatch = new CountDownLatch(1);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            scheduler.shutdown();
            shutdownLatch.countDown();
        }, "pulsyn-agent-shutdown"));

        scheduler.start();
        shutdownLatch.await();
    }
}

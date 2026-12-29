package com.pulsyn.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

@Configuration
public class MonitoringExecutorConfig {

    private static final Logger log = LoggerFactory.getLogger(MonitoringExecutorConfig.class);

    @Bean(name = "probeExecutor", destroyMethod = "shutdown")
    public ThreadPoolExecutor probeExecutor(PulsynProperties properties) {
        var mon = properties.getMonitoring();
        AtomicInteger counter = new AtomicInteger(1);
        ThreadFactory factory = r -> {
            Thread t = new Thread(r, "pulsyn-probe-" + counter.getAndIncrement());
            t.setDaemon(true);
            return t;
        };
        RejectedExecutionHandler handler = (r, executor) ->
                log.warn("Probe execution rejected due to bounded queue saturation (active={}, queued={})",
                        executor.getActiveCount(), executor.getQueue().size());

        return new ThreadPoolExecutor(
                Math.max(2, mon.getCorePoolSize()),
                Math.max(4, mon.getMaxPoolSize()),
                mon.getKeepAliveSeconds(),
                TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(Math.max(20, mon.getQueueCapacity())),
                factory,
                handler
        );
    }

    @Bean(name = "monitoringScheduler", destroyMethod = "shutdown")
    public ScheduledExecutorService monitoringScheduler() {
        AtomicInteger counter = new AtomicInteger(1);
        return Executors.newScheduledThreadPool(2, r -> {
            Thread t = new Thread(r, "pulsyn-sched-" + counter.getAndIncrement());
            t.setDaemon(true);
            return t;
        });
    }
}

package com.pulsyn.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConfigurationProperties(prefix = "pulsyn")
public class PulsynProperties {

    private final Brand brand = new Brand();
    private final Security security = new Security();
    private final Monitoring monitoring = new Monitoring();

    public Brand getBrand() { return brand; }
    public Security getSecurity() { return security; }
    public Monitoring getMonitoring() { return monitoring; }

    public static class Brand {
        private String name = "Pulsyn";
        private String tagline = "Every connection has a pulse.";
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getTagline() { return tagline; }
        public void setTagline(String tagline) { this.tagline = tagline; }
    }

    public static class Security {
        private String jwtSecret;
        private long jwtExpirationMinutes = 720;
        private String corsAllowedOrigins = "http://localhost:3000,http://localhost:5500,http://127.0.0.1:5500";
        private boolean allowPrivateTargets = false;
        private int rateLimitPerMinute = 120;

        public String getJwtSecret() { return jwtSecret; }
        public void setJwtSecret(String jwtSecret) { this.jwtSecret = jwtSecret; }
        public long getJwtExpirationMinutes() { return jwtExpirationMinutes; }
        public void setJwtExpirationMinutes(long jwtExpirationMinutes) { this.jwtExpirationMinutes = jwtExpirationMinutes; }
        public String getCorsAllowedOrigins() { return corsAllowedOrigins; }
        public void setCorsAllowedOrigins(String corsAllowedOrigins) { this.corsAllowedOrigins = corsAllowedOrigins; }
        public boolean isAllowPrivateTargets() { return allowPrivateTargets; }
        public void setAllowPrivateTargets(boolean allowPrivateTargets) { this.allowPrivateTargets = allowPrivateTargets; }
        public int getRateLimitPerMinute() { return rateLimitPerMinute; }
        public void setRateLimitPerMinute(int rateLimitPerMinute) { this.rateLimitPerMinute = rateLimitPerMinute; }
    }

    public static class Monitoring {
        private int corePoolSize = 4;
        private int maxPoolSize = 16;
        private int queueCapacity = 200;
        private int keepAliveSeconds = 60;
        private boolean cloudSchedulerEnabled = true;
        private int cloudPollIntervalSeconds = 15;
        private int agentMonitorIntervalSeconds = 30;
        private int lateArrivalThresholdSeconds = 120;

        public int getCorePoolSize() { return corePoolSize; }
        public void setCorePoolSize(int corePoolSize) { this.corePoolSize = corePoolSize; }
        public int getMaxPoolSize() { return maxPoolSize; }
        public void setMaxPoolSize(int maxPoolSize) { this.maxPoolSize = maxPoolSize; }
        public int getQueueCapacity() { return queueCapacity; }
        public void setQueueCapacity(int queueCapacity) { this.queueCapacity = queueCapacity; }
        public int getKeepAliveSeconds() { return keepAliveSeconds; }
        public void setKeepAliveSeconds(int keepAliveSeconds) { this.keepAliveSeconds = keepAliveSeconds; }
        public boolean isCloudSchedulerEnabled() { return cloudSchedulerEnabled; }
        public void setCloudSchedulerEnabled(boolean cloudSchedulerEnabled) { this.cloudSchedulerEnabled = cloudSchedulerEnabled; }
        public int getCloudPollIntervalSeconds() { return cloudPollIntervalSeconds; }
        public void setCloudPollIntervalSeconds(int cloudPollIntervalSeconds) { this.cloudPollIntervalSeconds = cloudPollIntervalSeconds; }
        public int getAgentMonitorIntervalSeconds() { return agentMonitorIntervalSeconds; }
        public void setAgentMonitorIntervalSeconds(int agentMonitorIntervalSeconds) { this.agentMonitorIntervalSeconds = agentMonitorIntervalSeconds; }
        public int getLateArrivalThresholdSeconds() { return lateArrivalThresholdSeconds; }
        public void setLateArrivalThresholdSeconds(int lateArrivalThresholdSeconds) { this.lateArrivalThresholdSeconds = lateArrivalThresholdSeconds; }
    }
}

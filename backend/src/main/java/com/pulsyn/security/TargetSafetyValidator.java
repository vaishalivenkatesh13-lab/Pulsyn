package com.pulsyn.security;

import com.pulsyn.config.PulsynProperties;
import com.pulsyn.exception.ApiException;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Protects against SSRF and unauthorised probing.
 * Cloud-executed probes strictly block loopback, link-local, RFC1918 private,
 * multicast, and cloud metadata addresses unless explicitly allowed in dev.
 * Local agent targets may monitor authorised LAN addresses (e.g. gateway IP)
 * while still blocking cloud metadata endpoints.
 */
@Component
public class TargetSafetyValidator {

    private static final Pattern HOST_PATTERN = Pattern.compile("^[A-Za-z0-9._:-]{1,255}$");

    private static final Set<String> BLOCKED_HOSTNAMES = Set.of(
            "metadata.google.internal",
            "metadata.goog",
            "169.254.169.254",
            "169.254.170.2",
            "fd00:ec2::254"
    );

    private final PulsynProperties properties;

    public TargetSafetyValidator(PulsynProperties properties) {
        this.properties = properties;
    }

    public void validateTarget(String host, Integer port, String targetType, String executionMode, String urlPath) {
        if (host == null || host.isBlank()) {
            throw ApiException.badRequest("INVALID_TARGET_HOST", "Target host is required.");
        }
        String cleanHost = host.trim().toLowerCase(Locale.ROOT);
        // Reject scheme prefixes or embedded credentials inside host
        if (cleanHost.contains("://") || cleanHost.contains("@") || cleanHost.contains("/") || cleanHost.contains("?") || cleanHost.contains("#")) {
            throw ApiException.badRequest("INVALID_TARGET_HOST", "Host must be a bare hostname or IP address without scheme, path, or credentials.");
        }
        if (!HOST_PATTERN.matcher(cleanHost).matches()) {
            throw ApiException.badRequest("INVALID_TARGET_HOST", "Host contains disallowed characters.");
        }
        if (BLOCKED_HOSTNAMES.contains(cleanHost)) {
            throw ApiException.forbidden("SSRF_BLOCKED", "Cloud metadata endpoints are strictly forbidden.");
        }

        if (port != null && (port < 1 || port > 65535)) {
            throw ApiException.badRequest("INVALID_PORT", "Port must be between 1 and 65535.");
        }
        if ("TCP".equals(targetType) && port == null) {
            throw ApiException.badRequest("PORT_REQUIRED", "A TCP target requires a port number (1-65535).");
        }
        if (urlPath != null && !urlPath.isBlank()) {
            String trimmed = urlPath.trim();
            if (!trimmed.startsWith("/") || trimmed.contains("://")) {
                throw ApiException.badRequest("INVALID_URL_PATH", "urlPath must be a relative path starting with '/'.");
            }
        }

        boolean isCloud = !"AGENT".equalsIgnoreCase(executionMode);
        if (isCloud && !properties.getSecurity().isAllowPrivateTargets()) {
            enforcePublicHostOnly(cleanHost);
        }
    }

    public void enforcePublicHostOnly(String cleanHost) {
        if (cleanHost.equals("localhost") || cleanHost.endsWith(".localhost") || cleanHost.endsWith(".internal") || cleanHost.endsWith(".local")) {
            throw ApiException.forbidden("SSRF_BLOCKED", "Private or internal hostnames cannot be monitored in CLOUD mode. Assign an on-premise Monitoring Agent instead.");
        }
        try {
            InetAddress[] addresses = InetAddress.getAllByName(cleanHost);
            for (InetAddress addr : addresses) {
                if (isUnsafeForCloud(addr)) {
                    throw ApiException.forbidden(
                            "SSRF_BLOCKED",
                            "Address " + addr.getHostAddress() + " is private, loopback, link-local, or reserved and cannot be probed from the cloud backend. Use an on-premise Monitoring Agent."
                    );
                }
            }
        } catch (UnknownHostException ignored) {
            // Allow currently-unresolvable public domain names so DNS outages can still be monitored!
            // Re-checked at probe execution time before opening sockets.
        }
    }

    public boolean isUnsafeForCloud(InetAddress addr) {
        if (addr == null) return true;
        if (addr.isAnyLocalAddress()
                || addr.isLoopbackAddress()
                || addr.isLinkLocalAddress()
                || addr.isSiteLocalAddress()
                || addr.isMulticastAddress()) {
            return true;
        }
        byte[] raw = addr.getAddress();
        if (raw.length == 4) {
            int b0 = raw[0] & 0xFF;
            int b1 = raw[1] & 0xFF;
            // 0.0.0.0/8, 100.64.0.0/10 (CGNAT), 169.254.0.0/16 (link-local/metadata), 192.0.0.0/24
            if (b0 == 0) return true;
            if (b0 == 100 && b1 >= 64 && b1 <= 127) return true;
            if (b0 == 169 && b1 == 254) return true;
            if (b0 == 192 && b1 == 0) return true;
        }
        return false;
    }

    public boolean allowPrivateForCloud() {
        return properties.getSecurity().isAllowPrivateTargets();
    }
}

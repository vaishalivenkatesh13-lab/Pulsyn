package com.pulsyn.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

public final class ApiKeyUtil {

    private static final SecureRandom RANDOM = new SecureRandom();

    private ApiKeyUtil() {}

    public static String generateAgentKey() {
        byte[] prefixBytes = new byte[6];
        byte[] secretBytes = new byte[24];
        RANDOM.nextBytes(prefixBytes);
        RANDOM.nextBytes(secretBytes);
        String prefix = HexFormat.of().formatHex(prefixBytes);
        String secret = Base64.getUrlEncoder().withoutPadding().encodeToString(secretBytes);
        return "pls_" + prefix + "_" + secret;
    }

    public static String extractPrefix(String rawKey) {
        if (rawKey == null || !rawKey.startsWith("pls_")) {
            return null;
        }
        int second = rawKey.indexOf('_', 4);
        if (second <= 4) {
            return null;
        }
        return rawKey.substring(0, second);
    }

    public static String sha256Hex(String value) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    public static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) return false;
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }
}

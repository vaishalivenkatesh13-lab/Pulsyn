package com.pulsyn.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pulsyn.security.JwtService;
import com.pulsyn.security.UserPrincipal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class LiveEventWebSocketHandler extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(LiveEventWebSocketHandler.class);

    private final JwtService jwtService;
    private final ObjectMapper objectMapper;
    private final Map<Long, Set<WebSocketSession>> sessionsByOrg = new ConcurrentHashMap<>();

    public LiveEventWebSocketHandler(JwtService jwtService, ObjectMapper objectMapper) {
        this.jwtService = jwtService;
        this.objectMapper = objectMapper;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        String token = UriComponentsBuilder.fromUri(session.getUri()).build().getQueryParams().getFirst("token");
        if (token == null || token.isBlank()) {
            session.close(CloseStatus.POLICY_VIOLATION.withReason("Missing authentication token"));
            return;
        }
        try {
            UserPrincipal user = jwtService.parseToken(token);
            session.getAttributes().put("orgId", user.organisationId());
            session.getAttributes().put("userId", user.userId());
            sessionsByOrg.computeIfAbsent(user.organisationId(), k -> ConcurrentHashMap.newKeySet()).add(session);
            sendToSession(session, Map.of(
                    "type", "CONNECTED",
                    "timestamp", Instant.now().toString(),
                    "message", "Connected to Pulsyn real-time telemetry stream"
            ));
        } catch (Exception ex) {
            session.close(CloseStatus.POLICY_VIOLATION.withReason("Invalid authentication token"));
        }
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        if ("PING".equalsIgnoreCase(message.getPayload().trim())) {
            sendToSession(session, Map.of("type", "PONG", "timestamp", Instant.now().toString()));
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        removeSession(session);
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        removeSession(session);
    }

    public void publish(Long organisationId, String eventType, Object payload) {
        Set<WebSocketSession> sessions = sessionsByOrg.get(organisationId);
        if (sessions == null || sessions.isEmpty()) return;

        Map<String, Object> envelope = Map.of(
                "type", eventType,
                "timestamp", Instant.now().toString(),
                "data", payload
        );
        String json;
        try {
            json = objectMapper.writeValueAsString(envelope);
        } catch (Exception e) {
            log.warn("Failed to serialize WebSocket event {}: {}", eventType, e.getMessage());
            return;
        }
        TextMessage msg = new TextMessage(json);
        for (WebSocketSession s : sessions) {
            if (!s.isOpen()) {
                sessions.remove(s);
                continue;
            }
            try {
                synchronized (s) {
                    s.sendMessage(msg);
                }
            } catch (IOException ex) {
                sessions.remove(s);
            }
        }
    }

    private void sendToSession(WebSocketSession session, Object payload) {
        try {
            String json = objectMapper.writeValueAsString(payload);
            synchronized (session) {
                if (session.isOpen()) {
                    session.sendMessage(new TextMessage(json));
                }
            }
        } catch (Exception ignored) {}
    }

    private void removeSession(WebSocketSession session) {
        Object orgId = session.getAttributes().get("orgId");
        if (orgId instanceof Long id) {
            Set<WebSocketSession> sessions = sessionsByOrg.get(id);
            if (sessions != null) {
                sessions.remove(session);
                if (sessions.isEmpty()) {
                    sessionsByOrg.remove(id);
                }
            }
        }
    }
}

package com.pulsyn.security;

import com.pulsyn.model.MonitoringAgent;
import com.pulsyn.repository.AgentRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

@Component
public class AgentAuthFilter extends OncePerRequestFilter {

    private final AgentRepository agentRepository;

    public AgentAuthFilter(AgentRepository agentRepository) {
        this.agentRepository = agentRepository;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        if (SecurityContextHolder.getContext().getAuthentication() == null) {
            String rawKey = request.getHeader("X-Agent-Key");
            if (rawKey != null && !rawKey.isBlank()) {
                String prefix = ApiKeyUtil.extractPrefix(rawKey.trim());
                if (prefix != null) {
                    Optional<MonitoringAgent> found = agentRepository.findByKeyPrefix(prefix);
                    if (found.isPresent()) {
                        MonitoringAgent agent = found.get();
                        String computedHash = ApiKeyUtil.sha256Hex(rawKey.trim());
                        if (ApiKeyUtil.constantTimeEquals(computedHash, agent.apiKeyHash())) {
                            AgentPrincipal principal = new AgentPrincipal(
                                    agent.id(),
                                    agent.organisationId(),
                                    agent.locationId(),
                                    agent.agentUid(),
                                    agent.name()
                            );
                            var auth = new UsernamePasswordAuthenticationToken(
                                    principal,
                                    null,
                                    List.of(new SimpleGrantedAuthority("ROLE_AGENT"))
                            );
                            SecurityContextHolder.getContext().setAuthentication(auth);
                        }
                    }
                }
            }
        }
        filterChain.doFilter(request, response);
    }
}

package com.pulsyn.service;

import com.pulsyn.dto.AuthDtos;
import com.pulsyn.exception.ApiException;
import com.pulsyn.model.Organisation;
import com.pulsyn.model.UserAccount;
import com.pulsyn.repository.AuditLogRepository;
import com.pulsyn.repository.OrganisationRepository;
import com.pulsyn.repository.UserRepository;
import com.pulsyn.security.JwtService;
import com.pulsyn.security.UserPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;

@Service
public class AuthService {

    private final OrganisationRepository orgRepo;
    private final UserRepository userRepo;
    private final AuditLogRepository auditRepo;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(OrganisationRepository orgRepo,
                       UserRepository userRepo,
                       AuditLogRepository auditRepo,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService) {
        this.orgRepo = orgRepo;
        this.userRepo = userRepo;
        this.auditRepo = auditRepo;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @Transactional
    public AuthDtos.AuthResponse register(AuthDtos.RegisterRequest req, String ip) {
        String email = req.email().trim().toLowerCase(Locale.ROOT);
        if (userRepo.existsByEmail(email)) {
            throw ApiException.conflict("EMAIL_EXISTS", "An account with this email already exists.");
        }
        String timezone = (req.timezone() == null || req.timezone().isBlank()) ? "UTC" : req.timezone().trim();
        String slug = createUniqueSlug(req.organisationName());
        Long orgId = orgRepo.create(req.organisationName().trim(), slug, timezone);
        String passwordHash = passwordEncoder.encode(req.password());
        Long userId = userRepo.create(orgId, email, req.fullName().trim(), passwordHash, "ADMIN");
        Instant now = Instant.now();
        userRepo.updateLastLogin(userId, now);

        auditRepo.record(orgId, userId, "USER", email, "ORG_REGISTERED", "ORGANISATION", String.valueOf(orgId), ip, null);

        UserPrincipal principal = new UserPrincipal(userId, orgId, email, req.fullName().trim(), "ADMIN");
        String token = jwtService.generateToken(principal);
        return new AuthDtos.AuthResponse(
                token,
                "Bearer",
                jwtService.getExpirationSeconds(),
                new AuthDtos.UserInfo(userId, orgId, req.organisationName().trim(), slug, req.fullName().trim(), email, "ADMIN", timezone, now)
        );
    }

    public AuthDtos.AuthResponse login(AuthDtos.LoginRequest req, String ip) {
        String email = req.email().trim().toLowerCase(Locale.ROOT);
        UserAccount user = userRepo.findByEmail(email)
                .orElseThrow(() -> ApiException.unauthorized("Invalid email or password."));
        if (!user.active() || !passwordEncoder.matches(req.password(), user.passwordHash())) {
            throw ApiException.unauthorized("Invalid email or password.");
        }
        Organisation org = orgRepo.findById(user.organisationId())
                .orElseThrow(() -> ApiException.unauthorized("Organisation unavailable."));
        Instant now = Instant.now();
        userRepo.updateLastLogin(user.id(), now);

        auditRepo.record(org.id(), user.id(), "USER", user.email(), "USER_LOGIN", "USER", String.valueOf(user.id()), ip, null);

        UserPrincipal principal = new UserPrincipal(user.id(), org.id(), user.email(), user.fullName(), user.role());
        String token = jwtService.generateToken(principal);
        return new AuthDtos.AuthResponse(
                token,
                "Bearer",
                jwtService.getExpirationSeconds(),
                new AuthDtos.UserInfo(user.id(), org.id(), org.name(), org.slug(), user.fullName(), user.email(), user.role(), org.timezone(), now)
        );
    }

    public AuthDtos.UserInfo getProfile(UserPrincipal principal) {
        UserAccount user = userRepo.findByIdAndOrg(principal.userId(), principal.organisationId())
                .orElseThrow(() -> ApiException.notFound("User not found."));
        Organisation org = orgRepo.findById(principal.organisationId())
                .orElseThrow(() -> ApiException.notFound("Organisation not found."));
        return new AuthDtos.UserInfo(user.id(), org.id(), org.name(), org.slug(), user.fullName(), user.email(), user.role(), org.timezone(), user.lastLoginAt());
    }

    private String createUniqueSlug(String name) {
        String base = name.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        if (base.isBlank()) base = "organisation";
        if (base.length() > 70) base = base.substring(0, 70);
        String slug = base;
        int suffix = 1;
        while (orgRepo.existsBySlug(slug)) {
            slug = base + "-" + (++suffix);
        }
        return slug;
    }
}

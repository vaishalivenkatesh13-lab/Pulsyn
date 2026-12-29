package com.pulsyn.controller;

import com.pulsyn.dto.AuthDtos;
import com.pulsyn.security.SecurityUtils;
import com.pulsyn.service.AuthService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@Tag(name = "Authentication")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    public ResponseEntity<AuthDtos.AuthResponse> register(@Valid @RequestBody AuthDtos.RegisterRequest request,
                                                          HttpServletRequest servletReq) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(authService.register(request, clientIp(servletReq)));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthDtos.AuthResponse> login(@Valid @RequestBody AuthDtos.LoginRequest request,
                                                       HttpServletRequest servletReq) {
        return ResponseEntity.ok(authService.login(request, clientIp(servletReq)));
    }

    @GetMapping("/me")
    public AuthDtos.UserInfo me() {
        return authService.getProfile(SecurityUtils.currentUser());
    }

    private String clientIp(HttpServletRequest req) {
        String xf = req.getHeader("X-Forwarded-For");
        return (xf != null && !xf.isBlank()) ? xf.split(",")[0].trim() : req.getRemoteAddr();
    }
}

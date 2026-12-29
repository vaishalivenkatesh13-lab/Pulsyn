package com.pulsyn.controller;

import com.pulsyn.dto.IncidentDtos;
import com.pulsyn.security.SecurityUtils;
import com.pulsyn.service.DashboardService;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/dashboard")
@Tag(name = "Dashboard")
public class DashboardController {

    private final DashboardService dashboardService;

    public DashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping("/summary")
    public IncidentDtos.DashboardSummaryResponse summary() {
        return dashboardService.getSummary(SecurityUtils.currentUser().organisationId());
    }
}

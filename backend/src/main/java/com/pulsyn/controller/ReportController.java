package com.pulsyn.controller;

import com.pulsyn.dto.IncidentDtos;
import com.pulsyn.model.Incident;
import com.pulsyn.repository.IncidentRepository;
import com.pulsyn.security.SecurityUtils;
import com.pulsyn.service.ReportService;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/reports")
@Tag(name = "Reports")
public class ReportController {

    private final ReportService reportService;
    private final IncidentRepository incidentRepo;

    public ReportController(ReportService reportService, IncidentRepository incidentRepo) {
        this.reportService = reportService;
        this.incidentRepo = incidentRepo;
    }

    @GetMapping
    public List<Incident> listReportableIncidents(@RequestParam(defaultValue = "50") int limit) {
        int safe = Math.min(200, Math.max(1, limit));
        return incidentRepo.findFiltered(SecurityUtils.currentUser().organisationId(), null, null, null, null, safe, 0);
    }

    @GetMapping("/{id}")
    public IncidentDtos.IncidentReportResponse getReport(@PathVariable Long id) {
        return reportService.generateIncidentReport(SecurityUtils.currentUser().organisationId(), id);
    }
}

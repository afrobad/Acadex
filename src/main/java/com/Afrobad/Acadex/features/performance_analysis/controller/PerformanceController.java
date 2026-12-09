package com.Afrobad.Acadex.features.performance_analysis.controller;

import com.Afrobad.Acadex.features.performance_analysis.dto.PerformanceDtos.*;
import com.Afrobad.Acadex.features.performance_analysis.service.PerformanceService;
import com.Afrobad.Acadex.features.performance_analysis.service.StudentMessageService;

import lombok.RequiredArgsConstructor;

import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/faculty/performance")
@RequiredArgsConstructor
public class PerformanceController {

    private final PerformanceService performanceService;
    private final StudentMessageService messageService;

    /** All active batches in the selected term; courses/sections remain faculty-assignment filtered. */
    @GetMapping("/batches")
    public List<String> availableBatches(
            @RequestParam(defaultValue = "2026") String academicYear,
            @RequestParam(defaultValue = "Fall") String semester) {
        return performanceService.availableBatches(academicYear, semester);
    }

    @GetMapping("/dashboard/summary")
    public DashboardSummary dashboardSummary(
            @RequestParam(defaultValue = "2026") String academicYear,
            @RequestParam(defaultValue = "Fall") String semester) {
        return performanceService.dashboardSummary(academicYear, semester);
    }

    @GetMapping("/early-warnings")
    public List<EarlyWarningStudent> earlyWarnings(
            @RequestParam(defaultValue = "2026") String academicYear,
            @RequestParam(defaultValue = "Fall") String semester) {
        return performanceService.earlyWarnings(academicYear, semester);
    }

    /** All sections (course + batch + section) the signed-in faculty teaches, with overall results. */
    @GetMapping("/sections")
    public List<SectionOverview> mySections(
            @RequestParam(defaultValue = "2026") String academicYear,
            @RequestParam(defaultValue = "Fall") String semester) {
        return performanceService.mySections(academicYear, semester);
    }

    /** One section of one course: averages, risk distribution, top performers, ranking, students. */
    @GetMapping("/sections/detail")
    public SectionDetail sectionDetail(
            @RequestParam String batch,
            @RequestParam String courseCode,
            @RequestParam String section,
            @RequestParam(defaultValue = "2026") String academicYear,
            @RequestParam(defaultValue = "Fall") String semester) {
        return performanceService.sectionDetail(batch, courseCode, section, academicYear, semester);
    }

    /** One student across every course they are enrolled in this term. */
    @GetMapping("/students/{studentId}")
    public StudentPerformanceResponse studentProfile(
            @PathVariable String studentId,
            @RequestParam(defaultValue = "2026") String academicYear,
            @RequestParam(defaultValue = "Fall") String semester) {
        return performanceService.studentProfile(studentId, academicYear, semester);
    }

    @PostMapping("/emails")
    public EmailResult sendEmail(@RequestBody EmailRequest request) {
        return messageService.send(request);
    }
}

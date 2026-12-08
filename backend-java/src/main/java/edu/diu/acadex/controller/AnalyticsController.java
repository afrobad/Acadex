package edu.diu.acadex.controller;

import edu.diu.acadex.service.AnalyticsService;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/analytics")
public class AnalyticsController {

    private final AnalyticsService analyticsService;

    public AnalyticsController(AnalyticsService analyticsService) {
        this.analyticsService = analyticsService;
    }

    @GetMapping("/sections")
    public List<Map<String, Object>> listSections(@RequestParam(required = false) String semester) {
        return analyticsService.listAccessibleSections(semester);
    }

    @GetMapping("/sections/{sectionId}")
    public Map<String, Object> getSectionAnalytics(@PathVariable Long sectionId,
                                                   @RequestParam(required = false) String studentQuery) {
        return analyticsService.getSectionAnalytics(sectionId, studentQuery);
    }

    @PostMapping("/sections/{sectionId}/evaluate")
    public Map<String, Object> evaluateSection(@PathVariable Long sectionId) {
        return analyticsService.evaluateSectionAndSyncAlerts(sectionId);
    }

    @PostMapping("/alerts/{alertId}/send-email")
    public Map<String, Object> sendAlertEmail(@PathVariable Long alertId,
                                              @RequestBody(required = false) Map<String, String> body) {
        String customMessage = body != null ? body.get("message") : null;
        return analyticsService.sendAlertEmail(alertId, customMessage);
    }

    @PostMapping("/sections/{sectionId}/send-warnings")
    public Map<String, Object> sendSectionWarnings(@PathVariable Long sectionId) {
        return analyticsService.sendSectionWarnings(sectionId);
    }

    @PostMapping("/sections/{sectionId}/students/{studentRegId}/send-warning")
    public Map<String, Object> sendStudentWarning(@PathVariable Long sectionId,
                                                  @PathVariable String studentRegId,
                                                  @RequestBody(required = false) Map<String, String> body) {
        String customMessage = body != null ? body.get("message") : null;
        return analyticsService.sendWarningForStudent(sectionId, studentRegId, customMessage);
    }

    @PatchMapping("/alerts/{alertId}")
    public Map<String, Object> updateAlert(@PathVariable Long alertId,
                                           @RequestBody Map<String, String> body) {
        return analyticsService.updateAlertStatus(alertId, body.get("status"), body.get("followUpNote"));
    }

    @PostMapping("/alerts/{alertId}/create-ticket")
    public Map<String, Object> createTicketFromAlert(@PathVariable Long alertId) {
        return analyticsService.createTicketFromAlert(alertId);
    }

    @GetMapping("/sections/{sectionId}/outbox")
    public List<Map<String, Object>> getSectionOutbox(@PathVariable Long sectionId) {
        return analyticsService.getSectionEmailOutbox(sectionId);
    }

    @GetMapping("/mentor/advisees")
    public Map<String, Object> getMentorAdvisees() {
        return analyticsService.getMentorAdvisees();
    }

    @GetMapping("/student/my-progress")
    public Map<String, Object> getStudentProgress() {
        return analyticsService.getStudentMyProgress();
    }

    @GetMapping("/sections/{sectionId}/export/xlsx")
    public ResponseEntity<byte[]> exportExcel(@PathVariable Long sectionId) {
        byte[] bytes = analyticsService.exportSectionExcel(sectionId);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentDisposition(ContentDisposition.attachment().filename("acadex-section-" + sectionId + "-performance.xlsx").build());
        return ResponseEntity.ok()
                .headers(headers)
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(bytes);
    }

    @GetMapping("/sections/{sectionId}/export/pdf")
    public ResponseEntity<byte[]> exportPdf(@PathVariable Long sectionId) {
        byte[] bytes = analyticsService.exportSectionPdf(sectionId);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentDisposition(ContentDisposition.attachment().filename("acadex-section-" + sectionId + "-performance.pdf").build());
        return ResponseEntity.ok()
                .headers(headers)
                .contentType(MediaType.APPLICATION_PDF)
                .body(bytes);
    }
}

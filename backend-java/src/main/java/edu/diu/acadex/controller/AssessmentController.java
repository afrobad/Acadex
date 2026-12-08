package edu.diu.acadex.controller;

import edu.diu.acadex.entity.AssessmentTemplate;
import edu.diu.acadex.repository.AssessmentTemplateRepository;
import edu.diu.acadex.service.AuditService;
import edu.diu.acadex.service.ExcelService;
import edu.diu.acadex.service.PdfService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.util.List;
import java.util.NoSuchElementException;

@RestController
@RequestMapping({"/api/templates", "/api/assessments"})
public class AssessmentController {

    private final AssessmentTemplateRepository assessmentRepository;
    private final PdfService pdfService;
    private final ExcelService excelService;
    private final AuditService auditService;

    public AssessmentController(AssessmentTemplateRepository assessmentRepository,
                                PdfService pdfService,
                                ExcelService excelService,
                                AuditService auditService) {
        this.assessmentRepository = assessmentRepository;
        this.pdfService = pdfService;
        this.excelService = excelService;
        this.auditService = auditService;
    }

    @GetMapping
    public List<AssessmentTemplate> listAssessments(@RequestParam(required = false) String courseCode) {
        if (courseCode != null && !courseCode.isBlank()) {
            return assessmentRepository.findByCourseCodeIgnoreCaseOrderByCreatedAtDesc(courseCode);
        }
        return assessmentRepository.findAllByOrderByCreatedAtDesc();
    }

    @PostMapping
    public AssessmentTemplate createAssessment(@RequestBody AssessmentTemplate template) {
        if (template.getTemplateCode() == null || template.getTemplateCode().isBlank()) {
            template.setTemplateCode("ASM-" + template.getCourseCode().replace(" ", "") + "-" + (assessmentRepository.count() + 10));
        }
        AssessmentTemplate saved = assessmentRepository.save(template);
        auditService.record("Rahat Uddin Azad", "TEMPLATE_CREATE", "ASSESSMENT_TEMPLATE", saved.getTemplateCode(),
                "Created assessment template " + saved.getTemplateCode() + " (" + saved.getTitle() + ")");
        return saved;
    }

    @PutMapping("/{id}")
    public AssessmentTemplate updateAssessment(@PathVariable Long id, @RequestBody AssessmentTemplate payload) {
        AssessmentTemplate existing = assessmentRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Assessment template not found: " + id));
        existing.setTitle(payload.getTitle());
        existing.setCourseCode(payload.getCourseCode());
        existing.setAssessmentType(payload.getAssessmentType());
        existing.setTotalMarks(payload.getTotalMarks());
        existing.setDurationMinutes(payload.getDurationMinutes());
        existing.setObeMapping(payload.getObeMapping());
        existing.setInstructions(payload.getInstructions());
        existing.setQuestionsJson(payload.getQuestionsJson());
        return assessmentRepository.save(existing);
    }

    @GetMapping({"/{id}/export/pdf", "/{id}/pdf"})
    public ResponseEntity<byte[]> exportAssessmentPdf(@PathVariable Long id) {
        AssessmentTemplate template = assessmentRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Assessment template not found: " + id));
        byte[] bytes = pdfService.exportAssessmentPdf(template);
        auditService.record("Rahat Uddin Azad", "TEMPLATE_EXPORT_PDF", "ASSESSMENT_TEMPLATE", template.getTemplateCode(),
                "Exported PDF template for " + template.getTemplateCode());
        String filename = template.getTemplateCode().replaceAll("[^A-Za-z0-9_-]", "_") + ".pdf";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(bytes);
    }

    @GetMapping({"/{id}/export/xlsx", "/{id}/excel"})
    public ResponseEntity<byte[]> exportAssessmentExcel(@PathVariable Long id) throws IOException {
        AssessmentTemplate template = assessmentRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Assessment template not found: " + id));
        byte[] bytes = excelService.exportAssessmentExcel(template);
        String filename = template.getTemplateCode().replaceAll("[^A-Za-z0-9_-]", "_") + ".xlsx";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(bytes);
    }

    @DeleteMapping("/{id}")
    public void deleteAssessment(@PathVariable Long id) {
        assessmentRepository.deleteById(id);
    }
}

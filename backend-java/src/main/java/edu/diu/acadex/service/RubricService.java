package edu.diu.acadex.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.diu.acadex.entity.CourseSection;
import edu.diu.acadex.entity.Enrollment;
import edu.diu.acadex.entity.RubricTemplate;
import edu.diu.acadex.repository.CourseSectionRepository;
import edu.diu.acadex.repository.EnrollmentRepository;
import edu.diu.acadex.repository.RubricTemplateRepository;
import edu.diu.acadex.security.JwtAuthFilter.AuthPrincipal;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class RubricService {

    private final RubricTemplateRepository rubricRepository;
    private final CourseSectionRepository sectionRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final AnalyticsService analyticsService;
    private final AIService aiService;
    private final OwnershipService ownershipService;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    public RubricService(RubricTemplateRepository rubricRepository,
                         CourseSectionRepository sectionRepository,
                         EnrollmentRepository enrollmentRepository,
                         AnalyticsService analyticsService,
                         AIService aiService,
                         OwnershipService ownershipService,
                         AuditService auditService,
                         ObjectMapper objectMapper) {
        this.rubricRepository = rubricRepository;
        this.sectionRepository = sectionRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.analyticsService = analyticsService;
        this.aiService = aiService;
        this.ownershipService = ownershipService;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
    }

    @Transactional
    @SuppressWarnings("unchecked")
    public Map<String, Object> generateFacultyAssistantInsights(Long sectionId, String question, String providerOverride) {
        if (sectionId == null) {
            throw new IllegalArgumentException("Section ID is required.");
        }
        // OwnershipService / AnalyticsService enforces strict 404 on foreign sections and computes deterministic metrics
        Map<String, Object> analytics = analyticsService.getSectionAnalytics(sectionId, null);

        List<Map<String, Object>> students = (List<Map<String, Object>>) analytics.getOrDefault("students", List.of());
        // Strip PII (emails, names) before passing context to AIService
        List<Map<String, Object>> flaggedMinimal = students.stream()
                .filter(s -> "AT_RISK".equals(s.get("riskStatus")))
                .map(s -> Map.<String, Object>of(
                        "studentRegId", s.get("studentRegId"),
                        "riskFlags", s.get("riskFlags"),
                        "riskSummary", s.get("riskSummary")
                ))
                .collect(Collectors.toList());

        Map<String, Object> sanitizedSummary = new LinkedHashMap<>();
        sanitizedSummary.put("sectionId", sectionId);
        sanitizedSummary.put("courseCode", analytics.get("courseCode"));
        sanitizedSummary.put("sectionName", analytics.get("sectionName"));
        sanitizedSummary.put("semester", analytics.get("semester"));
        sanitizedSummary.put("enrolledCount", analytics.get("enrolledCount"));
        sanitizedSummary.put("evaluatedCount", analytics.get("evaluatedCount"));
        sanitizedSummary.put("classAveragePreFinalPct", analytics.get("classAveragePreFinalPct"));
        sanitizedSummary.put("classAverageAttendancePct", analytics.get("classAverageAttendancePct"));
        sanitizedSummary.put("atRiskCount", analytics.get("atRiskCount"));
        sanitizedSummary.put("flaggedStudents", flaggedMinimal);

        Map<String, Object> advisory = aiService.generateAdvisoryInsights(sanitizedSummary, question, providerOverride);

        AuthPrincipal p = ownershipService.currentPrincipal();
        auditService.record(p != null ? p.username() : "system",
                "ASSISTANT_INSIGHTS",
                "COURSE_SECTION",
                String.valueOf(sectionId),
                "Generated advisory AI insights (" + advisory.get("aiProvider") + ") for " + analytics.get("courseCode") + " Sec " + analytics.get("sectionName"));

        Map<String, Object> response = new LinkedHashMap<>(advisory);
        response.put("sectionId", sectionId);
        response.put("courseCode", analytics.get("courseCode"));
        response.put("sectionName", analytics.get("sectionName"));
        response.put("summaryMetrics", Map.of(
                "enrolledCount", analytics.get("enrolledCount"),
                "classAveragePreFinalPct", analytics.get("classAveragePreFinalPct"),
                "classAverageAttendancePct", analytics.get("classAverageAttendancePct"),
                "atRiskCount", analytics.get("atRiskCount")
        ));
        return response;
    }

    public Map<String, Object> generateRubricDraft(String topic, String assessmentType, double maxMarks,
                                                   String notes, String providerOverride) {
        return aiService.generateRubricDraft(topic, assessmentType, maxMarks, notes, providerOverride);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listOwnedRubrics() {
        AuthPrincipal p = ownershipService.currentPrincipal();
        List<RubricTemplate> list = (p != null && ownershipService.isAdminRole(p))
                ? rubricRepository.findAllByOrderByCreatedAtDesc()
                : rubricRepository.findByFacultyIdOrderByCreatedAtDesc(p != null ? p.userId() : -1L);
        return list.stream().map(this::toDto).collect(Collectors.toList());
    }

    @Transactional
    public Map<String, Object> saveRubric(SaveRubricRequest req) {
        if (req == null || req.title() == null || req.title().isBlank()) {
            throw new IllegalArgumentException("Rubric title is required.");
        }
        if (req.maxMarks() == null || req.maxMarks().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Max marks must be greater than 0.");
        }
        if (req.criteria() == null || req.criteria().isEmpty()) {
            throw new IllegalArgumentException("At least one rubric criterion is required.");
        }

        AuthPrincipal p = ownershipService.currentPrincipal();
        if (req.sectionId() != null) {
            CourseSection sec = sectionRepository.findById(req.sectionId())
                    .orElseThrow(() -> new NoSuchElementException("Section not found"));
            if (p != null && !ownershipService.isAdminRole(p) && !Objects.equals(sec.getFacultyUserId(), p.userId())) {
                throw new NoSuchElementException("Section not found");
            }
        }

        BigDecimal sum = BigDecimal.ZERO;
        List<Map<String, Object>> sanitizedCriteria = new ArrayList<>();
        for (RubricCriterionItem item : req.criteria()) {
            if (item.criterion() == null || item.criterion().isBlank()) {
                throw new IllegalArgumentException("Every rubric criterion must have a name.");
            }
            if (item.maxMarks() == null || item.maxMarks().compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException("Criterion '" + item.criterion() + "' maxMarks must be positive.");
            }
            BigDecimal m = item.maxMarks().setScale(2, RoundingMode.HALF_UP);
            sum = sum.add(m);
            Map<String, Object> cMap = new LinkedHashMap<>();
            cMap.put("criterion", item.criterion().trim());
            cMap.put("description", item.description() != null ? item.description().trim() : "");
            cMap.put("coTag", item.coTag() != null && !item.coTag().isBlank() ? item.coTag().trim().toUpperCase(Locale.ROOT) : "CO1");
            cMap.put("maxMarks", m);
            sanitizedCriteria.add(cMap);
        }

        BigDecimal expected = req.maxMarks().setScale(2, RoundingMode.HALF_UP);
        if (sum.subtract(expected).abs().compareTo(new BigDecimal("0.01")) > 0) {
            throw new IllegalArgumentException(
                    String.format("Rubric criteria weights sum to %s, which must equal maxMarks (%s).",
                            sum.toPlainString(), expected.toPlainString()));
        }

        RubricTemplate tpl = new RubricTemplate();
        tpl.setFacultyId(p != null ? p.userId() : 1L);
        tpl.setSectionId(req.sectionId());
        tpl.setTitle(req.title().trim());
        tpl.setAssessmentType(req.assessmentType() != null && !req.assessmentType().isBlank()
                ? req.assessmentType().trim().toUpperCase(Locale.ROOT) : "RUBRIC");
        tpl.setMaxMarks(expected);
        tpl.setSource(req.source() != null && "MANUAL".equalsIgnoreCase(req.source()) ? "MANUAL" : "AI_DRAFT");
        try {
            tpl.setCriteriaJson(objectMapper.writeValueAsString(sanitizedCriteria));
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize rubric criteria.", ex);
        }

        RubricTemplate saved = rubricRepository.save(tpl);
        auditService.record(p != null ? p.username() : "system",
                "RUBRIC_SAVE",
                "RUBRIC_TEMPLATE",
                String.valueOf(saved.getId()),
                "Saved rubric template '" + saved.getTitle() + "' (" + saved.getMaxMarks() + " marks, source=" + saved.getSource() + ")");
        return toDto(saved);
    }

    @Transactional
    public byte[] exportRubricWorkbook(Long rubricId) {
        RubricTemplate tpl = requireOwnedRubric(rubricId);
        List<Map<String, Object>> criteria = parseCriteria(tpl.getCriteriaJson());
        CourseSection section = tpl.getSectionId() != null
                ? sectionRepository.findById(tpl.getSectionId()).orElse(null)
                : null;
        List<Enrollment> enrolled = section != null
                ? enrollmentRepository.findBySectionId(section.getId()).stream()
                .sorted(Comparator.comparing(e -> e.getStudent().getStudentId()))
                .collect(Collectors.toList())
                : List.of();

        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle boldStyle = wb.createCellStyle();
            Font boldFont = wb.createFont();
            boldFont.setBold(true);
            boldStyle.setFont(boldFont);

            // Sheet 1: Rubric Criteria Breakdown
            Sheet criteriaSheet = wb.createSheet("Rubric Criteria");
            Row r0 = criteriaSheet.createRow(0);
            Cell titleCell = r0.createCell(0);
            titleCell.setCellValue(tpl.getTitle() + " (" + tpl.getAssessmentType() + ")");
            titleCell.setCellStyle(boldStyle);

            Row r1 = criteriaSheet.createRow(1);
            r1.createCell(0).setCellValue(section != null
                    ? "Course: " + section.getCourse().getCode() + " Sec " + section.getSectionName() + " | Max Marks: " + tpl.getMaxMarks()
                    : "Max Marks: " + tpl.getMaxMarks());

            Row h1 = criteriaSheet.createRow(3);
            String[] cHeaders = {"#", "Criterion", "Description", "CO Tag", "Max Marks"};
            for (int i = 0; i < cHeaders.length; i++) {
                Cell cell = h1.createCell(i);
                cell.setCellValue(cHeaders[i]);
                cell.setCellStyle(boldStyle);
            }

            int idx = 4;
            for (int i = 0; i < criteria.size(); i++) {
                Map<String, Object> c = criteria.get(i);
                Row row = criteriaSheet.createRow(idx++);
                row.createCell(0).setCellValue(i + 1);
                row.createCell(1).setCellValue(String.valueOf(c.getOrDefault("criterion", "")));
                row.createCell(2).setCellValue(String.valueOf(c.getOrDefault("description", "")));
                row.createCell(3).setCellValue(String.valueOf(c.getOrDefault("coTag", "")));
                double m = c.get("maxMarks") instanceof Number n ? n.doubleValue() : Double.parseDouble(String.valueOf(c.get("maxMarks")));
                row.createCell(4).setCellValue(m);
            }
            Row totalRow = criteriaSheet.createRow(idx);
            totalRow.createCell(3).setCellValue("TOTAL");
            Cell totalFormulaCell = totalRow.createCell(4);
            totalFormulaCell.setCellFormula("SUM(E5:E" + idx + ")");
            totalFormulaCell.setCellStyle(boldStyle);
            for (int i = 0; i < cHeaders.length; i++) criteriaSheet.autoSizeColumn(i);

            // Sheet 2: Student Evaluation Matrix with live Excel SUM() formulas
            Sheet evalSheet = wb.createSheet("Student Evaluation");
            Row eh0 = evalSheet.createRow(0);
            eh0.createCell(0).setCellValue("Student Evaluation Sheet — " + tpl.getTitle());

            Row ehHeader = evalSheet.createRow(2);
            ehHeader.createCell(0).setCellValue("Student ID");
            ehHeader.createCell(1).setCellValue("Full Name");
            for (int i = 0; i < criteria.size(); i++) {
                Map<String, Object> c = criteria.get(i);
                Cell cCell = ehHeader.createCell(2 + i);
                cCell.setCellValue(c.get("criterion") + " (" + c.get("maxMarks") + ")");
                cCell.setCellStyle(boldStyle);
            }
            int totalColIdx = 2 + criteria.size();
            Cell tHead = ehHeader.createCell(totalColIdx);
            tHead.setCellValue("Total (" + tpl.getMaxMarks() + ")");
            tHead.setCellStyle(boldStyle);

            String firstColLetter = CellReference.convertNumToColString(2);
            String lastColLetter = CellReference.convertNumToColString(1 + criteria.size());

            int sRowIdx = 3;
            for (Enrollment en : enrolled) {
                Row row = evalSheet.createRow(sRowIdx++);
                row.createCell(0).setCellValue(en.getStudent().getStudentId());
                row.createCell(1).setCellValue(en.getStudent().getFullName());
                for (int c = 0; c < criteria.size(); c++) {
                    row.createCell(2 + c).setCellValue(0.0);
                }
                int excelRowNum = sRowIdx; // 1-based Excel row
                row.createCell(totalColIdx).setCellFormula("SUM(" + firstColLetter + excelRowNum + ":" + lastColLetter + excelRowNum + ")");
            }
            for (int i = 0; i <= totalColIdx; i++) evalSheet.autoSizeColumn(i);

            wb.write(out);

            AuthPrincipal p = ownershipService.currentPrincipal();
            auditService.record(p != null ? p.username() : "system",
                    "RUBRIC_EXPORT_XLSX",
                    "RUBRIC_TEMPLATE",
                    String.valueOf(tpl.getId()),
                    "Exported Excel rubric workbook (.xlsx) for '" + tpl.getTitle() + "'");
            return out.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to generate Excel rubric workbook: " + ex.getMessage(), ex);
        }
    }

    private RubricTemplate requireOwnedRubric(Long id) {
        RubricTemplate tpl = rubricRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Rubric template not found"));
        AuthPrincipal p = ownershipService.currentPrincipal();
        if (p != null && !ownershipService.isAdminRole(p) && !Objects.equals(tpl.getFacultyId(), p.userId())) {
            throw new NoSuchElementException("Rubric template not found");
        }
        return tpl;
    }

    private List<Map<String, Object>> parseCriteria(String json) {
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception ex) {
            return List.of();
        }
    }

    private Map<String, Object> toDto(RubricTemplate r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", r.getId());
        m.put("facultyId", r.getFacultyId());
        m.put("sectionId", r.getSectionId());
        m.put("title", r.getTitle());
        m.put("assessmentType", r.getAssessmentType());
        m.put("maxMarks", r.getMaxMarks());
        m.put("source", r.getSource());
        m.put("criteria", parseCriteria(r.getCriteriaJson()));
        m.put("createdAt", r.getCreatedAt() != null ? r.getCreatedAt().toString() : null);
        return m;
    }

    public record RubricCriterionItem(String criterion, String description, String coTag, BigDecimal maxMarks) {}

    public record SaveRubricRequest(
            Long sectionId,
            String title,
            String assessmentType,
            BigDecimal maxMarks,
            String source,
            List<RubricCriterionItem> criteria
    ) {}
}

package edu.diu.acadex.controller;

import edu.diu.acadex.entity.AssessmentPlan;
import edu.diu.acadex.entity.Course;
import edu.diu.acadex.entity.Mark;
import edu.diu.acadex.entity.Student;
import edu.diu.acadex.repository.AssessmentPlanRepository;
import edu.diu.acadex.repository.CourseRepository;
import edu.diu.acadex.repository.MarkRepository;
import edu.diu.acadex.repository.StudentRepository;
import edu.diu.acadex.service.AuditService;
import edu.diu.acadex.service.CentralizedMarksService;
import edu.diu.acadex.service.CentralizedMarksService.MarkRowPayload;
import edu.diu.acadex.service.ExcelService;
import edu.diu.acadex.service.GradingUtil;
import edu.diu.acadex.service.OwnershipService;
import edu.diu.acadex.service.PdfService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

@RestController
@RequestMapping("/api/marks")
public class MarkController {

    private final MarkRepository markRepository;
    private final CourseRepository courseRepository;
    private final AssessmentPlanRepository planRepository;
    private final StudentRepository studentRepository;
    private final ExcelService excelService;
    private final PdfService pdfService;
    private final AuditService auditService;
    private final OwnershipService ownershipService;
    private final CentralizedMarksService centralizedMarksService;

    public MarkController(MarkRepository markRepository,
                          CourseRepository courseRepository,
                          AssessmentPlanRepository planRepository,
                          StudentRepository studentRepository,
                          ExcelService excelService,
                          PdfService pdfService,
                          AuditService auditService,
                          OwnershipService ownershipService,
                          CentralizedMarksService centralizedMarksService) {
        this.markRepository = markRepository;
        this.courseRepository = courseRepository;
        this.planRepository = planRepository;
        this.studentRepository = studentRepository;
        this.excelService = excelService;
        this.pdfService = pdfService;
        this.auditService = auditService;
        this.ownershipService = ownershipService;
        this.centralizedMarksService = centralizedMarksService;
    }

    @GetMapping
    public List<Mark> getMarks(@RequestParam(required = false) Long courseId,
                               @RequestParam(required = false) String courseCode) {
        if (courseId != null || (courseCode != null && !courseCode.isBlank())) {
            Course c = resolveCourse(courseId, courseCode);
            ownershipService.requireOwnedCourse(c);
            return markRepository.findByCourseIdOrderByStudentStudentIdAsc(c.getId());
        }
        var p = ownershipService.currentPrincipal();
        if (ownershipService.isFacultyRole(p)) {
            var owned = ownershipService.ownedCourseIds(p);
            return markRepository.findAll().stream()
                    .filter(m -> owned.contains(m.getCourse().getId()))
                    .toList();
        }
        return markRepository.findAll();
    }

    @PostMapping
    public Mark upsertMark(@RequestBody MarkUpsertRequest req) {
        Course course = resolveCourse(req.courseId(), req.courseCode());
        ownershipService.requireOwnedCourse(course);
        Student student = resolveStudent(req.studentId(), req.studentRegId());
        AssessmentPlan plan = planRepository.findByCourseId(course.getId()).orElse(null);

        Mark mark = markRepository.findByCourseIdAndStudentId(course.getId(), student.getId())
                .orElseGet(() -> {
                    Mark m = new Mark();
                    m.setCourse(course);
                    m.setStudent(student);
                    return m;
                });

        applyScores(mark, req);
        GradingUtil.validateAndRecalculate(mark, plan);
        Mark saved = markRepository.save(mark);
        auditService.record("Rahat Uddin Azad", "MARK_UPSERT", "MARK",
                course.getCode() + ":" + student.getStudentId(),
                "Saved marks for " + student.getFullName() + " in " + course.getCode() + " (" + saved.getTotalMarks() + " / " + saved.getLetterGrade() + ")");
        return saved;
    }

    @PutMapping("/{id}")
    public Mark updateMark(@PathVariable Long id, @RequestBody MarkUpsertRequest req) {
        Mark mark = markRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Mark record not found: " + id));
        ownershipService.requireOwnedCourse(mark.getCourse());
        AssessmentPlan plan = planRepository.findByCourseId(mark.getCourse().getId()).orElse(null);
        applyScores(mark, req);
        GradingUtil.validateAndRecalculate(mark, plan);
        Mark saved = markRepository.save(mark);
        auditService.record("Rahat Uddin Azad", "MARK_UPDATE", "MARK",
                mark.getCourse().getCode() + ":" + mark.getStudent().getStudentId(),
                "Updated marks for " + mark.getStudent().getFullName() + " -> " + saved.getTotalMarks() + " (" + saved.getLetterGrade() + ")");
        return saved;
    }

    @GetMapping("/entry")
    public Map<String, Object> getMarksEntry(@RequestParam(required = false) Long sectionId,
                                             @RequestParam(required = false) String courseCode,
                                             @RequestParam(required = false) String assessmentType) {
        return centralizedMarksService.getMarksEntryGrid(sectionId, courseCode, assessmentType);
    }

    @PostMapping("/entry")
    public Map<String, Object> saveMarksEntry(@RequestBody MarksBatchRequest req) {
        return centralizedMarksService.saveManualMarksEntry(req.sectionId(), req.courseCode(), req.assessmentType(), req.rows());
    }

    @PostMapping(value = "/upload-preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> uploadPreview(@RequestParam(required = false) Long sectionId,
                                             @RequestParam(required = false) String courseCode,
                                             @RequestParam(required = false) String assessmentType,
                                             @RequestParam(required = false) String ocrHint,
                                             @RequestParam("file") MultipartFile file) throws IOException {
        return centralizedMarksService.uploadAndPreview(sectionId, courseCode, assessmentType, file, ocrHint);
    }

    @PostMapping("/confirm-save")
    public Map<String, Object> confirmSave(@RequestBody ConfirmMarksRequest req) {
        return centralizedMarksService.confirmAndCommit(req.sectionId(), req.courseCode(), req.assessmentType(), req.mode(), req.rows());
    }

    @PostMapping(value = {"/auto-upload", "/import"}, consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> autoUpload(@RequestParam(required = false) Long courseId,
                                          @RequestParam(required = false) String courseCode,
                                          @RequestParam("file") MultipartFile file) throws IOException {
        Course course = resolveCourse(courseId, courseCode);
        ownershipService.requireOwnedCourse(course);
        return excelService.autoUploadMarks(course, file);
    }

    @PostMapping("/ocr-parse")
    public Map<String, Object> ocrParse(@RequestBody OcrParseRequest req) {
        Course course = resolveCourse(req.courseId(), req.courseCode());
        ownershipService.requireOwnedCourse(course);
        return excelService.parseAndSaveOcrText(course, req.ocrText());
    }

    @GetMapping({"/export/xlsx", "/export/excel"})
    public ResponseEntity<byte[]> exportExcel(@RequestParam(required = false) Long sectionId,
                                              @RequestParam(required = false) Long courseId,
                                              @RequestParam(required = false) String courseCode) throws IOException {
        Course course = sectionId != null
                ? centralizedMarksService.resolveOwnedSection(sectionId, courseCode).getCourse()
                : resolveCourse(courseId, courseCode);
        ownershipService.requireOwnedCourse(course);
        byte[] bytes = excelService.exportCourseMarks(course.getId());
        String filename = course.getCode().replace(" ", "_") + "_Gradebook.xlsx";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(bytes);
    }

    @GetMapping("/export/csv")
    public ResponseEntity<byte[]> exportCsv(@RequestParam(required = false) Long sectionId,
                                            @RequestParam(required = false) String courseCode) {
        var section = centralizedMarksService.resolveOwnedSection(sectionId, courseCode);
        byte[] bytes = centralizedMarksService.exportSectionCsv(section.getId(), courseCode);
        String filename = section.getCourse().getCode().replace(" ", "_") + "_Gradebook.csv";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .body(bytes);
    }

    @GetMapping("/export/pdf")
    public ResponseEntity<byte[]> exportPdf(@RequestParam(required = false) Long courseId,
                                            @RequestParam(required = false) String courseCode) {
        Course course = resolveCourse(courseId, courseCode);
        ownershipService.requireOwnedCourse(course);
        AssessmentPlan plan = planRepository.findByCourseId(course.getId()).orElse(null);
        List<Mark> marks = markRepository.findByCourseIdOrderByStudentStudentIdAsc(course.getId());
        byte[] bytes = pdfService.exportMarksPdf(course, plan, marks);
        auditService.record("Rahat Uddin Azad", "MARKS_EXPORT_PDF", "COURSE", course.getCode(),
                "Exported PDF grade sheet for " + course.getCode());
        String filename = course.getCode().replace(" ", "_") + "_GradeSheet.pdf";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(bytes);
    }

    private Course resolveCourse(Long courseId, String courseCode) {
        if (courseId != null) {
            return courseRepository.findById(courseId)
                    .orElseThrow(() -> new IllegalArgumentException("Unknown courseId: " + courseId));
        }
        if (courseCode != null && !courseCode.isBlank()) {
            return courseRepository.findByCodeIgnoreCase(courseCode.trim())
                    .orElseThrow(() -> new IllegalArgumentException("Unknown courseCode: " + courseCode));
        }
        return courseRepository.findAll().stream().findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No courses found in database."));
    }

    private Student resolveStudent(Long studentId, String studentRegId) {
        if (studentRegId != null && !studentRegId.isBlank()) {
            return studentRepository.findByStudentIdIgnoreCase(studentRegId.trim())
                    .orElseThrow(() -> new IllegalArgumentException("Unknown student ID: " + studentRegId.trim()));
        }
        if (studentId != null) {
            return studentRepository.findById(studentId)
                    .orElseThrow(() -> new IllegalArgumentException("Unknown student record ID: " + studentId));
        }
        throw new IllegalArgumentException("Student ID is required.");
    }

    private void applyScores(Mark mark, MarkUpsertRequest req) {
        if (req.quiz() != null) mark.setQuiz(req.quiz());
        if (req.assignment() != null) mark.setAssignment(req.assignment());
        if (req.midterm() != null) mark.setMidterm(req.midterm());
        if (req.finalExam() != null) mark.setFinalExam(req.finalExam());
        if (req.presentation() != null) mark.setPresentation(req.presentation());
        if (req.attendance() != null) mark.setAttendance(req.attendance());
        if (req.remarks() != null) mark.setRemarks(req.remarks());
    }

    public record MarkUpsertRequest(
            Long courseId,
            String courseCode,
            Long studentId,
            String studentRegId,
            BigDecimal quiz,
            BigDecimal assignment,
            BigDecimal midterm,
            BigDecimal finalExam,
            BigDecimal presentation,
            BigDecimal attendance,
            String remarks
    ) {}

    public record OcrParseRequest(
            Long courseId,
            String courseCode,
            String ocrText
    ) {}

    public record MarksBatchRequest(
            Long sectionId,
            String courseCode,
            String assessmentType,
            List<MarkRowPayload> rows
    ) {}

    public record ConfirmMarksRequest(
            Long sectionId,
            String courseCode,
            String assessmentType,
            String mode,
            List<MarkRowPayload> rows
    ) {}
}

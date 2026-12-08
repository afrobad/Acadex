package edu.diu.acadex.service;

import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import edu.diu.acadex.entity.*;
import edu.diu.acadex.repository.*;
import edu.diu.acadex.security.JwtAuthFilter.AuthPrincipal;
import org.apache.poi.ss.usermodel.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class CentralizedMarksService {

    private static final Pattern STUDENT_ID_PATTERN = Pattern.compile("\\b(\\d{3}-\\d{2}-\\d{3})\\b");
    private static final Set<String> SUPPORTED_EXTENSIONS = Set.of("xlsx", "xls", "csv", "pdf", "png", "jpg", "jpeg");

    private final CourseRepository courseRepository;
    private final CourseSectionRepository sectionRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final AssessmentPlanRepository planRepository;
    private final AssessmentRepository assessmentRepository;
    private final AssessmentScoreRepository assessmentScoreRepository;
    private final MarkRepository markRepository;
    private final OwnershipService ownershipService;
    private final AuditService auditService;

    public CentralizedMarksService(CourseRepository courseRepository,
                                   CourseSectionRepository sectionRepository,
                                   EnrollmentRepository enrollmentRepository,
                                   AssessmentPlanRepository planRepository,
                                   AssessmentRepository assessmentRepository,
                                   AssessmentScoreRepository assessmentScoreRepository,
                                   MarkRepository markRepository,
                                   OwnershipService ownershipService,
                                   AuditService auditService) {
        this.courseRepository = courseRepository;
        this.sectionRepository = sectionRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.planRepository = planRepository;
        this.assessmentRepository = assessmentRepository;
        this.assessmentScoreRepository = assessmentScoreRepository;
        this.markRepository = markRepository;
        this.ownershipService = ownershipService;
        this.auditService = auditService;
    }

    public CourseSection resolveOwnedSection(Long sectionId, String courseCode) {
        AuthPrincipal p = ownershipService.currentPrincipal();
        CourseSection section;
        if (sectionId != null) {
            section = sectionRepository.findById(sectionId)
                    .orElseThrow(() -> new NoSuchElementException("Section not found: " + sectionId));
        } else if (courseCode != null && !courseCode.isBlank()) {
            Course course = courseRepository.findByCodeIgnoreCase(courseCode.trim())
                    .orElseThrow(() -> new NoSuchElementException("Course not found: " + courseCode));
            List<CourseSection> secs = sectionRepository.findByCourseId(course.getId());
            if (secs.isEmpty()) {
                throw new NoSuchElementException("No section found for course: " + courseCode);
            }
            section = secs.get(0);
        } else {
            List<CourseSection> secs = ownershipService.isAdminRole(p)
                    ? sectionRepository.findAll()
                    : sectionRepository.findByFacultyUserId(p.userId());
            if (secs.isEmpty()) {
                throw new NoSuchElementException("No accessible sections found.");
            }
            section = secs.get(0);
        }

        if (p != null && !ownershipService.isAdminRole(p)
                && !Objects.equals(section.getFacultyUserId(), p.userId())) {
            throw new NoSuchElementException("Section not found");
        }
        return section;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getMarksEntryGrid(Long sectionId, String courseCode, String assessmentType) {
        CourseSection section = resolveOwnedSection(sectionId, courseCode);
        Course course = section.getCourse();
        AuthPrincipal p = ownershipService.currentPrincipal();

        List<CourseSection> accessibleSections = (ownershipService.isAdminRole(p)
                ? sectionRepository.findAll()
                : sectionRepository.findByFacultyUserId(p.userId()))
                .stream()
                .sorted(Comparator.comparing(CourseSection::getId))
                .collect(Collectors.toList());

        AssessmentPlan plan = planRepository.findByCourseId(course.getId()).orElseGet(AssessmentPlan::new);
        List<Assessment> assessments = assessmentRepository.findBySectionIdOrderByIdAsc(section.getId());
        List<Enrollment> enrollments = enrollmentRepository.findBySectionId(section.getId()).stream()
                .sorted(Comparator.comparing(e -> e.getStudent().getStudentId()))
                .collect(Collectors.toList());
        Map<Long, Mark> marksByStudentId = markRepository.findByCourseIdOrderByStudentStudentIdAsc(course.getId()).stream()
                .collect(Collectors.toMap(m -> m.getStudent().getId(), m -> m, (a, b) -> a));

        List<Map<String, Object>> studentRows = new ArrayList<>();
        for (Enrollment e : enrollments) {
            Student s = e.getStudent();
            Mark m = marksByStudentId.get(s.getId());
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("enrollmentId", e.getId());
            row.put("studentId", s.getId());
            row.put("studentRegId", s.getStudentId());
            row.put("fullName", s.getFullName());
            row.put("email", s.getEmail());
            row.put("quiz", m != null ? m.getQuiz() : BigDecimal.ZERO);
            row.put("assignment", m != null ? m.getAssignment() : BigDecimal.ZERO);
            row.put("midterm", m != null ? m.getMidterm() : BigDecimal.ZERO);
            row.put("finalExam", m != null ? m.getFinalExam() : BigDecimal.ZERO);
            row.put("presentation", m != null ? m.getPresentation() : BigDecimal.ZERO);
            row.put("attendance", m != null ? m.getAttendance() : BigDecimal.ZERO);
            row.put("labTask", m != null ? m.getLabTask() : BigDecimal.ZERO);
            row.put("labReport", m != null ? m.getLabReport() : BigDecimal.ZERO);
            row.put("labPerformance", m != null ? m.getLabPerformance() : BigDecimal.ZERO);
            row.put("labEvaluation", m != null ? m.getLabEvaluation() : BigDecimal.ZERO);
            row.put("finalPending", m != null && m.isFinalPending());
            row.put("totalMarks", m != null ? m.getTotalMarks() : BigDecimal.ZERO);
            row.put("letterGrade", m != null ? m.getLetterGrade() : "F");
            row.put("gradePoint", m != null ? m.getGradePoint() : BigDecimal.ZERO);
            row.put("remarks", m != null && m.getRemarks() != null ? m.getRemarks() : "");
            studentRows.add(row);
        }

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("section", toSectionSummary(section));
        res.put("sections", accessibleSections.stream().map(this::toSectionSummary).collect(Collectors.toList()));
        res.put("assessmentType", assessmentType != null && !assessmentType.isBlank() ? assessmentType : "ALL");
        res.put("plan", plan);
        res.put("assessments", assessments.stream().map(a -> Map.of(
                "id", a.getId(),
                "assessmentType", a.getAssessmentType(),
                "componentKey", a.getComponentKey(),
                "title", a.getTitle(),
                "totalMarks", a.getTotalMarks(),
                "pending", a.isPending()
        )).collect(Collectors.toList()));
        res.put("students", studentRows);
        return res;
    }

    @Transactional
    public Map<String, Object> saveManualMarksEntry(Long sectionId, String courseCode, String assessmentType, List<MarkRowPayload> rows) {
        if (rows == null || rows.isEmpty()) {
            throw new IllegalArgumentException("At least one student marks row is required.");
        }
        return validateAndCommitRows(sectionId, courseCode, assessmentType, "MANUAL_ENTRY", rows);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> uploadAndPreview(Long sectionId, String courseCode, String assessmentType,
                                                MultipartFile file, String ocrHint) throws IOException {
        CourseSection section = resolveOwnedSection(sectionId, courseCode);
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Uploaded file cannot be empty.");
        }
        String originalName = file.getOriginalFilename() != null ? file.getOriginalFilename().trim() : "";
        String ext = extensionOf(originalName);
        if (!SUPPORTED_EXTENSIONS.contains(ext)) {
            throw new IllegalArgumentException("Unsupported file format '" + ext
                    + "'. Supported formats: .xlsx, .xls, .csv, .pdf, .png, .jpg, .jpeg.");
        }

        List<ParsedInputRow> parsedRows;
        String mode;
        String parserNotice = null;
        switch (ext) {
            case "csv" -> {
                parsedRows = parseCsv(file);
                mode = "CSV";
            }
            case "xlsx", "xls" -> {
                parsedRows = parseWorkbook(file);
                mode = "EXCEL";
            }
            case "pdf" -> {
                parsedRows = parsePdf(file);
                mode = "PDF";
            }
            default -> {
                parsedRows = parseImageOcr(section, file, ocrHint);
                mode = "IMAGE_MOCK_OCR";
                parserNotice = "Parsed with Acadex Mock OCR Image Extractor (Offline Mode). Review all extracted marks before confirming.";
            }
        }

        if (parsedRows.isEmpty()) {
            throw new IllegalArgumentException("No student mark rows were detected in uploaded " + mode + " file.");
        }

        return buildValidationPreview(section, assessmentType, mode, originalName, parserNotice, parsedRows);
    }

    @Transactional
    public Map<String, Object> confirmAndCommit(Long sectionId, String courseCode, String assessmentType,
                                                String mode, List<MarkRowPayload> rows) {
        if (rows == null || rows.isEmpty()) {
            throw new IllegalArgumentException("Cannot confirm save: no mark rows submitted.");
        }
        return validateAndCommitRows(sectionId, courseCode, assessmentType,
                mode != null && !mode.isBlank() ? mode : "MULTI_FORMAT_UPLOAD", rows);
    }

    @Transactional
    public byte[] exportSectionCsv(Long sectionId, String courseCode) {
        CourseSection section = resolveOwnedSection(sectionId, courseCode);
        Course course = section.getCourse();
        List<Enrollment> enrollments = enrollmentRepository.findBySectionId(section.getId()).stream()
                .sorted(Comparator.comparing(e -> e.getStudent().getStudentId()))
                .collect(Collectors.toList());
        Map<Long, Mark> marksByStudentId = markRepository.findByCourseIdOrderByStudentStudentIdAsc(course.getId()).stream()
                .collect(Collectors.toMap(m -> m.getStudent().getId(), m -> m, (a, b) -> a));

        StringBuilder sb = new StringBuilder();
        sb.append("Student ID,Full Name,Quiz,Assignment,Midterm,Final,Presentation,Attendance,Lab Task,Lab Report,Lab Performance,Lab Evaluation,Total,Letter Grade,Grade Point,Remarks\n");
        for (Enrollment e : enrollments) {
            Student s = e.getStudent();
            Mark m = marksByStudentId.get(s.getId());
            sb.append(csvCell(s.getStudentId())).append(',')
              .append(csvCell(s.getFullName())).append(',')
              .append(numStr(m != null ? m.getQuiz() : null)).append(',')
              .append(numStr(m != null ? m.getAssignment() : null)).append(',')
              .append(numStr(m != null ? m.getMidterm() : null)).append(',')
              .append(numStr(m != null ? m.getFinalExam() : null)).append(',')
              .append(numStr(m != null ? m.getPresentation() : null)).append(',')
              .append(numStr(m != null ? m.getAttendance() : null)).append(',')
              .append(numStr(m != null ? m.getLabTask() : null)).append(',')
              .append(numStr(m != null ? m.getLabReport() : null)).append(',')
              .append(numStr(m != null ? m.getLabPerformance() : null)).append(',')
              .append(numStr(m != null ? m.getLabEvaluation() : null)).append(',')
              .append(numStr(m != null ? m.getTotalMarks() : null)).append(',')
              .append(csvCell(m != null ? m.getLetterGrade() : "F")).append(',')
              .append(numStr(m != null ? m.getGradePoint() : null)).append(',')
              .append(csvCell(m != null && m.getRemarks() != null ? m.getRemarks() : ""))
              .append('\n');
        }
        AuthPrincipal p = ownershipService.currentPrincipal();
        auditService.record(p != null ? p.username() : "system",
                "MARKS_EXPORT_CSV",
                "COURSE_SECTION",
                course.getCode() + ":" + section.getSectionName(),
                "Exported consolidated CSV marks sheet for " + course.getCode() + " (Sec " + section.getSectionName() + ")");
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private Map<String, Object> validateAndCommitRows(Long sectionId, String courseCode, String assessmentType,
                                                      String mode, List<MarkRowPayload> rows) {
        CourseSection section = resolveOwnedSection(sectionId, courseCode);
        Course course = section.getCourse();
        AssessmentPlan plan = planRepository.findByCourseId(course.getId()).orElseGet(AssessmentPlan::new);

        Map<String, Enrollment> enrolledByRegId = enrollmentRepository.findBySectionId(section.getId()).stream()
                .collect(Collectors.toMap(e -> e.getStudent().getStudentId().toUpperCase(Locale.ROOT), e -> e, (a, b) -> a));
        Map<Long, Mark> marksByStudentId = markRepository.findByCourseIdOrderByStudentStudentIdAsc(course.getId()).stream()
                .collect(Collectors.toMap(m -> m.getStudent().getId(), m -> m, (a, b) -> a));
        List<Assessment> sectionAssessments = assessmentRepository.findBySectionIdOrderByIdAsc(section.getId());

        List<String> validationErrors = new ArrayList<>();
        record StagedUpdate(Enrollment enrollment, Mark target, Mark validatedCopy, boolean existed) {}
        List<StagedUpdate> staged = new ArrayList<>();
        List<Map<String, Object>> rowSummaries = new ArrayList<>();
        int updated = 0, created = 0;

        for (int i = 0; i < rows.size(); i++) {
            MarkRowPayload req = rows.get(i);
            int rowNum = req.rowNumber() != null ? req.rowNumber() : (i + 1);
            String regId = req.studentRegId() != null ? req.studentRegId().trim() : "";
            Enrollment enrollment = enrolledByRegId.get(regId.toUpperCase(Locale.ROOT));
            if (enrollment == null) {
                validationErrors.add("Row " + rowNum + ": Student ID '" + regId + "' is not registered in " + course.getCode() + " (Sec " + section.getSectionName() + ").");
                continue;
            }
            Student student = enrollment.getStudent();
            Mark existing = marksByStudentId.get(student.getId());
            boolean existed = existing != null;
            // Validate strictly on a detached copy so managed JPA entities are untouched if any row fails
            Mark workingCopy = copyMark(course, student, existing);

            String scope = normalizeAssessmentType(assessmentType);
            try {
                applyTypedRowUpdates(workingCopy, req, scope, plan, sectionAssessments);
                GradingUtil.validateAndRecalculate(workingCopy, plan);
                if (req.finalExam() != null && req.finalExam().compareTo(BigDecimal.ZERO) > 0) {
                    workingCopy.setFinalPending(false);
                } else if (existing != null) {
                    workingCopy.setFinalPending(existing.isFinalPending());
                }

                Mark target = existing != null ? existing : new Mark();
                staged.add(new StagedUpdate(enrollment, target, workingCopy, existed));

                Map<String, Object> summary = new LinkedHashMap<>();
                summary.put("rowNumber", rowNum);
                summary.put("studentRegId", student.getStudentId());
                summary.put("studentName", student.getFullName());
                summary.put("status", existed ? "UPDATED" : "CREATED");
                summary.put("totalMarks", workingCopy.getTotalMarks());
                summary.put("letterGrade", workingCopy.getLetterGrade());
                rowSummaries.add(summary);
                if (existed) updated++;
                else created++;
            } catch (Exception ex) {
                validationErrors.add("Row " + rowNum + " (" + regId + "): " + ex.getMessage());
            }
        }

        if (!validationErrors.isEmpty()) {
            throw new IllegalArgumentException(String.join(" | ", validationErrors));
        }

        List<Mark> pendingSaves = new ArrayList<>();
        for (StagedUpdate st : staged) {
            Mark t = st.target();
            Mark c = st.validatedCopy();
            t.setCourse(course);
            t.setStudent(st.enrollment().getStudent());
            t.setEnrollmentId(st.enrollment().getId());
            t.setQuiz(c.getQuiz());
            t.setAssignment(c.getAssignment());
            t.setMidterm(c.getMidterm());
            t.setFinalExam(c.getFinalExam());
            t.setPresentation(c.getPresentation());
            t.setAttendance(c.getAttendance());
            t.setLabTask(c.getLabTask());
            t.setLabReport(c.getLabReport());
            t.setLabPerformance(c.getLabPerformance());
            t.setLabEvaluation(c.getLabEvaluation());
            t.setFinalPending(c.isFinalPending());
            t.setTotalMarks(c.getTotalMarks());
            t.setLetterGrade(c.getLetterGrade());
            t.setGradePoint(c.getGradePoint());
            t.setRemarks(c.getRemarks());
            pendingSaves.add(t);
        }

        List<Mark> savedMarks = markRepository.saveAll(pendingSaves);
        for (Mark m : savedMarks) {
            Enrollment en = enrolledByRegId.get(m.getStudent().getStudentId().toUpperCase(Locale.ROOT));
            if (en != null) {
                syncAssessmentScores(en, m, sectionAssessments);
            }
        }

        AuthPrincipal p = ownershipService.currentPrincipal();
        auditService.record(p != null ? p.username() : "system",
                "MARKS_CONFIRMED_" + mode,
                "COURSE_SECTION",
                course.getCode() + ":" + section.getSectionName(),
                String.format("Confirmed and saved %d marks row(s) (%d updated, %d created) in %s Sec %s via %s",
                        savedMarks.size(), updated, created, course.getCode(), section.getSectionName(), mode));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("sectionId", section.getId());
        result.put("courseCode", course.getCode());
        result.put("sectionName", section.getSectionName());
        result.put("mode", mode);
        result.put("savedCount", savedMarks.size());
        result.put("updated", updated);
        result.put("created", created);
        result.put("rows", rowSummaries);
        return result;
    }

    private Map<String, Object> buildValidationPreview(CourseSection section, String assessmentType, String mode,
                                                       String filename, String parserNotice, List<ParsedInputRow> parsedRows) {
        Course course = section.getCourse();
        AssessmentPlan plan = planRepository.findByCourseId(course.getId()).orElseGet(AssessmentPlan::new);
        List<Assessment> sectionAssessments = assessmentRepository.findBySectionIdOrderByIdAsc(section.getId());

        Map<String, Enrollment> enrolledByRegId = enrollmentRepository.findBySectionId(section.getId()).stream()
                .collect(Collectors.toMap(e -> e.getStudent().getStudentId().toUpperCase(Locale.ROOT), e -> e, (a, b) -> a));
        Map<Long, Mark> marksByStudentId = markRepository.findByCourseIdOrderByStudentStudentIdAsc(course.getId()).stream()
                .collect(Collectors.toMap(m -> m.getStudent().getId(), m -> m, (a, b) -> a));

        List<Map<String, Object>> previewRows = new ArrayList<>();
        List<Map<String, Object>> validationErrors = new ArrayList<>();
        String scope = normalizeAssessmentType(assessmentType);

        for (ParsedInputRow raw : parsedRows) {
            String regId = raw.studentRegId() != null ? raw.studentRegId().trim() : "";
            Enrollment enrollment = enrolledByRegId.get(regId.toUpperCase(Locale.ROOT));

            Map<String, Object> rowDto = new LinkedHashMap<>();
            rowDto.put("rowNumber", raw.rowNumber());
            rowDto.put("studentRegId", regId);

            if (enrollment == null) {
                String msg = "Student ID '" + regId + "' is not registered/enrolled in " + course.getCode() + " (Sec " + section.getSectionName() + ").";
                rowDto.put("studentName", raw.values().getOrDefault("studentName", "—"));
                rowDto.put("valid", false);
                rowDto.put("error", msg);
                previewRows.add(rowDto);
                validationErrors.add(Map.of("rowNumber", raw.rowNumber(), "studentRegId", regId, "error", msg));
                continue;
            }

            Student student = enrollment.getStudent();
            rowDto.put("studentName", student.getFullName());
            Mark existing = marksByStudentId.get(student.getId());
            Mark simulated = copyMark(course, student, existing);

            try {
                MarkRowPayload parsedPayload = toPayload(raw, scope);
                applyTypedRowUpdates(simulated, parsedPayload, scope, plan, sectionAssessments);
                GradingUtil.validateAndRecalculate(simulated, plan);

                rowDto.put("valid", true);
                rowDto.put("error", null);
                rowDto.put("action", existing != null ? "UPDATE" : "CREATE");
                rowDto.put("quiz", simulated.getQuiz());
                rowDto.put("assignment", simulated.getAssignment());
                rowDto.put("midterm", simulated.getMidterm());
                rowDto.put("finalExam", simulated.getFinalExam());
                rowDto.put("presentation", simulated.getPresentation());
                rowDto.put("attendance", simulated.getAttendance());
                rowDto.put("labTask", simulated.getLabTask());
                rowDto.put("labReport", simulated.getLabReport());
                rowDto.put("labPerformance", simulated.getLabPerformance());
                rowDto.put("labEvaluation", simulated.getLabEvaluation());
                rowDto.put("remarks", simulated.getRemarks() != null ? simulated.getRemarks() : "");
                rowDto.put("previousTotal", existing != null ? existing.getTotalMarks() : BigDecimal.ZERO);
                rowDto.put("projectedTotal", simulated.getTotalMarks());
                rowDto.put("projectedLetterGrade", simulated.getLetterGrade());
            } catch (Exception ex) {
                rowDto.put("valid", false);
                rowDto.put("error", ex.getMessage());
                validationErrors.add(Map.of("rowNumber", raw.rowNumber(), "studentRegId", regId, "error", ex.getMessage()));
            }
            previewRows.add(rowDto);
        }

        long validCount = previewRows.stream().filter(r -> Boolean.TRUE.equals(r.get("valid"))).count();
        long errorCount = validationErrors.size();

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("sectionId", section.getId());
        result.put("courseCode", course.getCode());
        result.put("sectionName", section.getSectionName());
        result.put("assessmentType", scope);
        result.put("mode", mode);
        result.put("filename", filename);
        result.put("parserNotice", parserNotice);
        result.put("valid", errorCount == 0 && validCount > 0);
        result.put("validCount", validCount);
        result.put("errorCount", errorCount);
        result.put("validationErrors", validationErrors);
        result.put("rows", previewRows);
        return result;
    }

    private List<ParsedInputRow> parseCsv(MultipartFile file) throws IOException {
        List<String[]> lines = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.isBlank()) {
                    lines.add(splitCsvLine(line));
                }
            }
        }
        if (lines.isEmpty()) {
            throw new IllegalArgumentException("CSV file is empty.");
        }
        int headerIdx = -1;
        for (int i = 0; i < Math.min(8, lines.size()); i++) {
            if (Arrays.stream(lines.get(i)).anyMatch(c -> c.toLowerCase(Locale.ROOT).contains("student") && c.toLowerCase(Locale.ROOT).contains("id"))) {
                headerIdx = i;
                break;
            }
        }
        if (headerIdx < 0) {
            throw new IllegalArgumentException("Missing required 'Student ID' column header in CSV file.");
        }
        Map<String, Integer> colMap = mapHeaderArray(lines.get(headerIdx));
        validateRequiredColumns(colMap);

        List<ParsedInputRow> parsed = new ArrayList<>();
        for (int r = headerIdx + 1; r < lines.size(); r++) {
            String[] cols = lines.get(r);
            String regId = getArrayVal(cols, colMap.get("studentId"));
            if (regId == null || regId.isBlank()) continue;
            parsed.add(new ParsedInputRow(r + 1, regId.trim(), extractValues(colMap, idx -> getArrayVal(cols, idx))));
        }
        return parsed;
    }

    private List<ParsedInputRow> parseWorkbook(MultipartFile file) throws IOException {
        List<ParsedInputRow> parsed = new ArrayList<>();
        try (Workbook wb = WorkbookFactory.create(file.getInputStream())) {
            Sheet sheet = wb.getSheetAt(0);
            int headerIdx = -1;
            for (int r = 0; r <= Math.min(10, sheet.getLastRowNum()); r++) {
                Row row = sheet.getRow(r);
                if (row == null) continue;
                for (Cell c : row) {
                    String v = cellStr(c);
                    if (v != null && v.toLowerCase(Locale.ROOT).contains("student") && v.toLowerCase(Locale.ROOT).contains("id")) {
                        headerIdx = r;
                        break;
                    }
                }
                if (headerIdx >= 0) break;
            }
            if (headerIdx < 0) {
                throw new IllegalArgumentException("Missing required 'Student ID' column header in Excel workbook.");
            }
            Row headerRow = sheet.getRow(headerIdx);
            String[] headerArr = new String[Math.max(0, headerRow.getLastCellNum())];
            for (int i = 0; i < headerArr.length; i++) {
                headerArr[i] = cellStr(headerRow.getCell(i));
            }
            Map<String, Integer> colMap = mapHeaderArray(headerArr);
            validateRequiredColumns(colMap);

            for (int r = headerIdx + 1; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) continue;
                String regId = cellStr(row.getCell(colMap.get("studentId")));
                if (regId == null || regId.isBlank()) continue;
                parsed.add(new ParsedInputRow(r + 1, regId.trim(), extractValues(colMap, idx -> cellStr(row.getCell(idx)))));
            }
        }
        return parsed;
    }

    private List<ParsedInputRow> parsePdf(MultipartFile file) throws IOException {
        StringBuilder fullText = new StringBuilder();
        PdfReader reader = new PdfReader(file.getInputStream());
        try {
            PdfTextExtractor extractor = new PdfTextExtractor(reader);
            for (int p = 1; p <= reader.getNumberOfPages(); p++) {
                fullText.append(extractor.getTextFromPage(p)).append('\n');
            }
        } finally {
            reader.close();
        }
        return parseStructuredTextLines(fullText.toString());
    }

    private List<ParsedInputRow> parseImageOcr(CourseSection section, MultipartFile file, String ocrHint) throws IOException {
        if (ocrHint != null && !ocrHint.isBlank()) {
            return parseStructuredTextLines(ocrHint);
        }
        // Check if image contains embedded ASCII/UTF-8 structured mark lines (e.g., PNG tEXt metadata chunk)
        byte[] bytes = file.getBytes();
        String printable = new String(bytes, StandardCharsets.ISO_8859_1).replaceAll("[^\\x20-\\x7E\\r\\n]", " ");
        List<ParsedInputRow> embedded = parseStructuredTextLinesSafe(printable);
        if (!embedded.isEmpty()) {
            return embedded;
        }
        // Deterministic Mock OCR extraction for offline photo demo (requires faculty HITL confirmation)
        List<Enrollment> enrollments = enrollmentRepository.findBySectionId(section.getId()).stream()
                .sorted(Comparator.comparing(e -> e.getStudent().getStudentId()))
                .collect(Collectors.toList());
        Map<Long, Mark> marksByStudentId = markRepository.findByCourseIdOrderByStudentStudentIdAsc(section.getCourse().getId()).stream()
                .collect(Collectors.toMap(m -> m.getStudent().getId(), m -> m, (a, b) -> a));

        List<ParsedInputRow> mockRows = new ArrayList<>();
        int idx = 1;
        for (Enrollment e : enrollments) {
            Student s = e.getStudent();
            Mark existing = marksByStudentId.get(s.getId());
            Map<String, String> vals = new LinkedHashMap<>();
            vals.put("studentName", s.getFullName());
            vals.put("quiz", existing != null ? existing.getQuiz().toPlainString() : "12.0");
            vals.put("assignment", existing != null ? existing.getAssignment().toPlainString() : "4.0");
            vals.put("midterm", existing != null ? existing.getMidterm().toPlainString() : "18.5");
            vals.put("final", existing != null ? existing.getFinalExam().toPlainString() : "0");
            vals.put("presentation", existing != null ? existing.getPresentation().toPlainString() : "6.5");
            vals.put("attendance", existing != null ? existing.getAttendance().toPlainString() : "6.0");
            vals.put("remarks", "Extracted via Image OCR (Offline Mock)");
            mockRows.add(new ParsedInputRow(idx++, s.getStudentId(), vals));
        }
        return mockRows;
    }

    private List<ParsedInputRow> parseStructuredTextLines(String text) {
        List<ParsedInputRow> list = parseStructuredTextLinesSafe(text);
        if (list.isEmpty()) {
            throw new IllegalArgumentException("No structured Student ID rows (e.g. 241-35-459) found in uploaded document.");
        }
        return list;
    }

    private List<ParsedInputRow> parseStructuredTextLinesSafe(String text) {
        List<ParsedInputRow> parsed = new ArrayList<>();
        String[] lines = text.split("\\r?\\n");
        int rowIdx = 0;
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isBlank()) continue;
            Matcher idMatcher = STUDENT_ID_PATTERN.matcher(line);
            if (!idMatcher.find()) continue;
            rowIdx++;
            String regId = idMatcher.group(1);
            String remainder = line.substring(idMatcher.end()).trim();
            Map<String, String> values = new LinkedHashMap<>();
            String lower = remainder.toLowerCase(Locale.ROOT);
            if (lower.contains("=")) {
                extractLabeled(lower, "quiz", values, "quiz");
                extractLabeled(lower, "assign(?:ment)?", values, "assignment");
                extractLabeled(lower, "mid(?:term)?", values, "midterm");
                extractLabeled(lower, "final(?:_exam)?", values, "final");
                extractLabeled(lower, "pres(?:entation)?", values, "presentation");
                extractLabeled(lower, "att(?:endance)?", values, "attendance");
                extractLabeled(lower, "score|obtained", values, "obtained");
                extractLabeled(lower, "lab_?task", values, "labTask");
                extractLabeled(lower, "lab_?report", values, "labReport");
                extractLabeled(lower, "lab_?perf(?:ormance)?", values, "labPerformance");
                extractLabeled(lower, "lab_?eval(?:uation)?", values, "labEvaluation");
            } else {
                // Tabular space/comma/pipe separated numbers after optional name
                List<String> nums = new ArrayList<>();
                Matcher nm = Pattern.compile("(?<![\\d.-])-?\\d+(?:\\.\\d+)?(?![\\d-])").matcher(remainder);
                while (nm.find()) nums.add(nm.group());
                String[] keys = {"quiz", "assignment", "midterm", "final", "presentation", "attendance"};
                if (nums.size() == 1) {
                    values.put("obtained", nums.get(0));
                } else {
                    for (int k = 0; k < Math.min(nums.size(), keys.length); k++) {
                        values.put(keys[k], nums.get(k));
                    }
                }
            }
            parsed.add(new ParsedInputRow(rowIdx, regId, values));
        }
        return parsed;
    }

    private void extractLabeled(String text, String regex, Map<String, String> out, String key) {
        Matcher m = Pattern.compile(regex + "\\s*=\\s*(-?\\d+(?:\\.\\d+)?)").matcher(text);
        if (m.find()) out.put(key, m.group(1));
    }

    private void validateRequiredColumns(Map<String, Integer> colMap) {
        if (!colMap.containsKey("studentId")) {
            throw new IllegalArgumentException("Missing required column: 'Student ID'.");
        }
        boolean hasMarkColumn = colMap.keySet().stream().anyMatch(k -> !k.equals("studentId") && !k.equals("studentName") && !k.equals("remarks"));
        if (!hasMarkColumn) {
            throw new IllegalArgumentException("Missing assessment score columns (expected Quiz, Assignment, Midterm, Final, Presentation, Attendance, Lab, or Obtained/Score).");
        }
    }

    private Map<String, String> extractValues(Map<String, Integer> colMap, java.util.function.IntFunction<String> cellReader) {
        Map<String, String> values = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> e : colMap.entrySet()) {
            if (!"studentId".equals(e.getKey())) {
                values.put(e.getKey(), cellReader.apply(e.getValue()));
            }
        }
        return values;
    }

    private MarkRowPayload toPayload(ParsedInputRow raw, String scope) {
        Map<String, String> v = raw.values();
        BigDecimal single = parseDecimalOrNull(v.get("obtained"), "score");
        if (single != null && !"ALL".equals(scope)) {
            return new MarkRowPayload(
                    raw.rowNumber(), raw.studentRegId(),
                    "QUIZ".equals(scope) ? single : null,
                    "ASSIGNMENT".equals(scope) ? single : null,
                    "MIDTERM".equals(scope) ? single : null,
                    ("FINAL_EXAM".equals(scope) || "LAB_FINAL".equals(scope)) ? single : null,
                    "PRESENTATION".equals(scope) ? single : null,
                    "ATTENDANCE".equals(scope) ? single : null,
                    "LAB_TASK".equals(scope) ? single : null,
                    "LAB_REPORT".equals(scope) ? single : null,
                    "LAB_PERFORMANCE".equals(scope) ? single : null,
                    "LAB_EVALUATION".equals(scope) ? single : null,
                    v.get("remarks")
            );
        }
        return new MarkRowPayload(
                raw.rowNumber(),
                raw.studentRegId(),
                parseDecimalOrNull(v.get("quiz"), "Quiz"),
                parseDecimalOrNull(v.get("assignment"), "Assignment"),
                parseDecimalOrNull(v.get("midterm"), "Midterm"),
                parseDecimalOrNull(v.get("final"), "Final"),
                parseDecimalOrNull(v.get("presentation"), "Presentation"),
                parseDecimalOrNull(v.get("attendance"), "Attendance"),
                parseDecimalOrNull(v.get("labTask"), "Lab Task"),
                parseDecimalOrNull(v.get("labReport"), "Lab Report"),
                parseDecimalOrNull(v.get("labPerformance"), "Lab Performance"),
                parseDecimalOrNull(v.get("labEvaluation"), "Lab Evaluation"),
                v.get("remarks")
        );
    }

    private BigDecimal parseDecimalOrNull(String raw, String fieldLabel) {
        if (raw == null || raw.isBlank() || "-".equals(raw.trim())) return null;
        try {
            return new BigDecimal(raw.trim());
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Invalid numeric value '" + raw + "' for " + fieldLabel + ".");
        }
    }

    private void applyTypedRowUpdates(Mark mark, MarkRowPayload req, String scope, AssessmentPlan plan, List<Assessment> sectionAssessments) {
        if ("ALL".equals(scope)) {
            if (req.quiz() != null) mark.setQuiz(req.quiz());
            if (req.assignment() != null) mark.setAssignment(req.assignment());
            if (req.midterm() != null) mark.setMidterm(req.midterm());
            if (req.finalExam() != null) mark.setFinalExam(req.finalExam());
            if (req.presentation() != null) mark.setPresentation(req.presentation());
            if (req.attendance() != null) mark.setAttendance(req.attendance());
            if (req.labTask() != null) mark.setLabTask(req.labTask());
            if (req.labReport() != null) mark.setLabReport(req.labReport());
            if (req.labPerformance() != null) mark.setLabPerformance(req.labPerformance());
            if (req.labEvaluation() != null) mark.setLabEvaluation(req.labEvaluation());
        } else {
            BigDecimal maxBound = findAssessmentMax(scope, plan, sectionAssessments);
            switch (scope) {
                case "QUIZ" -> { if (req.quiz() != null) { checkBound("quiz", req.quiz(), maxBound); mark.setQuiz(req.quiz()); } }
                case "ASSIGNMENT" -> { if (req.assignment() != null) { checkBound("assignment", req.assignment(), maxBound); mark.setAssignment(req.assignment()); } }
                case "MIDTERM" -> { if (req.midterm() != null) { checkBound("midterm", req.midterm(), maxBound); mark.setMidterm(req.midterm()); } }
                case "FINAL_EXAM", "LAB_FINAL" -> { if (req.finalExam() != null) { checkBound("finalExam", req.finalExam(), maxBound); mark.setFinalExam(req.finalExam()); } }
                case "PRESENTATION" -> { if (req.presentation() != null) { checkBound("presentation", req.presentation(), maxBound); mark.setPresentation(req.presentation()); } }
                case "ATTENDANCE" -> { if (req.attendance() != null) { checkBound("attendance", req.attendance(), maxBound); mark.setAttendance(req.attendance()); } }
                case "LAB_TASK" -> { if (req.labTask() != null) { checkBound("labTask", req.labTask(), maxBound); mark.setLabTask(req.labTask()); } }
                case "LAB_REPORT" -> { if (req.labReport() != null) { checkBound("labReport", req.labReport(), maxBound); mark.setLabReport(req.labReport()); } }
                case "LAB_PERFORMANCE" -> { if (req.labPerformance() != null) { checkBound("labPerformance", req.labPerformance(), maxBound); mark.setLabPerformance(req.labPerformance()); } }
                case "LAB_EVALUATION" -> { if (req.labEvaluation() != null) { checkBound("labEvaluation", req.labEvaluation(), maxBound); mark.setLabEvaluation(req.labEvaluation()); } }
                default -> { }
            }
        }
        if (req.remarks() != null && !req.remarks().isBlank()) {
            mark.setRemarks(req.remarks().trim());
        }
    }

    private BigDecimal findAssessmentMax(String scope, AssessmentPlan plan, List<Assessment> sectionAssessments) {
        return sectionAssessments.stream()
                .filter(a -> scope.equalsIgnoreCase(a.getAssessmentType()))
                .map(Assessment::getTotalMarks)
                .findFirst()
                .orElseGet(() -> switch (scope) {
                    case "QUIZ" -> plan.getQuiz();
                    case "ASSIGNMENT" -> plan.getAssignment();
                    case "MIDTERM" -> plan.getMidterm();
                    case "FINAL_EXAM" -> plan.getFinalExam();
                    case "PRESENTATION" -> plan.getPresentation();
                    case "ATTENDANCE" -> plan.getAttendance();
                    default -> BigDecimal.valueOf(25.00);
                });
    }

    private void checkBound(String field, BigDecimal val, BigDecimal max) {
        if (val.compareTo(BigDecimal.ZERO) < 0 || val.compareTo(max) > 0) {
            throw new IllegalArgumentException(String.format("Validation error: '%s' mark (%s) must be between 0 and %s.",
                    field, val.toPlainString(), max.toPlainString()));
        }
    }

    private void syncAssessmentScores(Enrollment enrollment, Mark mark, List<Assessment> assessments) {
        for (Assessment a : assessments) {
            String key = a.getComponentKey() != null ? a.getComponentKey().toLowerCase(Locale.ROOT) : "";
            BigDecimal obtained = switch (key) {
                case "quiz" -> mark.getQuiz();
                case "assignment" -> mark.getAssignment();
                case "midterm" -> mark.getMidterm();
                case "final_exam" -> mark.getFinalExam();
                case "presentation" -> mark.getPresentation();
                case "attendance" -> mark.getAttendance();
                case "lab_task" -> mark.getLabTask();
                case "lab_report" -> mark.getLabReport();
                case "lab_performance" -> mark.getLabPerformance();
                case "lab_evaluation" -> mark.getLabEvaluation();
                default -> null;
            };
            if (obtained == null) continue;
            if (obtained.compareTo(a.getTotalMarks()) > 0) continue;
            if ("final_exam".equals(key) && a.isPending() && obtained.compareTo(BigDecimal.ZERO) == 0) continue;

            AssessmentScore score = assessmentScoreRepository
                    .findByAssessmentIdAndEnrollmentId(a.getId(), enrollment.getId())
                    .orElseGet(() -> {
                        AssessmentScore sc = new AssessmentScore();
                        sc.setAssessment(a);
                        sc.setEnrollment(enrollment);
                        sc.setStudent(enrollment.getStudent());
                        return sc;
                    });
            score.setObtainedMarks(obtained.setScale(2, RoundingMode.HALF_UP));
            assessmentScoreRepository.save(score);
        }
    }

    private Mark copyMark(Course course, Student student, Mark existing) {
        Mark m = new Mark();
        m.setCourse(course);
        m.setStudent(student);
        if (existing != null) {
            m.setQuiz(existing.getQuiz());
            m.setAssignment(existing.getAssignment());
            m.setMidterm(existing.getMidterm());
            m.setFinalExam(existing.getFinalExam());
            m.setPresentation(existing.getPresentation());
            m.setAttendance(existing.getAttendance());
            m.setLabTask(existing.getLabTask());
            m.setLabReport(existing.getLabReport());
            m.setLabPerformance(existing.getLabPerformance());
            m.setLabEvaluation(existing.getLabEvaluation());
            m.setRemarks(existing.getRemarks());
        }
        return m;
    }

    private Map<String, Integer> mapHeaderArray(String[] headers) {
        Map<String, Integer> map = new HashMap<>();
        for (int i = 0; i < headers.length; i++) {
            String val = headers[i];
            if (val == null) continue;
            String k = val.toLowerCase(Locale.ROOT).trim();
            if (k.contains("student") && k.contains("id")) map.put("studentId", i);
            else if (k.contains("name")) map.put("studentName", i);
            else if (k.contains("lab") && k.contains("task")) map.put("labTask", i);
            else if (k.contains("lab") && k.contains("report")) map.put("labReport", i);
            else if (k.contains("lab") && k.contains("perf")) map.put("labPerformance", i);
            else if (k.contains("lab") && k.contains("eval")) map.put("labEvaluation", i);
            else if (k.contains("quiz")) map.put("quiz", i);
            else if (k.contains("assign")) map.put("assignment", i);
            else if (k.contains("mid")) map.put("midterm", i);
            else if (k.contains("final")) map.put("final", i);
            else if (k.contains("pres")) map.put("presentation", i);
            else if (k.contains("attend")) map.put("attendance", i);
            else if (k.contains("obtained") || k.equals("score") || k.equals("marks")) map.put("obtained", i);
            else if (k.contains("remark") || k.contains("note")) map.put("remarks", i);
        }
        return map;
    }

    private Map<String, Object> toSectionSummary(CourseSection s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("sectionId", s.getId());
        m.put("courseId", s.getCourse().getId());
        m.put("courseCode", s.getCourse().getCode());
        m.put("courseTitle", s.getCourse().getTitle());
        m.put("courseType", s.getCourse().getCourseType());
        m.put("sectionName", s.getSectionName());
        m.put("batch", s.getBatch());
        m.put("semester", s.getSemester());
        m.put("facultyName", s.getFacultyName());
        return m;
    }

    private String normalizeAssessmentType(String raw) {
        if (raw == null || raw.isBlank()) return "ALL";
        return raw.trim().toUpperCase(Locale.ROOT);
    }

    private static String extensionOf(String filename) {
        int dot = filename.lastIndexOf('.');
        return dot >= 0 && dot < filename.length() - 1
                ? filename.substring(dot + 1).toLowerCase(Locale.ROOT)
                : "";
    }

    private static String[] splitCsvLine(String line) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == '"') {
                inQuotes = !inQuotes;
            } else if (ch == ',' && !inQuotes) {
                out.add(cur.toString().trim());
                cur.setLength(0);
            } else {
                cur.append(ch);
            }
        }
        out.add(cur.toString().trim());
        return out.toArray(String[]::new);
    }

    private static String getArrayVal(String[] cols, Integer idx) {
        if (idx == null || idx < 0 || idx >= cols.length) return null;
        return cols[idx].trim();
    }

    private static String cellStr(Cell cell) {
        if (cell == null) return null;
        return new DataFormatter().formatCellValue(cell).trim();
    }

    private static String csvCell(String s) {
        if (s == null) return "";
        if (s.contains(",") || s.contains("\"") || s.contains("\n")) {
            return "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }

    private static String numStr(BigDecimal b) {
        return b != null ? b.stripTrailingZeros().toPlainString() : "0";
    }

    private record ParsedInputRow(int rowNumber, String studentRegId, Map<String, String> values) {}

    public record MarkRowPayload(
            Integer rowNumber,
            String studentRegId,
            BigDecimal quiz,
            BigDecimal assignment,
            BigDecimal midterm,
            BigDecimal finalExam,
            BigDecimal presentation,
            BigDecimal attendance,
            BigDecimal labTask,
            BigDecimal labReport,
            BigDecimal labPerformance,
            BigDecimal labEvaluation,
            String remarks
    ) {}
}

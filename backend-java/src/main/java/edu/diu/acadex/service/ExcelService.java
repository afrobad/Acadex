package edu.diu.acadex.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.diu.acadex.entity.*;
import edu.diu.acadex.repository.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class ExcelService {

    private final CourseRepository courseRepository;
    private final AssessmentPlanRepository planRepository;
    private final StudentRepository studentRepository;
    private final MarkRepository markRepository;
    private final AuditService auditService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public ExcelService(CourseRepository courseRepository,
                        AssessmentPlanRepository planRepository,
                        StudentRepository studentRepository,
                        MarkRepository markRepository,
                        AuditService auditService) {
        this.courseRepository = courseRepository;
        this.planRepository = planRepository;
        this.studentRepository = studentRepository;
        this.markRepository = markRepository;
        this.auditService = auditService;
    }

    public byte[] exportCourseMarks(Long courseId) throws IOException {
        Course course = courseRepository.findById(courseId)
                .orElseThrow(() -> new NoSuchElementException("Course not found: " + courseId));
        AssessmentPlan plan = planRepository.findByCourseId(courseId).orElse(null);
        List<Mark> marks = markRepository.findByCourseIdOrderByStudentStudentIdAsc(courseId);

        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet(course.getCode().replaceAll("[^A-Za-z0-9 ]", "_"));

            Font titleFont = workbook.createFont();
            titleFont.setBold(true);
            titleFont.setFontHeightInPoints((short) 13);

            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerFont.setColor(IndexedColors.WHITE.getIndex());

            CellStyle titleStyle = workbook.createCellStyle();
            titleStyle.setFont(titleFont);

            CellStyle headerStyle = workbook.createCellStyle();
            headerStyle.setFont(headerFont);
            headerStyle.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex());
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            headerStyle.setAlignment(HorizontalAlignment.CENTER);

            Row meta1 = sheet.createRow(0);
            Cell metaCell = meta1.createCell(0);
            metaCell.setCellValue("Daffodil International University (DIU) - Dept. of Software Engineering");
            metaCell.setCellStyle(titleStyle);

            Row meta2 = sheet.createRow(1);
            meta2.createCell(0).setCellValue("Course: " + course.getCode() + " - " + course.getTitle()
                    + " | Section: " + course.getSection()
                    + " | Batch: " + course.getBatch()
                    + " | Semester: " + course.getSemester()
                    + " | Faculty: " + course.getFacultyName());

            String qMax = plan != null ? plan.getQuiz().stripTrailingZeros().toPlainString() : "15";
            String aMax = plan != null ? plan.getAssignment().stripTrailingZeros().toPlainString() : "5";
            String mMax = plan != null ? plan.getMidterm().stripTrailingZeros().toPlainString() : "25";
            String fMax = plan != null ? plan.getFinalExam().stripTrailingZeros().toPlainString() : "40";
            String pMax = plan != null ? plan.getPresentation().stripTrailingZeros().toPlainString() : "8";
            String attMax = plan != null ? plan.getAttendance().stripTrailingZeros().toPlainString() : "7";

            String[] headers = {
                "Student ID", "Full Name",
                "Quiz (" + qMax + ")", "Assignment (" + aMax + ")",
                "Midterm (" + mMax + ")", "Final (" + fMax + ")",
                "Presentation (" + pMax + ")", "Attendance (" + attMax + ")",
                "Total (100)", "Letter Grade", "Grade Point", "Remarks"
            };
            Row headerRow = sheet.createRow(3);
            for (int i = 0; i < headers.length; i++) {
                Cell cell = headerRow.createCell(i);
                cell.setCellValue(headers[i]);
                cell.setCellStyle(headerStyle);
            }

            int rowIdx = 4;
            for (Mark m : marks) {
                Row row = sheet.createRow(rowIdx++);
                row.createCell(0).setCellValue(m.getStudent().getStudentId());
                row.createCell(1).setCellValue(m.getStudent().getFullName());
                row.createCell(2).setCellValue(m.getQuiz().doubleValue());
                row.createCell(3).setCellValue(m.getAssignment().doubleValue());
                row.createCell(4).setCellValue(m.getMidterm().doubleValue());
                row.createCell(5).setCellValue(m.getFinalExam().doubleValue());
                row.createCell(6).setCellValue(m.getPresentation().doubleValue());
                row.createCell(7).setCellValue(m.getAttendance().doubleValue());
                row.createCell(8).setCellValue(m.getTotalMarks().doubleValue());
                row.createCell(9).setCellValue(m.getLetterGrade());
                row.createCell(10).setCellValue(m.getGradePoint().doubleValue());
                row.createCell(11).setCellValue(m.getRemarks() != null ? m.getRemarks() : "");
            }

            for (int i = 0; i < headers.length; i++) {
                sheet.autoSizeColumn(i);
            }

            workbook.write(out);
            auditService.record("Rahat Uddin Azad", "MARKS_EXPORT_XLSX", "COURSE",
                    course.getCode(), "Exported XLSX grade sheet for " + course.getCode());
            return out.toByteArray();
        }
    }

    @Transactional
    public Map<String, Object> autoUploadMarks(Course course, MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Uploaded file is empty.");
        }
        String filename = file.getOriginalFilename() != null ? file.getOriginalFilename().toLowerCase(Locale.ROOT) : "";
        AssessmentPlan plan = planRepository.findByCourseId(course.getId()).orElse(null);

        if (filename.endsWith(".csv")) {
            return importCsv(course, plan, file);
        }
        if (filename.endsWith(".xlsx") || filename.endsWith(".xls")) {
            return importWorkbook(course, plan, file);
        }
        throw new IllegalArgumentException("Unsupported file format. Upload .xlsx, .xls, or .csv.");
    }

    private Map<String, Object> importCsv(Course course, AssessmentPlan plan, MultipartFile file) throws IOException {
        List<String[]> rows = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.isBlank()) {
                    rows.add(line.split(","));
                }
            }
        }
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("CSV file has no rows.");
        }
        int headerIdx = -1;
        for (int i = 0; i < Math.min(5, rows.size()); i++) {
            if (Arrays.stream(rows.get(i)).anyMatch(c -> c.toLowerCase(Locale.ROOT).contains("student"))) {
                headerIdx = i;
                break;
            }
        }
        if (headerIdx < 0) {
            throw new IllegalArgumentException("CSV must contain a 'Student ID' column header.");
        }
        Map<String, Integer> colMap = mapHeaderArray(rows.get(headerIdx));
        List<Map<String, Object>> rowResults = new ArrayList<>();
        int updated = 0, created = 0, rejected = 0;

        for (int r = headerIdx + 1; r < rows.size(); r++) {
            String[] cols = rows.get(r);
            String regId = getArrayVal(cols, colMap.get("studentId"));
            if (regId == null || regId.isBlank()) continue;

            Map<String, String> values = new HashMap<>();
            for (String key : List.of("quiz", "assignment", "midterm", "final", "presentation", "attendance", "remarks")) {
                if (colMap.containsKey(key)) values.put(key, getArrayVal(cols, colMap.get(key)));
            }
            Map<String, Object> rowRes = applyParsedRow(course, plan, regId, values);
            rowResults.add(rowRes);
            switch (String.valueOf(rowRes.get("status"))) {
                case "UPDATED" -> updated++;
                case "CREATED" -> created++;
                default -> rejected++;
            }
        }

        auditService.record("Rahat Uddin Azad", "MARKS_AUTO_UPLOAD_CSV", "COURSE", course.getCode(),
                String.format("Auto-uploaded CSV for %s (updated=%d, created=%d, rejected=%d)",
                        course.getCode(), updated, created, rejected));

        return buildUploadReport(course.getCode(), "CSV", updated, created, rejected, rowResults);
    }

    private Map<String, Object> importWorkbook(Course course, AssessmentPlan plan, MultipartFile file) throws IOException {
        List<Map<String, Object>> rowResults = new ArrayList<>();
        int updated = 0, created = 0, rejected = 0;

        try (Workbook workbook = WorkbookFactory.create(file.getInputStream())) {
            Sheet sheet = workbook.getSheetAt(0);
            int headerRowIdx = findHeaderRow(sheet);
            if (headerRowIdx < 0) {
                throw new IllegalArgumentException("Could not find 'Student ID' column header in spreadsheet.");
            }
            Row headerRow = sheet.getRow(headerRowIdx);
            Map<String, Integer> colMap = mapColumns(headerRow);
            if (!colMap.containsKey("studentId")) {
                throw new IllegalArgumentException("Spreadsheet must contain a 'Student ID' column.");
            }

            for (int r = headerRowIdx + 1; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) continue;
                String studentRegId = getStringValue(row.getCell(colMap.get("studentId")));
                if (studentRegId == null || studentRegId.isBlank()) continue;

                Map<String, String> values = new HashMap<>();
                for (String key : List.of("quiz", "assignment", "midterm", "final", "presentation", "attendance", "remarks")) {
                    if (colMap.containsKey(key)) values.put(key, getStringValue(row.getCell(colMap.get(key))));
                }
                Map<String, Object> rowRes = applyParsedRow(course, plan, studentRegId, values);
                rowResults.add(rowRes);
                switch (String.valueOf(rowRes.get("status"))) {
                    case "UPDATED" -> updated++;
                    case "CREATED" -> created++;
                    default -> rejected++;
                }
            }
        }

        auditService.record("Rahat Uddin Azad", "MARKS_AUTO_UPLOAD_XLSX", "COURSE", course.getCode(),
                String.format("Auto-uploaded Excel for %s (updated=%d, created=%d, rejected=%d)",
                        course.getCode(), updated, created, rejected));

        return buildUploadReport(course.getCode(), "EXCEL", updated, created, rejected, rowResults);
    }

    @Transactional
    public Map<String, Object> parseAndSaveOcrText(Course course, String ocrText) {
        if (ocrText == null || ocrText.isBlank()) {
            throw new IllegalArgumentException("OCR text payload cannot be empty.");
        }
        AssessmentPlan plan = planRepository.findByCourseId(course.getId()).orElse(null);
        List<Map<String, Object>> rowResults = new ArrayList<>();
        int updated = 0, created = 0, rejected = 0;

        Pattern idPattern = Pattern.compile("(\\d{3}-\\d{2}-\\d{3})");
        String[] lines = ocrText.split("\\r?\\n");
        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (line.isBlank()) continue;
            Matcher m = idPattern.matcher(line);
            if (!m.find()) continue;

            String studentRegId = m.group(1);
            String remainder = line.substring(m.end()).trim();
            Map<String, String> values = parseOcrValues(remainder);

            Map<String, Object> rowRes = applyParsedRow(course, plan, studentRegId, values);
            rowResults.add(rowRes);
            switch (String.valueOf(rowRes.get("status"))) {
                case "UPDATED" -> updated++;
                case "CREATED" -> created++;
                default -> rejected++;
            }
        }

        if (rowResults.isEmpty()) {
            throw new IllegalArgumentException("No valid student IDs (e.g. 241-35-459) found in OCR text.");
        }

        auditService.record("Acadex OCR Parser", "MARKS_OCR_PARSE", "COURSE", course.getCode(),
                String.format("Parsed OCR marks for %s (updated=%d, created=%d, rejected=%d)",
                        course.getCode(), updated, created, rejected));

        return buildUploadReport(course.getCode(), "OCR_TEXT", updated, created, rejected, rowResults);
    }

    private Map<String, String> parseOcrValues(String remainder) {
        Map<String, String> values = new HashMap<>();
        String lower = remainder.toLowerCase(Locale.ROOT);
        if (lower.contains("=")) {
            extractLabeled(lower, "quiz", values, "quiz");
            extractLabeled(lower, "assign(?:ment)?", values, "assignment");
            extractLabeled(lower, "mid(?:term)?", values, "midterm");
            extractLabeled(lower, "final", values, "final");
            extractLabeled(lower, "pres(?:entation)?", values, "presentation");
            extractLabeled(lower, "att(?:endance)?", values, "attendance");
            return values;
        }
        // Positional numeric extraction after stripping student name
        List<String> nums = new ArrayList<>();
        Matcher nm = Pattern.compile("\\b(\\d+(?:\\.\\d+)?)\\b").matcher(remainder);
        while (nm.find()) nums.add(nm.group(1));
        String[] keys = {"quiz", "assignment", "midterm", "final", "presentation", "attendance"};
        for (int i = 0; i < Math.min(nums.size(), keys.length); i++) {
            values.put(keys[i], nums.get(i));
        }
        return values;
    }

    private void extractLabeled(String text, String labelRegex, Map<String, String> out, String key) {
        Matcher m = Pattern.compile(labelRegex + "\\s*=\\s*(\\d+(?:\\.\\d+)?)").matcher(text);
        if (m.find()) out.put(key, m.group(1));
    }

    private Map<String, Object> applyParsedRow(Course course, AssessmentPlan plan, String studentRegId, Map<String, String> values) {
        Map<String, Object> rowRes = new LinkedHashMap<>();
        rowRes.put("studentId", studentRegId.trim());

        Optional<Student> studentOpt = studentRepository.findByStudentIdIgnoreCase(studentRegId.trim());
        if (studentOpt.isEmpty()) {
            rowRes.put("status", "REJECTED");
            rowRes.put("error", "Unknown student ID: " + studentRegId.trim());
            return rowRes;
        }
        Student student = studentOpt.get();
        rowRes.put("studentName", student.getFullName());

        Optional<Mark> existing = markRepository.findByCourseIdAndStudentId(course.getId(), student.getId());
        Mark mark = existing.orElseGet(() -> {
            Mark m = new Mark();
            m.setCourse(course);
            m.setStudent(student);
            return m;
        });

        try {
            if (hasNum(values.get("quiz"))) mark.setQuiz(new BigDecimal(values.get("quiz").trim()));
            if (hasNum(values.get("assignment"))) mark.setAssignment(new BigDecimal(values.get("assignment").trim()));
            if (hasNum(values.get("midterm"))) mark.setMidterm(new BigDecimal(values.get("midterm").trim()));
            if (hasNum(values.get("final"))) mark.setFinalExam(new BigDecimal(values.get("final").trim()));
            if (hasNum(values.get("presentation"))) mark.setPresentation(new BigDecimal(values.get("presentation").trim()));
            if (hasNum(values.get("attendance"))) mark.setAttendance(new BigDecimal(values.get("attendance").trim()));
            if (values.get("remarks") != null && !values.get("remarks").isBlank()) {
                mark.setRemarks(values.get("remarks").trim());
            }

            GradingUtil.validateAndRecalculate(mark, plan);
            Mark saved = markRepository.save(mark);
            rowRes.put("status", existing.isPresent() ? "UPDATED" : "CREATED");
            rowRes.put("totalMarks", saved.getTotalMarks());
            rowRes.put("letterGrade", saved.getLetterGrade());
        } catch (Exception ex) {
            rowRes.put("status", "REJECTED");
            rowRes.put("error", ex.getMessage());
        }
        return rowRes;
    }

    private boolean hasNum(String s) {
        return s != null && !s.isBlank() && s.trim().matches("-?\\d+(?:\\.\\d+)?");
    }

    private Map<String, Object> buildUploadReport(String courseCode, String mode, int updated, int created, int rejected, List<Map<String, Object>> rows) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("courseCode", courseCode);
        result.put("mode", mode);
        result.put("updated", updated);
        result.put("created", created);
        result.put("rejected", rejected);
        result.put("rows", rows);
        return result;
    }

    public byte[] exportAssessmentExcel(AssessmentTemplate template) throws IOException {
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("Assessment_Rubric");

            Font titleFont = workbook.createFont();
            titleFont.setBold(true);
            titleFont.setFontHeightInPoints((short) 13);

            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerFont.setColor(IndexedColors.WHITE.getIndex());

            CellStyle titleStyle = workbook.createCellStyle();
            titleStyle.setFont(titleFont);

            CellStyle headerStyle = workbook.createCellStyle();
            headerStyle.setFont(headerFont);
            headerStyle.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex());
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);

            Row r0 = sheet.createRow(0);
            Cell c0 = r0.createCell(0);
            c0.setCellValue("DIU Department of Software Engineering — " + template.getTitle());
            c0.setCellStyle(titleStyle);

            Row r1 = sheet.createRow(1);
            r1.createCell(0).setCellValue("Template Code: " + template.getTemplateCode()
                    + " | Course: " + template.getCourseCode()
                    + " | Type: " + template.getAssessmentType()
                    + " | Total Marks: " + template.getTotalMarks()
                    + " | Duration: " + template.getDurationMinutes() + " mins");

            Row r2 = sheet.createRow(2);
            r2.createCell(0).setCellValue("OBE Mapping: " + (template.getObeMapping() != null ? template.getObeMapping() : "N/A"));

            String[] headers = {"Item / Q#", "CO Tag", "Max Marks", "Question / Rubric Criterion"};
            Row headerRow = sheet.createRow(4);
            for (int i = 0; i < headers.length; i++) {
                Cell cell = headerRow.createCell(i);
                cell.setCellValue(headers[i]);
                cell.setCellStyle(headerStyle);
            }

            List<Map<String, Object>> questions = objectMapper.readValue(
                    template.getQuestionsJson(), new TypeReference<>() {});
            int idx = 5;
            for (Map<String, Object> q : questions) {
                Row row = sheet.createRow(idx++);
                row.createCell(0).setCellValue("Q" + q.getOrDefault("qNo", ""));
                row.createCell(1).setCellValue(String.valueOf(q.getOrDefault("co", "")));
                row.createCell(2).setCellValue(String.valueOf(q.getOrDefault("marks", "")));
                row.createCell(3).setCellValue(String.valueOf(q.getOrDefault("question", "")));
            }

            for (int i = 0; i < headers.length; i++) {
                sheet.autoSizeColumn(i);
            }

            workbook.write(out);
            auditService.record("Rahat Uddin Azad", "TEMPLATE_EXPORT_XLSX", "ASSESSMENT_TEMPLATE",
                    template.getTemplateCode(), "Exported XLSX template for " + template.getTemplateCode());
            return out.toByteArray();
        }
    }

    private int findHeaderRow(Sheet sheet) {
        for (int r = 0; r <= Math.min(10, sheet.getLastRowNum()); r++) {
            Row row = sheet.getRow(r);
            if (row == null) continue;
            for (Cell c : row) {
                String val = getStringValue(c);
                if (val != null && val.toLowerCase(Locale.ROOT).contains("student")) {
                    return r;
                }
            }
        }
        return -1;
    }

    private Map<String, Integer> mapColumns(Row headerRow) {
        String[] arr = new String[headerRow.getLastCellNum()];
        for (int i = 0; i < headerRow.getLastCellNum(); i++) {
            arr[i] = getStringValue(headerRow.getCell(i));
        }
        return mapHeaderArray(arr);
    }

    private Map<String, Integer> mapHeaderArray(String[] headers) {
        Map<String, Integer> map = new HashMap<>();
        for (int i = 0; i < headers.length; i++) {
            String val = headers[i];
            if (val == null) continue;
            String k = val.toLowerCase(Locale.ROOT).trim();
            if (k.contains("student") && k.contains("id")) map.put("studentId", i);
            else if (k.contains("quiz")) map.put("quiz", i);
            else if (k.contains("assign")) map.put("assignment", i);
            else if (k.contains("mid")) map.put("midterm", i);
            else if (k.contains("final")) map.put("final", i);
            else if (k.contains("pres")) map.put("presentation", i);
            else if (k.contains("attend")) map.put("attendance", i);
            else if (k.contains("remark") || k.contains("note")) map.put("remarks", i);
        }
        return map;
    }

    private String getArrayVal(String[] cols, Integer idx) {
        if (idx == null || idx < 0 || idx >= cols.length) return null;
        return cols[idx].trim();
    }

    private String getStringValue(Cell cell) {
        if (cell == null) return null;
        DataFormatter fmt = new DataFormatter();
        return fmt.formatCellValue(cell).trim();
    }
}

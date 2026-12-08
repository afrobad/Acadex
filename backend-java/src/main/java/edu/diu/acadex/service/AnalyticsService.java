package edu.diu.acadex.service;

import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import edu.diu.acadex.entity.*;
import edu.diu.acadex.repository.*;
import edu.diu.acadex.security.JwtAuthFilter.AuthPrincipal;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class AnalyticsService {

    private static final Set<String> VALID_ALERT_STATUSES = Set.of("NEW", "REVIEWED", "FOLLOWED_UP");

    private final CourseSectionRepository sectionRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final AttendanceRecordRepository attendanceRepository;
    private final MarkRepository markRepository;
    private final AssessmentRepository assessmentRepository;
    private final AssessmentScoreRepository assessmentScoreRepository;
    private final AssessmentPlanRepository planRepository;
    private final EarlyWarningAlertRepository alertRepository;
    private final MentorAssignmentRepository mentorAssignmentRepository;
    private final AcademicTicketRepository ticketRepository;
    private final EmailOutboxRepository outboxRepository;
    private final StudentRepository studentRepository;
    private final OwnershipService ownershipService;
    private final MailOutboxService mailOutboxService;
    private final AuditService auditService;

    private final double attendanceThreshold;
    private final double declineThreshold;
    private final double gpaDropThreshold;

    public AnalyticsService(CourseSectionRepository sectionRepository,
                            EnrollmentRepository enrollmentRepository,
                            AttendanceRecordRepository attendanceRepository,
                            MarkRepository markRepository,
                            AssessmentRepository assessmentRepository,
                            AssessmentScoreRepository assessmentScoreRepository,
                            AssessmentPlanRepository planRepository,
                            EarlyWarningAlertRepository alertRepository,
                            MentorAssignmentRepository mentorAssignmentRepository,
                            AcademicTicketRepository ticketRepository,
                            EmailOutboxRepository outboxRepository,
                            StudentRepository studentRepository,
                            OwnershipService ownershipService,
                            MailOutboxService mailOutboxService,
                            AuditService auditService,
                            @Value("${acadex.analytics.attendance-threshold:60.0}") double attendanceThreshold,
                            @Value("${acadex.analytics.decline-threshold:15.0}") double declineThreshold,
                            @Value("${acadex.analytics.gpa-drop-threshold:0.50}") double gpaDropThreshold) {
        this.sectionRepository = sectionRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.attendanceRepository = attendanceRepository;
        this.markRepository = markRepository;
        this.assessmentRepository = assessmentRepository;
        this.assessmentScoreRepository = assessmentScoreRepository;
        this.planRepository = planRepository;
        this.alertRepository = alertRepository;
        this.mentorAssignmentRepository = mentorAssignmentRepository;
        this.ticketRepository = ticketRepository;
        this.outboxRepository = outboxRepository;
        this.studentRepository = studentRepository;
        this.ownershipService = ownershipService;
        this.mailOutboxService = mailOutboxService;
        this.auditService = auditService;
        this.attendanceThreshold = attendanceThreshold;
        this.declineThreshold = declineThreshold;
        this.gpaDropThreshold = gpaDropThreshold;
    }

    public List<Map<String, Object>> listAccessibleSections(String semesterFilter) {
        AuthPrincipal p = ownershipService.currentPrincipal();
        List<CourseSection> rawSections = ownershipService.isAdminRole(p)
                ? sectionRepository.findAll()
                : sectionRepository.findByFacultyUserId(p.userId());

        return rawSections.stream()
                .filter(s -> semesterFilter == null || semesterFilter.isBlank() || s.getSemester().equalsIgnoreCase(semesterFilter.trim()))
                .sorted(Comparator.comparing(CourseSection::getId))
                .map(s -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("sectionId", s.getId());
                    m.put("courseCode", s.getCourse().getCode());
                    m.put("courseTitle", s.getCourse().getTitle());
                    m.put("courseType", s.getCourse().getCourseType());
                    m.put("sectionName", s.getSectionName());
                    m.put("batch", s.getBatch());
                    m.put("semester", s.getSemester());
                    m.put("facultyName", s.getFacultyName());
                    m.put("room", s.getRoom());
                    m.put("enrolledCount", enrollmentRepository.findBySectionId(s.getId()).size());
                    return m;
                })
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getSectionAnalytics(Long sectionId, String studentQuery) {
        CourseSection section = requireOwnedSection(sectionId);
        return buildSectionAnalyticsPayload(section, studentQuery, false);
    }

    @Transactional
    public Map<String, Object> evaluateSectionAndSyncAlerts(Long sectionId) {
        CourseSection section = requireOwnedSection(sectionId);
        Map<String, Object> payload = buildSectionAnalyticsPayload(section, null, true);
        AuthPrincipal p = ownershipService.currentPrincipal();
        auditService.record(p != null ? p.username() : "system",
                "ANALYTICS_EVALUATED",
                "COURSE_SECTION",
                String.valueOf(sectionId),
                "Evaluated deterministic FR-03 pre-final rankings and risk alerts for " + section.getCourse().getCode() + " (" + section.getSectionName() + ")");
        return payload;
    }

    @Transactional
    public Map<String, Object> sendAlertEmail(Long alertId, String customMessage) {
        EarlyWarningAlert alert = requireOwnedAlert(alertId);
        Student student = alert.getStudent();
        CourseSection section = alert.getSection();
        Course course = section.getCourse();

        String subject = String.format("[Acadex Early Warning] %s (%s) — Action Required",
                course.getCode(), section.getSectionName());
        String body = (customMessage != null && !customMessage.isBlank())
                ? customMessage.trim()
                : String.format(
                        "Dear %s (%s),\n\nOur academic performance monitoring system flagged an early-warning alert in %s - %s (%s, Sec %s):\n"
                                + "Alert Type: %s\nDetails: %s\nRecommended Next Step: %s\n\n"
                                + "Please schedule a counselling meeting with %s (%s) at your earliest convenience.\n\nRegards,\nAcadex Academic Hub, DIU",
                        student.getFullName(), student.getStudentId(),
                        course.getCode(), course.getTitle(), section.getSemester(), section.getSectionName(),
                        alert.getAlertType(), alert.getMessage(),
                        alert.getRecommendedAction() != null ? alert.getRecommendedAction() : "Meet your course advisor during office hours.",
                        section.getFacultyName(), section.getRoom() != null ? section.getRoom() : "Dept. of SWE");

        EmailOutbox outbox = mailOutboxService.sendOrQueue(student.getEmail(), subject, body);
        alert.setEmailSent(true);
        alert.setEmailSentAt(LocalDateTime.now());
        if ("NEW".equalsIgnoreCase(alert.getStatus())) {
            alert.setStatus("REVIEWED");
        }
        EarlyWarningAlert saved = alertRepository.save(alert);

        AuthPrincipal p = ownershipService.currentPrincipal();
        auditService.record(p != null ? p.username() : "system",
                "EARLY_WARNING_EMAIL_SENT",
                "ALERT",
                String.valueOf(saved.getId()),
                "Dispatched early-warning notice (" + outbox.getStatus() + ") to " + student.getStudentId() + " <" + student.getEmail() + "> for " + course.getCode());

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("alert", toAlertDto(saved));
        res.put("emailOutbox", toOutboxDto(outbox));
        return res;
    }

    @Transactional
    public Map<String, Object> sendSectionWarnings(Long sectionId) {
        CourseSection section = requireOwnedSection(sectionId);
        List<EarlyWarningAlert> alerts = alertRepository.findBySectionIdOrderByCreatedAtDesc(section.getId());
        List<Map<String, Object>> sent = new ArrayList<>();
        for (EarlyWarningAlert alert : alerts) {
            if (!alert.isEmailSent() && !"FOLLOWED_UP".equalsIgnoreCase(alert.getStatus())) {
                sent.add(sendAlertEmail(alert.getId(), null));
            }
        }
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("sectionId", sectionId);
        res.put("emailsSentCount", sent.size());
        res.put("dispatched", sent);
        return res;
    }

    @Transactional
    public Map<String, Object> sendWarningForStudent(Long sectionId, String studentRegId, String customMessage) {
        CourseSection section = requireOwnedSection(sectionId);
        Student student = studentRepository.findByStudentIdIgnoreCase(studentRegId.trim())
                .orElseThrow(() -> new NoSuchElementException("Student not found: " + studentRegId));
        Enrollment enrollment = enrollmentRepository.findByStudentIdAndSectionId(student.getId(), section.getId())
                .orElseThrow(() -> new NoSuchElementException("Student is not enrolled in this section"));

        // Ensure latest evaluation exists so alert is present if rule triggers, or create an explicit faculty warning alert
        buildSectionAnalyticsPayload(section, null, true);
        List<EarlyWarningAlert> alerts = alertRepository.findByStudentIdOrderByCreatedAtDesc(student.getId()).stream()
                .filter(a -> a.getSection().getId().equals(section.getId()))
                .collect(Collectors.toList());

        EarlyWarningAlert targetAlert;
        if (alerts.isEmpty()) {
            targetAlert = new EarlyWarningAlert();
            targetAlert.setEnrollment(enrollment);
            targetAlert.setStudent(student);
            targetAlert.setSection(section);
            targetAlert.setAlertType("FACULTY_ADVISORY");
            targetAlert.setSeverity("MEDIUM");
            targetAlert.setMessage(customMessage != null && !customMessage.isBlank()
                    ? customMessage.trim()
                    : "Faculty early-warning advisory issued for " + section.getCourse().getCode() + ".");
            targetAlert.setRecommendedAction("Schedule an advising check-in with " + section.getFacultyName() + ".");
            targetAlert.setStatus("NEW");
            targetAlert = alertRepository.save(targetAlert);
        } else {
            targetAlert = alerts.get(0);
        }
        return sendAlertEmail(targetAlert.getId(), customMessage);
    }

    @Transactional
    public Map<String, Object> updateAlertStatus(Long alertId, String status, String followUpNote) {
        EarlyWarningAlert alert = requireOwnedAlert(alertId);
        if (status != null && !status.isBlank()) {
            String normalized = status.trim().toUpperCase(Locale.ROOT);
            if (!VALID_ALERT_STATUSES.contains(normalized)) {
                throw new IllegalArgumentException("Alert status must be one of NEW, REVIEWED, or FOLLOWED_UP.");
            }
            alert.setStatus(normalized);
        }
        if (followUpNote != null) {
            alert.setFollowUpNote(followUpNote.trim());
        }
        EarlyWarningAlert saved = alertRepository.save(alert);

        AuthPrincipal p = ownershipService.currentPrincipal();
        auditService.record(p != null ? p.username() : "system",
                "ALERT_UPDATED",
                "ALERT",
                String.valueOf(saved.getId()),
                "Updated early-warning alert status to " + saved.getStatus() + " for " + saved.getStudent().getStudentId());

        return toAlertDto(saved);
    }

    @Transactional
    public Map<String, Object> createTicketFromAlert(Long alertId) {
        EarlyWarningAlert alert = requireOwnedAlert(alertId);
        Student student = alert.getStudent();
        CourseSection section = alert.getSection();

        AcademicTicket ticket = new AcademicTicket();
        ticket.setTicketCode("TKT-WARN-" + alert.getId() + "-" + (System.currentTimeMillis() % 10000));
        ticket.setStudent(student);
        ticket.setStudentName(student.getFullName());
        ticket.setStudentRegId(student.getStudentId());
        ticket.setCourseCode(section.getCourse().getCode());
        ticket.setCategory("COUNSELLING");
        ticket.setSubject("Early Warning Follow-Up: " + section.getCourse().getCode() + " (" + alert.getAlertType() + ")");
        ticket.setDescription(alert.getMessage() + "\nRecommended Action: "
                + (alert.getRecommendedAction() != null ? alert.getRecommendedAction() : "Mandatory academic advising."));
        ticket.setPriority("HIGH");
        ticket.setStatus("IN_REVIEW");
        ticket.setFacultyRemark("Created directly from FR-03 Early Warning Alert #" + alert.getId());
        AcademicTicket savedTicket = ticketRepository.save(ticket);

        alert.setStatus("FOLLOWED_UP");
        String existingNote = alert.getFollowUpNote() != null && !alert.getFollowUpNote().isBlank()
                ? alert.getFollowUpNote() + " | "
                : "";
        alert.setFollowUpNote(existingNote + "Linked Counselling Ticket: " + savedTicket.getTicketCode());
        alertRepository.save(alert);

        AuthPrincipal p = ownershipService.currentPrincipal();
        auditService.record(p != null ? p.username() : "system",
                "WARNING_TICKET_CREATED",
                "TICKET",
                savedTicket.getTicketCode(),
                "Created counselling ticket " + savedTicket.getTicketCode() + " from early-warning alert #" + alert.getId());

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("ticket", Map.of(
                "id", savedTicket.getId(),
                "ticketCode", savedTicket.getTicketCode(),
                "studentRegId", savedTicket.getStudentRegId(),
                "courseCode", savedTicket.getCourseCode(),
                "subject", savedTicket.getSubject(),
                "status", savedTicket.getStatus()
        ));
        res.put("alert", toAlertDto(alert));
        return res;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getSectionEmailOutbox(Long sectionId) {
        CourseSection section = requireOwnedSection(sectionId);
        Set<String> studentEmails = enrollmentRepository.findBySectionId(section.getId()).stream()
                .map(e -> e.getStudent().getEmail().toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());

        return outboxRepository.findAllByOrderByCreatedAtDesc().stream()
                .filter(o -> studentEmails.contains(o.getRecipientEmail().toLowerCase(Locale.ROOT))
                        && o.getSubject().contains(section.getCourse().getCode()))
                .limit(25)
                .map(this::toOutboxDto)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getMentorAdvisees() {
        AuthPrincipal p = ownershipService.currentPrincipal();
        List<MentorAssignment> assignments = mentorAssignmentRepository.findByMentorUserId(p.userId());
        List<Map<String, Object>> advisees = new ArrayList<>();

        for (MentorAssignment ma : assignments) {
            Student student = ma.getStudent();
            List<Enrollment> enrollments = enrollmentRepository.findByStudentId(student.getId());
            List<Map<String, Object>> courseSummaries = new ArrayList<>();
            int riskCount = 0;

            for (Enrollment e : enrollments) {
                if ("COMPLETED".equalsIgnoreCase(e.getStatus())) continue;
                Map<String, Object> sectionData = buildSectionAnalyticsPayload(e.getSection(), null, false);
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> rows = (List<Map<String, Object>>) sectionData.get("students");
                rows.stream()
                        .filter(r -> student.getId().equals(((Number) r.get("studentId")).longValue()))
                        .findFirst()
                        .ifPresent(r -> {
                            Map<String, Object> cs = new LinkedHashMap<>(r);
                            cs.put("sectionId", e.getSection().getId());
                            cs.put("courseCode", e.getCourse().getCode());
                            cs.put("courseTitle", e.getCourse().getTitle());
                            cs.put("sectionName", e.getSection().getSectionName());
                            cs.put("semester", e.getSemester());
                            cs.put("facultyName", e.getSection().getFacultyName());
                            courseSummaries.add(cs);
                        });
            }
            for (Map<String, Object> cs : courseSummaries) {
                if ("AT_RISK".equals(cs.get("riskStatus"))) riskCount++;
            }

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("studentId", student.getId());
            item.put("studentRegId", student.getStudentId());
            item.put("fullName", student.getFullName());
            item.put("email", student.getEmail());
            item.put("batch", student.getBatch());
            item.put("section", student.getSection());
            item.put("advisorNotes", ma.getNotes());
            item.put("riskCoursesCount", riskCount);
            item.put("overallStatus", riskCount > 0 ? "AT_RISK" : "ON_TRACK");
            item.put("courses", courseSummaries);
            advisees.add(item);
        }

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("mentorName", p.fullName());
        res.put("adviseeCount", advisees.size());
        res.put("atRiskAdviseesCount", advisees.stream().filter(a -> "AT_RISK".equals(a.get("overallStatus"))).count());
        res.put("advisees", advisees);
        return res;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getStudentMyProgress() {
        AuthPrincipal p = ownershipService.currentPrincipal();
        Student student = studentRepository.findByUserId(p.userId())
                .orElseThrow(() -> new NoSuchElementException("Student profile not found"));

        List<Enrollment> enrollments = enrollmentRepository.findByStudentId(student.getId());
        List<Map<String, Object>> currentCourses = new ArrayList<>();
        List<Map<String, Object>> historicalCourses = new ArrayList<>();

        for (Enrollment e : enrollments) {
            if ("COMPLETED".equalsIgnoreCase(e.getStatus())) {
                Map<String, Object> h = new LinkedHashMap<>();
                h.put("courseCode", e.getCourse().getCode());
                h.put("courseTitle", e.getCourse().getTitle());
                h.put("semester", e.getSemester());
                h.put("gradePoint", e.getGradePoint());
                h.put("letterGrade", e.getLetterGrade());
                historicalCourses.add(h);
                continue;
            }
            Map<String, Object> secPayload = buildSectionAnalyticsPayload(e.getSection(), null, false);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> secStudents = (List<Map<String, Object>>) secPayload.get("students");
            long rankedPeersCount = secStudents.stream().filter(r -> r.get("rank") != null).count();

            secStudents.stream()
                    .filter(r -> student.getId().equals(((Number) r.get("studentId")).longValue()))
                    .findFirst()
                    .ifPresent(r -> {
                        Map<String, Object> c = new LinkedHashMap<>(r);
                        c.put("courseCode", e.getCourse().getCode());
                        c.put("courseTitle", e.getCourse().getTitle());
                        c.put("courseType", e.getCourse().getCourseType());
                        c.put("sectionName", e.getSection().getSectionName());
                        c.put("semester", e.getSemester());
                        c.put("finalPending", secPayload.get("finalPending"));
                        c.put("rankedCohortSize", rankedPeersCount);
                        currentCourses.add(c);
                    });
        }

        List<Map<String, Object>> myAlerts = alertRepository.findByStudentIdOrderByCreatedAtDesc(student.getId())
                .stream()
                .map(this::toAlertDto)
                .collect(Collectors.toList());

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("student", Map.of(
                "id", student.getId(),
                "studentId", student.getStudentId(),
                "fullName", student.getFullName(),
                "email", student.getEmail(),
                "batch", student.getBatch(),
                "section", student.getSection()
        ));
        res.put("currentCourses", currentCourses);
        res.put("semesterHistory", historicalCourses);
        res.put("alerts", myAlerts);
        return res;
    }

    @Transactional(readOnly = true)
    public byte[] exportSectionExcel(Long sectionId) {
        CourseSection section = requireOwnedSection(sectionId);
        Map<String, Object> payload = buildSectionAnalyticsPayload(section, null, false);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) payload.get("students");

        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("Performance Tracker");
            CellStyle headerStyle = wb.createCellStyle();
            org.apache.poi.ss.usermodel.Font headerFont = wb.createFont();
            headerFont.setBold(true);
            headerStyle.setFont(headerFont);

            Row titleRow = sheet.createRow(0);
            titleRow.createCell(0).setCellValue("Acadex FR-03 Section Performance Report — "
                    + section.getCourse().getCode() + " (" + section.getSectionName() + ", " + section.getSemester() + ")");
            Row subRow = sheet.createRow(1);
            subRow.createCell(0).setCellValue("Faculty: " + section.getFacultyName()
                    + " | Final Pending: " + payload.get("finalPending")
                    + " | Class Avg Pre-Final: " + payload.get("classAveragePreFinalPct") + "%"
                    + " | Attendance Threshold: " + attendanceThreshold + "%");

            String[] cols = {"Rank", "Student ID", "Full Name", "Pre-Final Score", "Pre-Final Max", "Pre-Final %", "Est. Grade", "Attendance %", "Risk Status", "Risk Flags"};
            Row header = sheet.createRow(3);
            for (int i = 0; i < cols.length; i++) {
                Cell cell = header.createCell(i);
                cell.setCellValue(cols[i]);
                cell.setCellStyle(headerStyle);
            }

            int rIdx = 4;
            for (Map<String, Object> s : rows) {
                Row row = sheet.createRow(rIdx++);
                row.createCell(0).setCellValue(String.valueOf(s.get("rankDisplay")));
                row.createCell(1).setCellValue(String.valueOf(s.get("studentRegId")));
                row.createCell(2).setCellValue(String.valueOf(s.get("fullName")));
                row.createCell(3).setCellValue(s.get("preFinalScore") != null ? String.valueOf(s.get("preFinalScore")) : "N/A");
                row.createCell(4).setCellValue(s.get("preFinalMax") != null ? String.valueOf(s.get("preFinalMax")) : "N/A");
                row.createCell(5).setCellValue(s.get("preFinalPercentage") != null ? s.get("preFinalPercentage") + "%" : "N/A");
                row.createCell(6).setCellValue(String.valueOf(s.get("estimatedLetterGrade")));
                row.createCell(7).setCellValue(s.get("attendancePercentage") != null ? s.get("attendancePercentage") + "%" : "N/A");
                row.createCell(8).setCellValue(String.valueOf(s.get("riskStatus")));
                row.createCell(9).setCellValue(String.valueOf(s.get("riskSummary")));
            }
            for (int i = 0; i < cols.length; i++) sheet.autoSizeColumn(i);
            wb.write(out);
            return out.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to generate Excel analytics report: " + ex.getMessage(), ex);
        }
    }

    @Transactional(readOnly = true)
    public byte[] exportSectionPdf(Long sectionId) {
        CourseSection section = requireOwnedSection(sectionId);
        Map<String, Object> payload = buildSectionAnalyticsPayload(section, null, false);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) payload.get("students");

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(PageSize.A4.rotate(), 28, 28, 28, 28);
            PdfWriter.getInstance(doc, out);
            doc.open();

            Font titleFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 15, new Color(11, 41, 38));
            Font subFont = FontFactory.getFont(FontFactory.HELVETICA, 10, Color.DARK_GRAY);
            Font thFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, Color.WHITE);
            Font tdFont = FontFactory.getFont(FontFactory.HELVETICA, 9, Color.BLACK);

            doc.add(new Paragraph("Acadex Student Performance & Early Warning Report (FR-03)", titleFont));
            doc.add(new Paragraph(String.format("%s — %s | Section %s | %s | Faculty: %s",
                    section.getCourse().getCode(), section.getCourse().getTitle(),
                    section.getSectionName(), section.getSemester(), section.getFacultyName()), subFont));
            doc.add(new Paragraph(String.format("Pre-Final Class Avg: %s%% | Avg Attendance: %s%% | At-Risk Students: %s | Final Exam Pending: %s",
                    payload.get("classAveragePreFinalPct"), payload.get("classAverageAttendancePct"),
                    payload.get("atRiskCount"), payload.get("finalPending")), subFont));
            doc.add(new Paragraph(" "));

            PdfPTable table = new PdfPTable(new float[]{1.1f, 1.8f, 2.6f, 1.5f, 1.3f, 1.3f, 1.4f, 1.7f, 2.8f});
            table.setWidthPercentage(100);
            String[] headers = {"Rank", "Student ID", "Student Name", "Pre-Final", "Pre-Final %", "Est. Grade", "Attendance", "Status", "Risk Summary"};
            for (String h : headers) {
                PdfPCell cell = new PdfPCell(new Phrase(h, thFont));
                cell.setBackgroundColor(new Color(11, 41, 38));
                cell.setPadding(6);
                cell.setHorizontalAlignment(Element.ALIGN_LEFT);
                table.addCell(cell);
            }
            for (Map<String, Object> s : rows) {
                addPdfCell(table, String.valueOf(s.get("rankDisplay")), tdFont);
                addPdfCell(table, String.valueOf(s.get("studentRegId")), tdFont);
                addPdfCell(table, String.valueOf(s.get("fullName")), tdFont);
                String pf = s.get("preFinalScore") != null
                        ? s.get("preFinalScore") + " / " + s.get("preFinalMax")
                        : "N/A";
                addPdfCell(table, pf, tdFont);
                addPdfCell(table, s.get("preFinalPercentage") != null ? s.get("preFinalPercentage") + "%" : "N/A", tdFont);
                addPdfCell(table, String.valueOf(s.get("estimatedLetterGrade")), tdFont);
                addPdfCell(table, s.get("attendancePercentage") != null ? s.get("attendancePercentage") + "%" : "N/A", tdFont);
                addPdfCell(table, String.valueOf(s.get("riskStatus")), tdFont);
                addPdfCell(table, String.valueOf(s.get("riskSummary")), tdFont);
            }
            doc.add(table);
            doc.close();
            return out.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to generate PDF analytics report: " + ex.getMessage(), ex);
        }
    }

    private void addPdfCell(PdfPTable table, String text, Font font) {
        PdfPCell cell = new PdfPCell(new Phrase(text != null ? text : "", font));
        cell.setPadding(5);
        table.addCell(cell);
    }

    private Map<String, Object> buildSectionAnalyticsPayload(CourseSection section, String studentQuery, boolean syncAlertsToDb) {
        Course course = section.getCourse();
        AssessmentPlan plan = planRepository.findByCourseId(course.getId()).orElseGet(AssessmentPlan::new);
        List<Assessment> sectionAssessments = assessmentRepository.findBySectionIdOrderByIdAsc(section.getId());
        boolean sectionFinalPending = sectionAssessments.stream()
                .anyMatch(a -> ("final_exam".equalsIgnoreCase(a.getComponentKey()) || "FINAL_EXAM".equalsIgnoreCase(a.getAssessmentType())) && a.isPending());

        List<Enrollment> enrollments = enrollmentRepository.findBySectionId(section.getId());
        Map<Long, Mark> marksByStudentId = markRepository.findByCourseIdOrderByStudentStudentIdAsc(course.getId()).stream()
                .collect(Collectors.toMap(m -> m.getStudent().getId(), m -> m, (a, b) -> a));

        List<EarlyWarningAlert> existingSectionAlerts = alertRepository.findBySectionIdOrderByCreatedAtDesc(section.getId());
        Map<Long, List<EarlyWarningAlert>> alertsByEnrollment = existingSectionAlerts.stream()
                .collect(Collectors.groupingBy(a -> a.getEnrollment().getId()));

        List<Map<String, Object>> computedStudents = new ArrayList<>();
        boolean anyMarkFinalPending = sectionFinalPending;

        for (Enrollment enrollment : enrollments) {
            Student student = enrollment.getStudent();
            Mark mark = marksByStudentId.get(student.getId());
            if (mark != null && mark.isFinalPending()) {
                anyMarkFinalPending = true;
            }
            boolean isFinalPending = sectionFinalPending || (mark != null && mark.isFinalPending());

            List<AttendanceRecord> attendanceRecords = attendanceRepository.findByEnrollmentIdOrderByClassDateDesc(enrollment.getId());
            List<AssessmentScore> scores = assessmentScoreRepository.findByEnrollmentIdOrderByAssessmentIdAsc(enrollment.getId());

            int totalClasses = attendanceRecords.size();
            int presentCount = (int) attendanceRecords.stream()
                    .filter(ar -> "PRESENT".equalsIgnoreCase(ar.getStatus()) || "LATE".equalsIgnoreCase(ar.getStatus()))
                    .count();
            int absentCount = totalClasses - presentCount;
            Double attendancePct = totalClasses > 0 ? round2((presentCount * 100.0) / totalClasses) : null;

            boolean hasMarksData = mark != null || !scores.isEmpty();
            boolean insufficientData = !hasMarksData && totalClasses == 0;

            Double preFinalEarned = null;
            Double preFinalMax = null;
            Double preFinalPct = null;
            String estLetter = "Insufficient Data";
            Double estGpa = null;
            Map<String, Object> breakdown = new LinkedHashMap<>();

            if (!insufficientData && mark != null) {
                boolean isLabWithLabScores = "LAB".equalsIgnoreCase(course.getCourseType())
                        && (mark.getLabTask().doubleValue() > 0 || mark.getLabReport().doubleValue() > 0
                        || mark.getLabPerformance().doubleValue() > 0 || mark.getLabEvaluation().doubleValue() > 0);

                if (isLabWithLabScores) {
                    double labSum = bd(mark.getLabTask()) + bd(mark.getLabReport()) + bd(mark.getLabPerformance()) + bd(mark.getLabEvaluation());
                    preFinalEarned = round2(labSum);
                    preFinalMax = 100.0;
                    preFinalPct = round2(Math.min(100.0, labSum));
                } else if (isFinalPending) {
                    // Strictly exclude Final-Term from numerator and denominator
                    double maxWithoutFinal = bd(plan.getQuiz()) + bd(plan.getAssignment()) + bd(plan.getMidterm())
                            + bd(plan.getPresentation()) + bd(plan.getAttendance());
                    if (maxWithoutFinal <= 0) maxWithoutFinal = 60.0;
                    double earnedWithoutFinal = bd(mark.getQuiz()) + bd(mark.getAssignment()) + bd(mark.getMidterm())
                            + bd(mark.getPresentation()) + bd(mark.getAttendance());
                    preFinalEarned = round2(earnedWithoutFinal);
                    preFinalMax = round2(maxWithoutFinal);
                    preFinalPct = round2((earnedWithoutFinal * 100.0) / maxWithoutFinal);
                } else {
                    double maxAll = bd(plan.getQuiz()) + bd(plan.getAssignment()) + bd(plan.getMidterm())
                            + bd(plan.getFinalExam()) + bd(plan.getPresentation()) + bd(plan.getAttendance());
                    if (maxAll <= 0) maxAll = 100.0;
                    double earnedAll = bd(mark.getQuiz()) + bd(mark.getAssignment()) + bd(mark.getMidterm())
                            + bd(mark.getFinalExam()) + bd(mark.getPresentation()) + bd(mark.getAttendance());
                    preFinalEarned = round2(earnedAll);
                    preFinalMax = round2(maxAll);
                    preFinalPct = round2((earnedAll * 100.0) / maxAll);
                }
                estLetter = mapLetterGrade(preFinalPct);
                estGpa = mapGpa(preFinalPct);

                breakdown.put("quiz", Map.of("obtained", bd(mark.getQuiz()), "max", bd(plan.getQuiz())));
                breakdown.put("assignment", Map.of("obtained", bd(mark.getAssignment()), "max", bd(plan.getAssignment())));
                breakdown.put("midterm", Map.of("obtained", bd(mark.getMidterm()), "max", bd(plan.getMidterm())));
                breakdown.put("presentation", Map.of("obtained", bd(mark.getPresentation()), "max", bd(plan.getPresentation())));
                breakdown.put("attendance", Map.of("obtained", bd(mark.getAttendance()), "max", bd(plan.getAttendance())));
                breakdown.put("finalExam", Map.of("obtained", bd(mark.getFinalExam()), "max", bd(plan.getFinalExam()), "pending", isFinalPending));
                breakdown.put("labTask", Map.of("obtained", bd(mark.getLabTask()), "max", 25.0));
                breakdown.put("labReport", Map.of("obtained", bd(mark.getLabReport()), "max", 25.0));
                breakdown.put("labPerformance", Map.of("obtained", bd(mark.getLabPerformance()), "max", 25.0));
                breakdown.put("labEvaluation", Map.of("obtained", bd(mark.getLabEvaluation()), "max", 25.0));
            } else if (!insufficientData && !scores.isEmpty()) {
                // Compute directly from non-pending assessment scores
                double sumEarned = 0.0;
                double sumMax = 0.0;
                for (AssessmentScore sc : scores) {
                    if (!sc.getAssessment().isPending()) {
                        sumEarned += bd(sc.getObtainedMarks());
                        sumMax += bd(sc.getAssessment().getTotalMarks());
                    }
                }
                if (sumMax > 0) {
                    preFinalEarned = round2(sumEarned);
                    preFinalMax = round2(sumMax);
                    preFinalPct = round2((sumEarned * 100.0) / sumMax);
                    estLetter = mapLetterGrade(preFinalPct);
                    estGpa = mapGpa(preFinalPct);
                }
            }

            // Build chronological assessment timeline & multi-semester history
            List<Map<String, Object>> timeline = scores.stream()
                    .filter(sc -> !sc.getAssessment().isPending() && bd(sc.getAssessment().getTotalMarks()) > 0)
                    .sorted(Comparator.comparing((AssessmentScore sc) -> sc.getAssessment().getHeldDate(),
                            Comparator.nullsLast(Comparator.naturalOrder()))
                            .thenComparing(sc -> sc.getAssessment().getId()))
                    .map(sc -> {
                        double maxM = bd(sc.getAssessment().getTotalMarks());
                        double obt = bd(sc.getObtainedMarks());
                        double pct = round2((obt * 100.0) / maxM);
                        Map<String, Object> pt = new LinkedHashMap<>();
                        pt.put("title", sc.getAssessment().getTitle());
                        pt.put("componentKey", sc.getAssessment().getComponentKey());
                        pt.put("heldDate", sc.getAssessment().getHeldDate() != null ? sc.getAssessment().getHeldDate().toString() : null);
                        pt.put("obtained", obt);
                        pt.put("totalMarks", maxM);
                        pt.put("percentage", pct);
                        return pt;
                    })
                    .collect(Collectors.toList());

            List<Map<String, Object>> semesterHistory = enrollmentRepository.findByStudentId(student.getId()).stream()
                    .filter(en -> !en.getId().equals(enrollment.getId()) && "COMPLETED".equalsIgnoreCase(en.getStatus()))
                    .sorted(Comparator.comparing(Enrollment::getId))
                    .map(en -> {
                        Map<String, Object> sh = new LinkedHashMap<>();
                        sh.put("semester", en.getSemester());
                        sh.put("courseCode", en.getCourse().getCode());
                        sh.put("courseTitle", en.getCourse().getTitle());
                        sh.put("gradePoint", bd(en.getGradePoint()));
                        sh.put("letterGrade", en.getLetterGrade());
                        return sh;
                    })
                    .collect(Collectors.toList());

            Double previousSemesterGpa = semesterHistory.isEmpty() ? null
                    : round2(semesterHistory.stream().mapToDouble(h -> ((Number) h.get("gradePoint")).doubleValue()).average().orElse(0.0));

            // Deterministic Risk Flag Detection (skipped cleanly on Insufficient Data)
            List<String> riskFlags = new ArrayList<>();
            List<String> riskReasons = new ArrayList<>();

            if (!insufficientData) {
                if (attendancePct != null && attendancePct < attendanceThreshold) {
                    riskFlags.add("LOW_ATTENDANCE");
                    riskReasons.add(String.format("Attendance %.1f%% (%d/%d classes) is below %.1f%% threshold",
                            attendancePct, presentCount, totalClasses, attendanceThreshold));
                }

                // Chronological performance drop check
                double maxScoreDrop = computeChronologicalDrop(timeline);
                boolean hasChronoDrop = maxScoreDrop >= declineThreshold;
                boolean hasGpaDrop = previousSemesterGpa != null && estGpa != null && (previousSemesterGpa - estGpa) >= gpaDropThreshold;

                if (hasChronoDrop || hasGpaDrop) {
                    riskFlags.add("DECLINING_PERFORMANCE");
                    if (hasChronoDrop && hasGpaDrop) {
                        riskReasons.add(String.format("Assessment scores dropped by %.1f pts and projected GPA fell %.2f vs prior semester (%.2f -> %.2f)",
                                maxScoreDrop, previousSemesterGpa - estGpa, previousSemesterGpa, estGpa));
                    } else if (hasChronoDrop) {
                        riskReasons.add(String.format("Assessment scores dropped by %.1f percentage points (>= %.1f%% rule)",
                                maxScoreDrop, declineThreshold));
                    } else {
                        riskReasons.add(String.format("Projected GPA %.2f dropped >= %.2f from prior semester %.2f",
                                estGpa, gpaDropThreshold, previousSemesterGpa));
                    }
                }
            }

            if (syncAlertsToDb) {
                syncDeterministicAlerts(enrollment, student, section, riskFlags, riskReasons, insufficientData);
            }

            List<EarlyWarningAlert> studentAlerts = alertsByEnrollment.getOrDefault(enrollment.getId(), List.of());
            String riskStatus = insufficientData
                    ? "Insufficient Data"
                    : (!riskFlags.isEmpty() ? "AT_RISK" : "ON_TRACK");

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("enrollmentId", enrollment.getId());
            row.put("studentId", student.getId());
            row.put("studentRegId", student.getStudentId());
            row.put("fullName", student.getFullName());
            row.put("email", student.getEmail());
            row.put("preFinalScore", preFinalEarned);
            row.put("preFinalMax", preFinalMax);
            row.put("preFinalPercentage", preFinalPct);
            row.put("estimatedLetterGrade", estLetter);
            row.put("estimatedGpa", estGpa);
            row.put("previousSemesterGpa", previousSemesterGpa);
            row.put("attendancePercentage", attendancePct);
            row.put("presentCount", presentCount);
            row.put("absentCount", absentCount);
            row.put("totalClasses", totalClasses);
            row.put("componentBreakdown", breakdown);
            row.put("assessmentTimeline", timeline);
            row.put("semesterHistory", semesterHistory);
            row.put("riskStatus", riskStatus);
            row.put("riskFlags", riskFlags);
            row.put("riskSummary", insufficientData
                    ? "Insufficient attendance/assessment data for evaluation"
                    : (riskReasons.isEmpty() ? "Performing within target academic & attendance bands" : String.join("; ", riskReasons)));
            row.put("latestAlertId", studentAlerts.isEmpty() ? null : studentAlerts.get(0).getId());
            row.put("alertStatus", studentAlerts.isEmpty() ? null : studentAlerts.get(0).getStatus());
            row.put("emailSent", studentAlerts.stream().anyMatch(EarlyWarningAlert::isEmailSent));
            computedStudents.add(row);
        }

        // Rank students strictly on pre-final percentage DESC (ties broken by attendance DESC, studentRegId ASC)
        List<Map<String, Object>> rankedCohort = computedStudents.stream()
                .filter(s -> s.get("preFinalPercentage") != null)
                .sorted((a, b) -> {
                    int cmp = Double.compare(((Number) b.get("preFinalPercentage")).doubleValue(),
                            ((Number) a.get("preFinalPercentage")).doubleValue());
                    if (cmp != 0) return cmp;
                    double attA = a.get("attendancePercentage") != null ? ((Number) a.get("attendancePercentage")).doubleValue() : 0.0;
                    double attB = b.get("attendancePercentage") != null ? ((Number) b.get("attendancePercentage")).doubleValue() : 0.0;
                    cmp = Double.compare(attB, attA);
                    if (cmp != 0) return cmp;
                    return String.valueOf(a.get("studentRegId")).compareTo(String.valueOf(b.get("studentRegId")));
                })
                .collect(Collectors.toList());

        for (int i = 0; i < rankedCohort.size(); i++) {
            int rankNum = i + 1;
            rankedCohort.get(i).put("rank", rankNum);
            rankedCohort.get(i).put("rankDisplay", ordinal(rankNum));
        }

        List<Map<String, Object>> unranked = computedStudents.stream()
                .filter(s -> s.get("preFinalPercentage") == null)
                .peek(s -> {
                    s.put("rank", null);
                    s.put("rankDisplay", "Insufficient Data");
                })
                .collect(Collectors.toList());

        List<Map<String, Object>> orderedAll = new ArrayList<>(rankedCohort);
        orderedAll.addAll(unranked);

        List<Map<String, Object>> filteredStudents = orderedAll;
        if (studentQuery != null && !studentQuery.isBlank()) {
            String q = studentQuery.trim().toLowerCase(Locale.ROOT);
            filteredStudents = orderedAll.stream()
                    .filter(s -> String.valueOf(s.get("studentRegId")).toLowerCase(Locale.ROOT).contains(q)
                            || String.valueOf(s.get("fullName")).toLowerCase(Locale.ROOT).contains(q))
                    .collect(Collectors.toList());
        }

        // Aggregate KPIs across whole section (unaffected by search filter)
        double avgPreFinal = round2(rankedCohort.stream()
                .mapToDouble(s -> ((Number) s.get("preFinalPercentage")).doubleValue())
                .average().orElse(0.0));
        double avgAttendance = round2(orderedAll.stream()
                .filter(s -> s.get("attendancePercentage") != null)
                .mapToDouble(s -> ((Number) s.get("attendancePercentage")).doubleValue())
                .average().orElse(0.0));
        long atRiskCount = orderedAll.stream().filter(s -> "AT_RISK".equals(s.get("riskStatus"))).count();
        long insufficientCount = orderedAll.stream().filter(s -> "Insufficient Data".equals(s.get("riskStatus"))).count();

        List<EarlyWarningAlert> freshAlerts = alertRepository.findBySectionIdOrderByCreatedAtDesc(section.getId());
        List<Map<String, Object>> alertDtos = freshAlerts.stream().map(this::toAlertDto).collect(Collectors.toList());

        Map<String, Object> distribution = new LinkedHashMap<>();
        distribution.put("onTrack", orderedAll.stream().filter(s -> "ON_TRACK".equals(s.get("riskStatus"))).count());
        distribution.put("atRisk", atRiskCount);
        distribution.put("insufficientData", insufficientCount);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("sectionId", section.getId());
        result.put("courseCode", course.getCode());
        result.put("courseTitle", course.getTitle());
        result.put("courseType", course.getCourseType());
        result.put("sectionName", section.getSectionName());
        result.put("batch", section.getBatch());
        result.put("semester", section.getSemester());
        result.put("facultyName", section.getFacultyName());
        result.put("finalPending", anyMarkFinalPending);
        result.put("thresholds", Map.of(
                "attendanceThreshold", attendanceThreshold,
                "declineThreshold", declineThreshold,
                "gpaDropThreshold", gpaDropThreshold
        ));
        result.put("enrolledCount", orderedAll.size());
        result.put("evaluatedCount", rankedCohort.size());
        result.put("insufficientDataCount", insufficientCount);
        result.put("classAveragePreFinalPct", avgPreFinal);
        result.put("classAverageAttendancePct", avgAttendance);
        result.put("atRiskCount", atRiskCount);
        result.put("activeAlertsCount", alertDtos.stream().filter(a -> !"FOLLOWED_UP".equals(a.get("status"))).count());
        result.put("distribution", distribution);
        result.put("students", filteredStudents);
        result.put("alerts", alertDtos);
        return result;
    }

    private void syncDeterministicAlerts(Enrollment enrollment, Student student, CourseSection section,
                                         List<String> riskFlags, List<String> riskReasons, boolean insufficientData) {
        if (insufficientData) {
            return;
        }
        for (int i = 0; i < riskFlags.size(); i++) {
            String flagType = riskFlags.get(i);
            String reason = riskReasons.get(i);
            List<EarlyWarningAlert> existing = alertRepository.findByEnrollmentIdAndAlertType(enrollment.getId(), flagType);
            if (existing.isEmpty()) {
                EarlyWarningAlert alert = new EarlyWarningAlert();
                alert.setEnrollment(enrollment);
                alert.setStudent(student);
                alert.setSection(section);
                alert.setAlertType(flagType);
                alert.setSeverity("HIGH");
                alert.setMessage(reason);
                alert.setRecommendedAction("LOW_ATTENDANCE".equals(flagType)
                        ? "Send attendance warning email and schedule advisor check-in."
                        : "Schedule pre-final performance review and mentoring follow-up.");
                alert.setStatus("NEW");
                alertRepository.save(alert);
            } else {
                EarlyWarningAlert current = existing.get(0);
                if (!"FOLLOWED_UP".equalsIgnoreCase(current.getStatus())) {
                    current.setMessage(reason);
                    alertRepository.save(current);
                }
            }
        }
    }

    private double computeChronologicalDrop(List<Map<String, Object>> timeline) {
        if (timeline.size() < 2) return 0.0;
        int split = Math.max(1, timeline.size() / 2);
        double earlyAvg = timeline.subList(0, split).stream()
                .mapToDouble(t -> ((Number) t.get("percentage")).doubleValue())
                .average().orElse(0.0);
        double recentAvg = timeline.subList(split, timeline.size()).stream()
                .mapToDouble(t -> ((Number) t.get("percentage")).doubleValue())
                .average().orElse(0.0);
        return round2(Math.max(0.0, earlyAvg - recentAvg));
    }

    private CourseSection requireOwnedSection(Long sectionId) {
        CourseSection section = sectionRepository.findById(sectionId)
                .orElseThrow(() -> new NoSuchElementException("Section not found"));
        AuthPrincipal p = ownershipService.currentPrincipal();
        if (p != null && !ownershipService.isAdminRole(p)
                && !Objects.equals(section.getFacultyUserId(), p.userId())) {
            throw new NoSuchElementException("Section not found");
        }
        return section;
    }

    private EarlyWarningAlert requireOwnedAlert(Long alertId) {
        EarlyWarningAlert alert = alertRepository.findById(alertId)
                .orElseThrow(() -> new NoSuchElementException("Alert not found"));
        AuthPrincipal p = ownershipService.currentPrincipal();
        if (p != null && !ownershipService.isAdminRole(p)
                && !Objects.equals(alert.getSection().getFacultyUserId(), p.userId())) {
            throw new NoSuchElementException("Alert not found");
        }
        return alert;
    }

    private Map<String, Object> toAlertDto(EarlyWarningAlert a) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", a.getId());
        m.put("enrollmentId", a.getEnrollment().getId());
        m.put("sectionId", a.getSection().getId());
        m.put("courseCode", a.getSection().getCourse().getCode());
        m.put("sectionName", a.getSection().getSectionName());
        m.put("studentId", a.getStudent().getId());
        m.put("studentRegId", a.getStudent().getStudentId());
        m.put("studentName", a.getStudent().getFullName());
        m.put("studentEmail", a.getStudent().getEmail());
        m.put("alertType", a.getAlertType());
        m.put("severity", a.getSeverity());
        m.put("message", a.getMessage());
        m.put("recommendedAction", a.getRecommendedAction());
        m.put("followUpNote", a.getFollowUpNote());
        m.put("emailSent", a.isEmailSent());
        m.put("emailSentAt", a.getEmailSentAt() != null ? a.getEmailSentAt().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME) : null);
        m.put("status", a.getStatus());
        m.put("createdAt", a.getCreatedAt() != null ? a.getCreatedAt().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME) : null);
        return m;
    }

    private Map<String, Object> toOutboxDto(EmailOutbox o) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", o.getId());
        m.put("recipientEmail", o.getRecipientEmail());
        m.put("subject", o.getSubject());
        m.put("body", o.getBody());
        m.put("status", o.getStatus());
        m.put("createdAt", o.getCreatedAt() != null ? o.getCreatedAt().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME) : null);
        return m;
    }

    private static double bd(BigDecimal val) {
        return val != null ? val.doubleValue() : 0.0;
    }

    private static double round2(double v) {
        return BigDecimal.valueOf(v).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }

    private static String ordinal(int n) {
        if (n % 100 >= 11 && n % 100 <= 13) return n + "th";
        return switch (n % 10) {
            case 1 -> n + "st";
            case 2 -> n + "nd";
            case 3 -> n + "rd";
            default -> n + "th";
        };
    }

    private static String mapLetterGrade(double pct) {
        if (pct >= 80) return "A+";
        if (pct >= 75) return "A";
        if (pct >= 70) return "A-";
        if (pct >= 65) return "B+";
        if (pct >= 60) return "B";
        if (pct >= 55) return "B-";
        if (pct >= 50) return "C+";
        if (pct >= 45) return "C";
        if (pct >= 40) return "D";
        return "F";
    }

    private static double mapGpa(double pct) {
        if (pct >= 80) return 4.00;
        if (pct >= 75) return 3.75;
        if (pct >= 70) return 3.50;
        if (pct >= 65) return 3.25;
        if (pct >= 60) return 3.00;
        if (pct >= 55) return 2.75;
        if (pct >= 50) return 2.50;
        if (pct >= 45) return 2.25;
        if (pct >= 40) return 2.00;
        return 0.00;
    }
}

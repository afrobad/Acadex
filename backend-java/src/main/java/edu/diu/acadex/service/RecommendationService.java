package edu.diu.acadex.service;

import edu.diu.acadex.entity.*;
import edu.diu.acadex.repository.*;
import edu.diu.acadex.security.JwtAuthFilter.AuthPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class RecommendationService {

    private static final Set<String> VALID_PURPOSES = Set.of(
            "HIGHER_STUDY", "GRADUATE_STUDY", "SCHOLARSHIP", "INTERNSHIP", "RESEARCH", "JOB", "JOB_APPLICATION");
    private static final Set<String> VALID_STATUSES = Set.of("DRAFT", "APPROVED", "ARCHIVED", "FINALIZED", "REJECTED");

    private final RecommendationLetterRepository recommendationRepository;
    private final StudentRepository studentRepository;
    private final CourseSectionRepository sectionRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final MarkRepository markRepository;
    private final AttendanceRecordRepository attendanceRepository;
    private final AIService aiService;
    private final OwnershipService ownershipService;
    private final PdfService pdfService;
    private final AuditService auditService;

    public RecommendationService(RecommendationLetterRepository recommendationRepository,
                                 StudentRepository studentRepository,
                                 CourseSectionRepository sectionRepository,
                                 EnrollmentRepository enrollmentRepository,
                                 MarkRepository markRepository,
                                 AttendanceRecordRepository attendanceRepository,
                                 AIService aiService,
                                 OwnershipService ownershipService,
                                 PdfService pdfService,
                                 AuditService auditService) {
        this.recommendationRepository = recommendationRepository;
        this.studentRepository = studentRepository;
        this.sectionRepository = sectionRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.markRepository = markRepository;
        this.attendanceRepository = attendanceRepository;
        this.aiService = aiService;
        this.ownershipService = ownershipService;
        this.pdfService = pdfService;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<RecommendationLetter> listOwnedLetters(String statusFilter) {
        AuthPrincipal p = ownershipService.currentPrincipal();
        List<RecommendationLetter> raw = (p != null && ownershipService.isAdminRole(p))
                ? recommendationRepository.findAllByOrderByCreatedAtDesc()
                : recommendationRepository.findByFacultyUserIdOrderByCreatedAtDesc(p != null ? p.userId() : -1L);
        if (statusFilter == null || statusFilter.isBlank() || "ALL".equalsIgnoreCase(statusFilter)) {
            return raw;
        }
        String norm = statusFilter.trim().toUpperCase(Locale.ROOT);
        return raw.stream().filter(l -> norm.equalsIgnoreCase(l.getStatus())).collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public RecommendationLetter getOwnedLetter(Long id) {
        return requireOwnedLetter(id);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> generateDraft(DraftRequest req) {
        if (req == null) throw new IllegalArgumentException("Draft request cannot be empty.");
        Student student = resolveOwnedStudent(req.studentId(), req.studentRegId());
        AuthPrincipal p = ownershipService.currentPrincipal();

        if (req.sectionId() != null) {
            CourseSection sec = sectionRepository.findById(req.sectionId())
                    .orElseThrow(() -> new NoSuchElementException("Section not found"));
            if (p != null && !ownershipService.isAdminRole(p) && !Objects.equals(sec.getFacultyUserId(), p.userId())) {
                throw new NoSuchElementException("Section not found");
            }
        }

        String purpose = normalizePurpose(req.purpose());
        String verifiedSummary = buildVerifiedAcademicSummary(student);
        String facultyName = p != null ? p.fullName() : "Rahat Uddin Azad";

        Map<String, Object> aiRes = aiService.generateRecommendationDraft(
                student.getFullName(),
                student.getStudentId(),
                student.getBatch(),
                student.getSection(),
                purpose,
                req.targetInstitution(),
                req.programName(),
                req.highlightsNotes(),
                verifiedSummary,
                facultyName,
                req.providerOverride()
        );

        Map<String, Object> payload = new LinkedHashMap<>(aiRes);
        payload.put("studentId", student.getId());
        payload.put("studentRegId", student.getStudentId());
        payload.put("studentName", student.getFullName());
        payload.put("sectionId", req.sectionId());
        payload.put("purpose", purpose);
        payload.put("targetInstitution", req.targetInstitution() != null ? req.targetInstitution() : "Target Institution");
        payload.put("programName", req.programName() != null ? req.programName() : purpose.replace('_', ' '));
        payload.put("highlightsNotes", req.highlightsNotes() != null ? req.highlightsNotes() : "");
        payload.put("verifiedAchievements", verifiedSummary);
        return payload;
    }

    @Transactional
    public RecommendationLetter createOrSaveDraft(SaveLetterRequest req) {
        if (req == null) throw new IllegalArgumentException("Letter payload is required.");
        Student student = resolveOwnedStudent(req.studentId(), req.studentRegId());
        AuthPrincipal p = ownershipService.currentPrincipal();

        if (req.sectionId() != null) {
            CourseSection sec = sectionRepository.findById(req.sectionId())
                    .orElseThrow(() -> new NoSuchElementException("Section not found"));
            if (p != null && !ownershipService.isAdminRole(p) && !Objects.equals(sec.getFacultyUserId(), p.userId())) {
                throw new NoSuchElementException("Section not found");
            }
        }

        String text = firstNonBlank(req.finalText(), req.letterBody(), req.draftText());
        if (text.isBlank()) {
            throw new IllegalArgumentException("Recommendation letter text cannot be empty.");
        }

        RecommendationLetter letter = new RecommendationLetter();
        letter.setRefNumber("REC-DRAFT-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT));
        letter.setStudent(student);
        letter.setFacultyUserId(p != null ? p.userId() : 1L);
        letter.setSectionId(req.sectionId());
        letter.setStudentName(student.getFullName());
        letter.setStudentRegId(student.getStudentId());
        letter.setRecipientInstitution(firstNonBlank(req.targetInstitution(), req.recipientInstitution(), "Target Institution"));
        letter.setProgramName(firstNonBlank(req.programName(), normalizePurpose(req.purpose()).replace('_', ' ')));
        letter.setPurpose(normalizePurpose(req.purpose()));
        letter.setAchievements(req.achievements() != null && !req.achievements().isBlank()
                ? req.achievements()
                : buildVerifiedAcademicSummary(student));
        letter.setHighlightsNotes(req.highlightsNotes());
        letter.setFacultyRemarks(req.facultyRemarks() != null ? req.facultyRemarks() : req.highlightsNotes());
        letter.setDraftText(firstNonBlank(req.draftText(), text));
        letter.setFinalText(text);
        letter.setLetterBody(text);
        letter.setStatus("DRAFT");
        letter.setIssuedBy(p != null ? p.fullName() : "Rahat Uddin Azad");

        RecommendationLetter saved = recommendationRepository.save(letter);
        auditService.record(p != null ? p.username() : "system",
                "LETTER_CREATE",
                "RECOMMENDATION_LETTER",
                saved.getRefNumber(),
                "Saved recommendation letter draft " + saved.getRefNumber() + " for " + student.getStudentId());
        return saved;
    }

    @Transactional
    public RecommendationLetter updateLetter(Long id, Map<String, String> body) {
        RecommendationLetter existing = requireOwnedLetter(id);
        if (body.containsKey("recipientInstitution") || body.containsKey("targetInstitution")) {
            String inst = body.getOrDefault("targetInstitution", body.get("recipientInstitution"));
            if (inst != null && !inst.isBlank()) existing.setRecipientInstitution(inst.trim());
        }
        if (body.containsKey("programName") && body.get("programName") != null) {
            existing.setProgramName(body.get("programName").trim());
        }
        if (body.containsKey("purpose") && body.get("purpose") != null) {
            existing.setPurpose(normalizePurpose(body.get("purpose")));
        }
        if (body.containsKey("highlightsNotes")) {
            existing.setHighlightsNotes(body.get("highlightsNotes"));
        }
        if (body.containsKey("facultyRemarks")) {
            existing.setFacultyRemarks(body.get("facultyRemarks"));
        }
        String text = firstNonBlank(body.get("finalText"), body.get("letterBody"));
        if (!text.isBlank()) {
            existing.setFinalText(text);
            existing.setLetterBody(text);
        }
        if (body.containsKey("status") && body.get("status") != null && !body.get("status").isBlank()) {
            String st = body.get("status").trim().toUpperCase(Locale.ROOT);
            if (!VALID_STATUSES.contains(st)) {
                throw new IllegalArgumentException("Invalid status: " + st);
            }
            existing.setStatus(st);
        }

        RecommendationLetter saved = recommendationRepository.save(existing);
        AuthPrincipal p = ownershipService.currentPrincipal();
        auditService.record(p != null ? p.username() : "system",
                "LETTER_PATCH",
                "RECOMMENDATION_LETTER",
                saved.getVerificationCode() != null ? saved.getVerificationCode() : saved.getRefNumber(),
                "Updated recommendation letter #" + id + " (status=" + saved.getStatus() + ")");
        return saved;
    }

    @Transactional
    public RecommendationLetter approveLetter(Long id, String finalTextOverride) {
        RecommendationLetter existing = requireOwnedLetter(id);
        if (finalTextOverride != null && finalTextOverride.isBlank()) {
            throw new IllegalArgumentException("Final recommendation letter text cannot be empty before approval.");
        }
        String text = firstNonBlank(finalTextOverride, existing.getFinalText(), existing.getLetterBody());
        if (text.isBlank()) {
            throw new IllegalArgumentException("Final recommendation letter text cannot be empty before approval.");
        }

        existing.setFinalText(text);
        existing.setLetterBody(text);
        existing.setStatus("APPROVED");
        if (existing.getApprovedAt() == null) {
            existing.setApprovedAt(LocalDateTime.now());
        }
        if (existing.getVerificationCode() == null || existing.getVerificationCode().isBlank()) {
            String token = "REC-DIU-" + LocalDateTime.now().getYear() + "-"
                    + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase(Locale.ROOT);
            existing.setVerificationCode(token);
            existing.setRefNumber(token);
        }

        RecommendationLetter saved = recommendationRepository.save(existing);
        AuthPrincipal p = ownershipService.currentPrincipal();
        auditService.record(p != null ? p.username() : "system",
                "LETTER_APPROVE",
                "RECOMMENDATION_LETTER",
                saved.getVerificationCode(),
                "Approved recommendation letter for " + saved.getStudentRegId() + " with verification code " + saved.getVerificationCode());
        return saved;
    }

    @Transactional
    public ExportPayload exportLetter(Long id, String format) {
        RecommendationLetter letter = requireOwnedLetter(id);
        AuthPrincipal p = ownershipService.currentPrincipal();
        String fmt = (format != null && "txt".equalsIgnoreCase(format.trim())) ? "txt" : "pdf";

        if ("txt".equals(fmt)) {
            String code = letter.getVerificationCode() != null ? letter.getVerificationCode() : letter.getRefNumber();
            String content = "DAFFODIL INTERNATIONAL UNIVERSITY (DIU) - DEPT. OF SOFTWARE ENGINEERING\n"
                    + "Verification Code: " + code + " | Status: " + letter.getStatus() + "\n"
                    + "Candidate: " + letter.getStudentName() + " (" + letter.getStudentRegId() + ")\n"
                    + "Target: " + letter.getProgramName() + " at " + letter.getRecipientInstitution() + "\n"
                    + "--------------------------------------------------------------------\n\n"
                    + firstNonBlank(letter.getFinalText(), letter.getLetterBody(), letter.getDraftText()) + "\n";
            auditService.record(p != null ? p.username() : "system", "LETTER_EXPORT_TXT", "RECOMMENDATION_LETTER",
                    code, "Exported TXT recommendation letter " + code);
            return new ExportPayload(code + "_" + letter.getStudentRegId() + ".txt", "text/plain",
                    content.getBytes(StandardCharsets.UTF_8));
        }

        byte[] pdfBytes = pdfService.exportRecommendationPdf(letter);
        String code = letter.getVerificationCode() != null ? letter.getVerificationCode() : letter.getRefNumber();
        auditService.record(p != null ? p.username() : "system", "LETTER_EXPORT", "RECOMMENDATION_LETTER",
                code, "Exported PDF recommendation letter " + code);
        return new ExportPayload(code + "_" + letter.getStudentRegId() + ".pdf", "application/pdf", pdfBytes);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> verifyByCode(String code) {
        String clean = code != null ? code.trim() : "";
        RecommendationLetter letter = recommendationRepository.findByVerificationCodeIgnoreCase(clean)
                .or(() -> recommendationRepository.findByRefNumberIgnoreCase(clean))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Invalid verification code: " + code));

        boolean isApproved = "APPROVED".equalsIgnoreCase(letter.getStatus()) || "FINALIZED".equalsIgnoreCase(letter.getStatus());
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("valid", isApproved);
        res.put("verificationCode", letter.getVerificationCode() != null ? letter.getVerificationCode() : letter.getRefNumber());
        res.put("status", letter.getStatus());
        res.put("studentName", letter.getStudentName());
        res.put("studentRegId", letter.getStudentRegId());
        res.put("recipientInstitution", letter.getRecipientInstitution());
        res.put("programName", letter.getProgramName());
        res.put("purpose", letter.getPurpose());
        res.put("issuedBy", letter.getIssuedBy());
        res.put("department", "Department of Software Engineering, DIU");
        res.put("approvedAt", letter.getApprovedAt());
        res.put("createdAt", letter.getCreatedAt());
        return res;
    }

    private String buildVerifiedAcademicSummary(Student student) {
        List<Enrollment> enrollments = enrollmentRepository.findByStudentId(student.getId());
        List<Mark> marks = markRepository.findByStudentId(student.getId());
        Map<Long, Mark> markByCourse = marks.stream()
                .collect(Collectors.toMap(m -> m.getCourse().getId(), m -> m, (a, b) -> a));

        if (enrollments.isEmpty() && marks.isEmpty()) {
            return "Registered student in Department of Software Engineering; no course assessments recorded yet.";
        }

        List<String> lines = new ArrayList<>();
        for (Enrollment e : enrollments) {
            Course c = e.getCourse();
            List<AttendanceRecord> att = attendanceRepository.findByEnrollmentIdOrderByClassDateDesc(e.getId());
            String attStr = "";
            if (!att.isEmpty()) {
                long present = att.stream().filter(a -> "PRESENT".equalsIgnoreCase(a.getStatus()) || "LATE".equalsIgnoreCase(a.getStatus())).count();
                double pct = Math.round((present * 1000.0) / att.size()) / 10.0;
                attStr = String.format(", Attendance %.1f%% (%d/%d)", pct, present, att.size());
            }

            if ("COMPLETED".equalsIgnoreCase(e.getStatus())) {
                lines.add(String.format("- %s (%s, %s): Completed, Grade %s (GP %s)%s",
                        c.getCode(), c.getTitle(), e.getSemester(), e.getLetterGrade(), e.getGradePoint(), attStr));
            } else {
                Mark m = markByCourse.get(c.getId());
                if (m != null) {
                    if (m.isFinalPending()) {
                        lines.add(String.format("- %s (%s, %s): Pre-final %s/60 (Final-Term pending)%s",
                                c.getCode(), c.getTitle(), e.getSemester(), m.getTotalMarks(), attStr));
                    } else {
                        lines.add(String.format("- %s (%s, %s): Total %s/100, Grade %s (GP %s)%s",
                                c.getCode(), c.getTitle(), e.getSemester(), m.getTotalMarks(), m.getLetterGrade(), m.getGradePoint(), attStr));
                    }
                } else {
                    lines.add(String.format("- %s (%s, %s): Enrolled (assessments/marks pending)%s",
                            c.getCode(), c.getTitle(), e.getSemester(), attStr));
                }
            }
        }
        return String.join("\n", lines);
    }

    private Student resolveOwnedStudent(Long studentId, String studentRegId) {
        Student student;
        if (studentId != null) {
            student = studentRepository.findById(studentId)
                    .orElseThrow(() -> new NoSuchElementException("Student not found"));
        } else if (studentRegId != null && !studentRegId.isBlank()) {
            student = studentRepository.findByStudentIdIgnoreCase(studentRegId.trim())
                    .orElseThrow(() -> new NoSuchElementException("Student not found"));
        } else {
            throw new IllegalArgumentException("Student ID is required.");
        }
        ownershipService.requireOwnedStudent(student);
        return student;
    }

    private RecommendationLetter requireOwnedLetter(Long id) {
        RecommendationLetter letter = recommendationRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Recommendation letter not found"));
        AuthPrincipal p = ownershipService.currentPrincipal();
        if (p != null && !ownershipService.isAdminRole(p)
                && !Objects.equals(letter.getFacultyUserId(), p.userId())) {
            throw new NoSuchElementException("Recommendation letter not found");
        }
        return letter;
    }

    private String normalizePurpose(String raw) {
        if (raw == null || raw.isBlank()) return "HIGHER_STUDY";
        String up = raw.trim().toUpperCase(Locale.ROOT);
        if (!VALID_PURPOSES.contains(up)) {
            throw new IllegalArgumentException("Invalid purpose '" + raw + "'. Allowed: HIGHER_STUDY, SCHOLARSHIP, INTERNSHIP, RESEARCH, JOB.");
        }
        return up;
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) return v.trim();
        }
        return "";
    }

    public record DraftRequest(
            Long studentId,
            String studentRegId,
            Long sectionId,
            String purpose,
            String targetInstitution,
            String programName,
            String highlightsNotes,
            String providerOverride
    ) {}

    public record SaveLetterRequest(
            Long studentId,
            String studentRegId,
            Long sectionId,
            String purpose,
            String targetInstitution,
            String recipientInstitution,
            String programName,
            String achievements,
            String highlightsNotes,
            String facultyRemarks,
            String draftText,
            String finalText,
            String letterBody
    ) {}

    public record ExportPayload(String filename, String contentType, byte[] bytes) {}
}

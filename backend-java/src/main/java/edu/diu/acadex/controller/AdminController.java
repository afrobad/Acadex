package edu.diu.acadex.controller;

import edu.diu.acadex.entity.*;
import edu.diu.acadex.repository.*;
import edu.diu.acadex.service.AuditService;
import edu.diu.acadex.service.MailOutboxService;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final StudentRepository studentRepository;
    private final AppUserRepository userRepository;
    private final CourseSectionRepository sectionRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final EmailOutboxRepository outboxRepository;
    private final AuditService auditService;
    private final MailOutboxService mailOutboxService;

    public AdminController(StudentRepository studentRepository,
                           AppUserRepository userRepository,
                           CourseSectionRepository sectionRepository,
                           EnrollmentRepository enrollmentRepository,
                           EmailOutboxRepository outboxRepository,
                           AuditService auditService,
                           MailOutboxService mailOutboxService) {
        this.studentRepository = studentRepository;
        this.userRepository = userRepository;
        this.sectionRepository = sectionRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.outboxRepository = outboxRepository;
        this.auditService = auditService;
        this.mailOutboxService = mailOutboxService;
    }

    @GetMapping("/students")
    public List<Map<String, Object>> listAllStudents(@RequestParam(required = false) String q) {
        List<Student> students = (q != null && !q.isBlank())
                ? studentRepository.findByFullNameContainingIgnoreCaseOrStudentIdContainingIgnoreCase(q.trim(), q.trim())
                : studentRepository.findAllByOrderByCreatedAtDesc();

        List<Map<String, Object>> result = new ArrayList<>();
        for (Student s : students) {
            List<Enrollment> enrollments = enrollmentRepository.findByStudentId(s.getId());
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", s.getId());
            item.put("userId", s.getUserId());
            item.put("studentId", s.getStudentId());
            item.put("fullName", s.getFullName());
            item.put("email", s.getEmail());
            item.put("batch", s.getBatch());
            item.put("semester", s.getSemester());
            item.put("section", s.getSection());
            item.put("department", s.getDepartment());
            item.put("newlyRegistered", s.isNewlyRegistered());
            item.put("createdAt", s.getCreatedAt());
            item.put("enrollments", enrollments.stream().map(e -> Map.of(
                    "enrollmentId", e.getId(),
                    "courseCode", e.getCourse().getCode(),
                    "courseTitle", e.getCourse().getTitle(),
                    "sectionName", e.getSection().getSectionName(),
                    "semester", e.getSemester(),
                    "status", e.getStatus()
            )).toList());
            result.add(item);
        }
        return result;
    }

    @GetMapping("/users")
    public List<AppUser> listUsers() {
        return userRepository.findAll();
    }

    @PatchMapping("/users/{id}/roles")
    @Transactional
    public AppUser updateUserRoles(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        AppUser user = userRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("User not found: " + id));
        @SuppressWarnings("unchecked")
        List<String> rawRoles = (List<String>) body.get("roles");
        if (rawRoles == null || rawRoles.isEmpty()) {
            throw new IllegalArgumentException("At least one role must be assigned.");
        }
        Set<String> validRoles = Set.of("STUDENT", "FACULTY", "MENTOR", "DEPT_ADMIN", "SYS_ADMIN");
        Set<String> nextRoles = new LinkedHashSet<>();
        for (String r : rawRoles) {
            String upper = r.trim().toUpperCase(Locale.ROOT);
            if (!validRoles.contains(upper)) {
                throw new IllegalArgumentException("Invalid role: " + upper);
            }
            nextRoles.add(upper);
        }
        user.setRoles(nextRoles);
        if (!nextRoles.contains(user.getActiveRole())) {
            user.setActiveRole(nextRoles.iterator().next());
        }
        AppUser saved = userRepository.save(user);
        auditService.record(null, "ADMIN_UPDATE_ROLES", "USER", String.valueOf(saved.getId()),
                "Updated roles for " + saved.getUsername() + " to " + nextRoles);
        return saved;
    }

    @GetMapping("/sections")
    public List<CourseSection> listSections() {
        return sectionRepository.findAll();
    }

    @PostMapping("/sections/assign")
    @Transactional
    public Map<String, Object> assignStudentToSection(@RequestBody AssignSectionRequest req) {
        Student student = (req.studentId() != null)
                ? studentRepository.findById(req.studentId()).orElseThrow(() -> new NoSuchElementException("Student not found"))
                : studentRepository.findByStudentIdIgnoreCase(req.studentRegId().trim())
                        .orElseThrow(() -> new NoSuchElementException("Student not found: " + req.studentRegId()));

        CourseSection section = (req.sectionId() != null)
                ? sectionRepository.findById(req.sectionId()).orElseThrow(() -> new NoSuchElementException("Section not found"))
                : sectionRepository.findAll().stream()
                        .filter(sec -> req.courseCode() != null && sec.getCourse().getCode().equalsIgnoreCase(req.courseCode().trim()))
                        .findFirst()
                        .orElseThrow(() -> new NoSuchElementException("Section not found for course: " + req.courseCode()));

        Optional<Enrollment> existing = enrollmentRepository.findByStudentIdAndSectionId(student.getId(), section.getId());
        if (existing.isPresent()) {
            throw new IllegalArgumentException("Student " + student.getStudentId() + " is already enrolled in " + section.getCourse().getCode() + " (" + section.getSectionName() + ").");
        }

        Enrollment enrollment = new Enrollment();
        enrollment.setStudent(student);
        enrollment.setSection(section);
        enrollment.setCourse(section.getCourse());
        enrollment.setSemester(section.getSemester());
        enrollment.setStatus("ENROLLED");
        Enrollment saved = enrollmentRepository.save(enrollment);

        student.setNewlyRegistered(false);
        student.setSection(section.getSectionName());
        studentRepository.save(student);

        auditService.record(null, "ADMIN_ENROLL_STUDENT", "ENROLLMENT", String.valueOf(saved.getId()),
                "Enrolled " + student.getFullName() + " (" + student.getStudentId() + ") into "
                        + section.getCourse().getCode() + " Section " + section.getSectionName());
        mailOutboxService.sendOrQueue(student.getEmail(),
                "Enrolled in " + section.getCourse().getCode() + " (" + section.getSectionName() + ")",
                "Dear " + student.getFullName() + ", an administrator has enrolled you in "
                        + section.getCourse().getCode() + " - " + section.getCourse().getTitle()
                        + " (Section " + section.getSectionName() + ", Faculty: " + section.getFacultyName() + ").");

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("enrollmentId", saved.getId());
        out.put("studentId", student.getStudentId());
        out.put("studentName", student.getFullName());
        out.put("courseCode", section.getCourse().getCode());
        out.put("sectionName", section.getSectionName());
        out.put("status", saved.getStatus());
        return out;
    }

    @GetMapping("/email-outbox")
    public List<EmailOutbox> listEmailOutbox() {
        return outboxRepository.findAllByOrderByCreatedAtDesc();
    }

    public record AssignSectionRequest(
            Long studentId,
            String studentRegId,
            Long sectionId,
            String courseCode
    ) {}
}

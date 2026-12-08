package edu.diu.acadex.controller;

import edu.diu.acadex.entity.AssessmentPlan;
import edu.diu.acadex.entity.AuditLog;
import edu.diu.acadex.entity.Course;
import edu.diu.acadex.entity.Student;
import edu.diu.acadex.repository.*;
import edu.diu.acadex.service.AuditService;
import edu.diu.acadex.service.OwnershipService;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

@RestController
@RequestMapping("/api")
public class WorkspaceController {

    private final CourseRepository courseRepository;
    private final AssessmentPlanRepository planRepository;
    private final StudentRepository studentRepository;
    private final AcademicTicketRepository ticketRepository;
    private final FacultyTaskRepository taskRepository;
    private final ScheduleSlotRepository scheduleRepository;
    private final RecommendationLetterRepository recommendationRepository;
    private final PolicyDocumentRepository policyRepository;
    private final AssessmentTemplateRepository assessmentRepository;
    private final AuditLogRepository auditLogRepository;
    private final AuditService auditService;
    private final OwnershipService ownershipService;

    public WorkspaceController(CourseRepository courseRepository,
                               AssessmentPlanRepository planRepository,
                               StudentRepository studentRepository,
                               AcademicTicketRepository ticketRepository,
                               FacultyTaskRepository taskRepository,
                               ScheduleSlotRepository scheduleRepository,
                               RecommendationLetterRepository recommendationRepository,
                               PolicyDocumentRepository policyRepository,
                               AssessmentTemplateRepository assessmentRepository,
                               AuditLogRepository auditLogRepository,
                               AuditService auditService,
                               OwnershipService ownershipService) {
        this.courseRepository = courseRepository;
        this.planRepository = planRepository;
        this.studentRepository = studentRepository;
        this.ticketRepository = ticketRepository;
        this.taskRepository = taskRepository;
        this.scheduleRepository = scheduleRepository;
        this.recommendationRepository = recommendationRepository;
        this.policyRepository = policyRepository;
        this.assessmentRepository = assessmentRepository;
        this.auditLogRepository = auditLogRepository;
        this.auditService = auditService;
        this.ownershipService = ownershipService;
    }

    @GetMapping("/workspace/summary")
    public Map<String, Object> getSummary() {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("facultyName", "Rahat Uddin Azad · Faculty");
        summary.put("department", "Department of Software Engineering");
        summary.put("institution", "Daffodil International University (DIU)");
        summary.put("batch", "Batch 42");
        summary.put("section", "B2");
        summary.put("semester", "Fall 2026");
        summary.put("coursesCount", courseRepository.count());
        summary.put("studentsCount", studentRepository.count());
        summary.put("openTicketsCount", ticketRepository.countByStatusIn(List.of("PENDING", "IN_REVIEW", "AWAITING_STUDENT")));
        summary.put("pendingTasksCount", taskRepository.countByStatusNot("DONE"));
        summary.put("scheduleSlotsCount", scheduleRepository.count());
        summary.put("recommendationsCount", recommendationRepository.count());
        summary.put("policiesCount", policyRepository.count());
        summary.put("assessmentsCount", assessmentRepository.count());
        summary.put("recentAudits", auditLogRepository.findTop100ByOrderByCreatedAtDescIdDesc().stream().limit(8).toList());
        return summary;
    }

    @GetMapping("/courses")
    public List<Course> listCourses() {
        var principal = ownershipService.currentPrincipal();
        if (ownershipService.isFacultyRole(principal)) {
            var owned = ownershipService.ownedCourseIds(principal);
            return courseRepository.findAll().stream()
                    .filter(c -> owned.contains(c.getId()) || principal.userId().equals(c.getFacultyUserId()))
                    .toList();
        }
        return courseRepository.findAll();
    }

    @PostMapping("/courses")
    public Course createCourse(@RequestBody Course course) {
        Course saved = courseRepository.save(course);
        planRepository.findByCourseId(saved.getId()).orElseGet(() -> {
            AssessmentPlan plan = new AssessmentPlan();
            plan.setCourse(saved);
            return planRepository.save(plan);
        });
        auditService.record("Rahat Uddin Azad", "COURSE_CREATE", "COURSE", saved.getCode(),
                "Added course " + saved.getCode() + " (" + saved.getSection() + ")");
        return saved;
    }

    @GetMapping("/courses/{code}/plan")
    public AssessmentPlan getAssessmentPlan(@PathVariable String code) {
        Course course = resolveCourseByCodeOrId(code);
        ownershipService.requireOwnedCourse(course);
        return planRepository.findByCourseId(course.getId()).orElseGet(() -> {
            AssessmentPlan plan = new AssessmentPlan();
            plan.setCourse(course);
            return planRepository.save(plan);
        });
    }

    @PostMapping("/courses/{code}/plan")
    public AssessmentPlan saveAssessmentPlan(@PathVariable String code, @RequestBody PlanRequest req) {
        Course course = resolveCourseByCodeOrId(code);
        ownershipService.requireOwnedCourse(course);
        BigDecimal quiz = nonNeg("quiz", req.quiz());
        BigDecimal assignment = nonNeg("assignment", req.assignment());
        BigDecimal midterm = nonNeg("midterm", req.midterm());
        BigDecimal finalExam = nonNeg("finalExam", req.finalExam());
        BigDecimal presentation = nonNeg("presentation", req.presentation());
        BigDecimal attendance = nonNeg("attendance", req.attendance());

        BigDecimal total = quiz.add(assignment).add(midterm).add(finalExam).add(presentation).add(attendance);
        if (total.compareTo(BigDecimal.valueOf(100)) != 0) {
            throw new IllegalArgumentException(
                    "Assessment plan weights must sum to 100.00 (received " + total.toPlainString() + ").");
        }

        AssessmentPlan plan = planRepository.findByCourseId(course.getId()).orElseGet(() -> {
            AssessmentPlan p = new AssessmentPlan();
            p.setCourse(course);
            return p;
        });
        plan.setQuiz(quiz);
        plan.setAssignment(assignment);
        plan.setMidterm(midterm);
        plan.setFinalExam(finalExam);
        plan.setPresentation(presentation);
        plan.setAttendance(attendance);
        AssessmentPlan saved = planRepository.save(plan);

        auditService.record("Rahat Uddin Azad", "PLAN_UPDATE", "ASSESSMENT_PLAN", course.getCode(),
                String.format("Updated assessment plan for %s (Q=%s, A=%s, M=%s, F=%s, P=%s, Att=%s)",
                        course.getCode(), quiz, assignment, midterm, finalExam, presentation, attendance));
        return saved;
    }

    @GetMapping("/students")
    public List<Student> listStudents(@RequestParam(required = false) String q) {
        List<Student> list = (q != null && !q.isBlank())
                ? studentRepository.findByFullNameContainingIgnoreCaseOrStudentIdContainingIgnoreCase(q.trim(), q.trim())
                : studentRepository.findAll();
        var principal = ownershipService.currentPrincipal();
        if (ownershipService.isFacultyRole(principal)) {
            var ownedIds = ownershipService.ownedStudentIds(principal);
            return list.stream().filter(s -> ownedIds.contains(s.getId())).toList();
        }
        return list;
    }

    @GetMapping("/students/{studentId}")
    public Student getStudent(@PathVariable String studentId) {
        Student student = studentRepository.findByStudentIdIgnoreCase(studentId.trim())
                .orElseThrow(() -> new NoSuchElementException("Student not found: " + studentId));
        ownershipService.requireOwnedStudent(student);
        return student;
    }

    @PostMapping("/students")
    public Student createStudent(@RequestBody Student student) {
        Student saved = studentRepository.save(student);
        auditService.record("Rahat Uddin Azad", "STUDENT_CREATE", "STUDENT", saved.getStudentId(),
                "Added student " + saved.getFullName() + " (" + saved.getStudentId() + ")");
        return saved;
    }

    @GetMapping("/audit-logs")
    public List<AuditLog> listAuditLogs() {
        return auditLogRepository.findTop100ByOrderByCreatedAtDescIdDesc();
    }

    private Course resolveCourseByCodeOrId(String codeOrId) {
        return courseRepository.findByCodeIgnoreCase(codeOrId.trim())
                .or(() -> {
                    try {
                        return courseRepository.findById(Long.parseLong(codeOrId.trim()));
                    } catch (NumberFormatException e) {
                        return java.util.Optional.empty();
                    }
                })
                .orElseThrow(() -> new NoSuchElementException("Course not found: " + codeOrId));
    }

    private BigDecimal nonNeg(String field, BigDecimal val) {
        if (val == null || val.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Assessment weight '" + field + "' must be >= 0.");
        }
        return val;
    }

    public record PlanRequest(
            BigDecimal quiz,
            BigDecimal assignment,
            BigDecimal midterm,
            BigDecimal finalExam,
            BigDecimal presentation,
            BigDecimal attendance
    ) {}
}

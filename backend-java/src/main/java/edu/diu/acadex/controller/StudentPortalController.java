package edu.diu.acadex.controller;

import edu.diu.acadex.entity.*;
import edu.diu.acadex.repository.*;
import edu.diu.acadex.security.JwtAuthFilter.AuthPrincipal;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.*;

@RestController
@RequestMapping("/api/student")
public class StudentPortalController {

    private final StudentRepository studentRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final AttendanceRecordRepository attendanceRepository;
    private final MarkRepository markRepository;
    private final EarlyWarningAlertRepository alertRepository;
    private final AcademicTicketRepository ticketRepository;

    public StudentPortalController(StudentRepository studentRepository,
                                   EnrollmentRepository enrollmentRepository,
                                   AttendanceRecordRepository attendanceRepository,
                                   MarkRepository markRepository,
                                   EarlyWarningAlertRepository alertRepository,
                                   AcademicTicketRepository ticketRepository) {
        this.studentRepository = studentRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.attendanceRepository = attendanceRepository;
        this.markRepository = markRepository;
        this.alertRepository = alertRepository;
        this.ticketRepository = ticketRepository;
    }

    @GetMapping("/dashboard")
    public Map<String, Object> getStudentDashboard(@AuthenticationPrincipal AuthPrincipal principal) {
        Student student = studentRepository.findByUserId(principal.userId())
                .or(() -> studentRepository.findByStudentIdIgnoreCase(principal.username()))
                .orElseThrow(() -> new NoSuchElementException("Student profile not found for user: " + principal.username()));

        List<Enrollment> enrollments = enrollmentRepository.findByStudentId(student.getId());
        List<Mark> marks = markRepository.findByStudentId(student.getId());
        Map<Long, Mark> markByCourseId = new HashMap<>();
        for (Mark m : marks) {
            markByCourseId.put(m.getCourse().getId(), m);
        }

        List<Map<String, Object>> courseItems = new ArrayList<>();
        int totalClasses = 0;
        int totalPresent = 0;

        for (Enrollment e : enrollments) {
            List<AttendanceRecord> attList = attendanceRepository.findByEnrollmentIdOrderByClassDateDesc(e.getId());
            int classes = attList.size();
            long present = attList.stream().filter(a -> !"ABSENT".equalsIgnoreCase(a.getStatus())).count();
            totalClasses += classes;
            totalPresent += (int) present;
            double attPct = classes == 0 ? 100.0 : Math.round((present * 1000.0) / classes) / 10.0;

            Mark m = markByCourseId.get(e.getCourse().getId());
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("enrollmentId", e.getId());
            item.put("courseCode", e.getCourse().getCode());
            item.put("courseTitle", e.getCourse().getTitle());
            item.put("courseType", e.getCourse().getCourseType());
            item.put("sectionName", e.getSection().getSectionName());
            item.put("semester", e.getSemester());
            item.put("facultyName", e.getSection().getFacultyName());
            item.put("room", e.getSection().getRoom());
            item.put("enrollmentStatus", e.getStatus());
            item.put("attendanceClasses", classes);
            item.put("attendancePresent", present);
            item.put("attendancePct", attPct);
            item.put("totalMarks", m != null ? m.getTotalMarks() : null);
            item.put("letterGrade", m != null ? m.getLetterGrade() : e.getLetterGrade());
            item.put("gradePoint", m != null ? m.getGradePoint() : e.getGradePoint());
            item.put("markDetails", m);
            courseItems.add(item);
        }

        List<EarlyWarningAlert> alerts = alertRepository.findByStudentIdOrderByCreatedAtDesc(student.getId());
        List<AcademicTicket> myTickets = ticketRepository.findAllByOrderByCreatedAtDesc().stream()
                .filter(t -> student.getStudentId().equalsIgnoreCase(t.getStudentRegId()))
                .toList();

        double overallAttPct = totalClasses == 0 ? 100.0 : Math.round((totalPresent * 1000.0) / totalClasses) / 10.0;

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("student", student);
        res.put("enrolledCourses", courseItems);
        res.put("attendanceSummary", Map.of(
                "totalClasses", totalClasses,
                "presentCount", totalPresent,
                "attendancePct", overallAttPct
        ));
        res.put("alerts", alerts);
        res.put("tickets", myTickets);
        return res;
    }
}

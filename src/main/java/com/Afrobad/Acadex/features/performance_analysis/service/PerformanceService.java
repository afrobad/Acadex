package com.Afrobad.Acadex.features.performance_analysis.service;

import com.Afrobad.Acadex.features.authentication.entity.Faculty;
import com.Afrobad.Acadex.features.authentication.repository.FacultyRepository;
import com.Afrobad.Acadex.features.course_registration.entity.Course;
import com.Afrobad.Acadex.features.course_registration.entity.Student;
import com.Afrobad.Acadex.features.course_registration.entity.StudentCourse;
import com.Afrobad.Acadex.features.course_registration.enums.StudentCourseStatus;
import com.Afrobad.Acadex.features.course_registration.repository.StudentRepository;
import com.Afrobad.Acadex.features.performance_analysis.dto.PerformanceDtos.*;
import com.Afrobad.Acadex.features.performance_analysis.entity.CourseAssignment;
import com.Afrobad.Acadex.features.performance_analysis.entity.CoursePerformance;
import com.Afrobad.Acadex.features.performance_analysis.repository.CourseAssignmentRepository;
import com.Afrobad.Acadex.features.performance_analysis.repository.CoursePerformanceRepository;
import com.Afrobad.Acadex.features.performance_analysis.repository.TermEnrollmentRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PerformanceService {

    // ---- thresholds (percent) ------------------------------------------------
    static final int ATTENDANCE_ALERT = 60;
    static final int ATTENDANCE_WATCH = 70;
    static final int SCORE_ALERT = 45;
    static final int SCORE_WATCH = 60;

    private static final Pattern LAB_TITLE = Pattern.compile("\\blab\\b|laboratory", Pattern.CASE_INSENSITIVE);

    private static final List<ComponentInfo> THEORY = List.of(
            new ComponentInfo("quiz1", "Quiz 1"),
            new ComponentInfo("quiz2", "Quiz 2"),
            new ComponentInfo("quiz3", "Quiz 3"),
            new ComponentInfo("midterm", "Midterm"),
            new ComponentInfo("presentation", "Presentation"),
            new ComponentInfo("assignment", "Assignment"),
            new ComponentInfo("attendance", "Attendance"));

    private static final List<ComponentInfo> LAB = List.of(
            new ComponentInfo("assessment1", "Assessment 1"),
            new ComponentInfo("assessment2", "Assessment 2"),
            new ComponentInfo("assessment3", "Assessment 3"),
            new ComponentInfo("labPerformance", "Lab Performance"),
            new ComponentInfo("labEvaluation", "Lab Evaluation"),
            new ComponentInfo("labReport", "Lab Report"),
            new ComponentInfo("attendance", "Attendance"));

    private final FacultyRepository facultyRepository;
    private final StudentRepository studentRepository;
    private final TermEnrollmentRepository enrollmentRepository;
    private final CoursePerformanceRepository performanceRepository;
    private final CourseAssignmentRepository assignmentRepository;

    @PersistenceContext
    private EntityManager entityManager;

    // =========================================================== batch options

    /** All active batches for the term, including batches this faculty is not assigned to. */
    public List<String> availableBatches(String year, String sem) {
        @SuppressWarnings("unchecked")
        List<Object> values = entityManager.createNativeQuery(
                "SELECT DISTINCT batch FROM course_offerings " +
                "WHERE active = 1 AND academic_year = :year " +
                "AND LOWER(semester) = LOWER(:semester) ORDER BY batch")
                .setParameter("year", year)
                .setParameter("semester", sem)
                .getResultList();

        return values.stream().map(String::valueOf).toList();
    }

    // =========================================================== my sections

    public List<SectionOverview> mySections(String year, String sem) {

        Map<String, CourseAssignment> unique = new LinkedHashMap<>();
        for (CourseAssignment a : facultyAssignments(year, sem)) {
            unique.putIfAbsent(a.getBatch() + "|" + a.getCourse().getCourseCode() + "|" + a.getSection(), a);
        }

        Map<String, List<StudentCourse>> byCourse = new HashMap<>();
        List<SectionOverview> result = new ArrayList<>();

        for (CourseAssignment a : unique.values()) {
            String code = a.getCourse().getCourseCode();
            List<StudentCourse> all = byCourse.computeIfAbsent(code,
                    k -> enrollmentRepository.findByCourse(StudentCourseStatus.ENROLLED, year, sem, k));

            List<Row> rows = buildRows(all, a.getCourse(), a.getBatch(), a.getSection());
            Summary s = summarize(rows);

            BigDecimal attendance = average(rows.stream().map(r -> r.scores.get("attendance")).toList());

            result.add(new SectionOverview(
                    a.getBatch(), code, a.getCourse().getCourseTitle(),
                    a.getCourse().getDepartment() != null && !a.getCourse().getDepartment().isBlank()
                            ? a.getCourse().getDepartment()
                            : a.getCourse().getProgramName(),
                    isLab(a.getCourse()),
                    a.getSection(), rows.size(), attendance, s.avgOverall(),
                    s.urgent(), s.monitor(), s.onTrack(), s.noData()));
        }
        return result;
    }

    public DashboardSummary dashboardSummary(String year, String sem) {
        Map<String, CourseAssignment> unique = new LinkedHashMap<>();
        for (CourseAssignment a : visibleAssignments(year, sem)) {
            unique.putIfAbsent(a.getBatch() + "|" + a.getCourse().getCourseCode() + "|" + a.getSection(), a);
        }

        Map<String, List<StudentCourse>> enrollmentsByCourse = new HashMap<>();
        Set<String> monitoredStudents = new HashSet<>();
        Set<String> atRiskStudents = new HashSet<>();
        int currentEnrollments = 0;

        for (CourseAssignment assignment : unique.values()) {
            String courseCode = assignment.getCourse().getCourseCode();
            List<StudentCourse> enrollments = enrollmentsByCourse.computeIfAbsent(
                    courseCode,
                    code -> enrollmentRepository.findByCourse(StudentCourseStatus.ENROLLED, year, sem, code));
            List<Row> rows = buildRows(enrollments, assignment.getCourse(),
                    assignment.getBatch(), assignment.getSection());

            currentEnrollments += rows.size();
            for (Row row : rows) {
                String studentId = row.student.getStudentId();
                monitoredStudents.add(studentId);
                if ("URGENT_REVIEW".equals(row.eval.level) || "MONITOR".equals(row.eval.level)) {
                    atRiskStudents.add(studentId);
                }
            }
        }

        return new DashboardSummary(
                sem + " " + year,
                monitoredStudents.size(),
                currentEnrollments,
                atRiskStudents.size(),
                unique.size());
    }

    public List<EarlyWarningStudent> earlyWarnings(String year, String sem) {
        Map<String, CourseAssignment> unique = new LinkedHashMap<>();
        for (CourseAssignment assignment : facultyAssignments(year, sem)) {
            unique.putIfAbsent(assignment.getBatch() + "|" + assignment.getCourse().getCourseCode()
                    + "|" + assignment.getSection(), assignment);
        }

        Map<String, List<StudentCourse>> enrollmentsByCourse = new HashMap<>();
        List<EarlyWarningStudent> warnings = new ArrayList<>();
        String term = sem + " " + year;

        for (CourseAssignment assignment : unique.values()) {
            Course course = assignment.getCourse();
            List<StudentCourse> enrollments = enrollmentsByCourse.computeIfAbsent(
                    course.getCourseCode(),
                    code -> enrollmentRepository.findByCourse(StudentCourseStatus.ENROLLED, year, sem, code));

            List<StudentCourse> realStudentEnrollments = enrollments.stream()
                    .filter(enrollment -> !isDemoStudent(enrollment.getStudent()))
                    .toList();
            for (Row row : buildRows(realStudentEnrollments, course, assignment.getBatch(), assignment.getSection())) {
                if (!"URGENT_REVIEW".equals(row.eval.level) && !"MONITOR".equals(row.eval.level)) continue;
                warnings.add(new EarlyWarningStudent(
                        course.getDepartment() != null && !course.getDepartment().isBlank()
                                ? course.getDepartment()
                                : course.getProgramName(),
                        assignment.getBatch(),
                        assignment.getSection(),
                        course.getCourseCode(),
                        course.getCourseTitle(),
                        isLab(course),
                        term,
                        row.student.getStudentId(),
                        row.student.getFullName(),
                        row.student.getEmail(),
                        row.eval.level,
                        row.eval.overall,
                        row.scores.get("attendance"),
                        row.eval.alerts,
                        row.scores));
            }
        }

        warnings.sort(Comparator
                .comparingInt((EarlyWarningStudent warning) -> "URGENT_REVIEW".equals(warning.level()) ? 0 : 1)
                .thenComparing(EarlyWarningStudent::department, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
                .thenComparing(EarlyWarningStudent::batch, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(EarlyWarningStudent::section, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(EarlyWarningStudent::courseCode, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
                .thenComparing(EarlyWarningStudent::studentName, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)));
        return warnings;
    }

    // ============================================================ section view

    public SectionDetail sectionDetail(String batch, String courseCode, String section, String year, String sem) {

        List<CourseAssignment> mine = visibleAssignments(year, sem).stream()
                .filter(a -> a.getBatch().equalsIgnoreCase(batch)
                        && a.getCourse().getCourseCode().equals(courseCode)
                        && a.getSection().equalsIgnoreCase(section))
                .toList();

        if (mine.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "You are not assigned to " + courseCode + " section " + section + " of batch " + batch + ".");
        }

        Course course = mine.get(0).getCourse();
        boolean lab = isLab(course);
        List<ComponentInfo> comps = lab ? LAB : THEORY;

        List<Row> rows = buildRows(
                enrollmentRepository.findByCourse(StudentCourseStatus.ENROLLED, year, sem, courseCode),
                course, batch, section);

        List<ComponentAverage> averages = comps.stream()
                .map(c -> new ComponentAverage(c.key(), c.label(),
                        average(rows.stream().map(r -> r.scores.get(c.key())).toList())))
                .toList();

        List<TopPerformers> top = comps.stream().map(c -> new TopPerformers(
                c.key(), c.label(),
                rows.stream()
                        .filter(r -> r.scores.get(c.key()) != null)
                        .sorted((x, y) -> y.scores.get(c.key()).compareTo(x.scores.get(c.key())))
                        .limit(5)
                        .map(r -> new TopEntry(r.student.getStudentId(), r.student.getFullName(), r.scores.get(c.key())))
                        .toList())).toList();

        List<SectionStudent> students = rows.stream()
                .sorted(Comparator.comparing((Row r) -> r.student.getStudentId()))
                .map(r -> new SectionStudent(
                        r.student.getStudentId(), r.student.getFullName(), r.student.getEmail(),
                        r.rank, r.eval.overall, r.eval.level, r.scores, r.eval.alerts, r.missing))
                .toList();

        return new SectionDetail(batch, courseCode, course.getCourseTitle(), lab, section,
                sem + " " + year, comps, summarize(rows), averages, top, students);
    }

    // ========================================================= student profile

    public StudentPerformanceResponse studentProfile(String studentId, String year, String sem) {

        Student student = studentRepository.findByStudentId(studentId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Student not found: " + studentId));

        List<StudentCourse> mine = enrollmentRepository
                .findByStudent(StudentCourseStatus.ENROLLED, year, sem, studentId);

        Map<String, List<StudentCourse>> byCourse = new HashMap<>();
        List<CourseProfile> courses = new ArrayList<>();

        for (StudentCourse sc : mine.stream()
                .sorted(Comparator.comparing(x -> x.getCourse().getCourseCode())).toList()) {

            Course course = sc.getCourse();
            boolean lab = isLab(course);
            String key = sectionKey(sc, lab);

            List<StudentCourse> all = byCourse.computeIfAbsent(course.getCourseCode(),
                    k -> enrollmentRepository.findByCourse(StudentCourseStatus.ENROLLED, year, sem, k));
            List<Row> rows = buildRows(all, course, student.getBatch(), key);

            Row me = rows.stream()
                    .filter(r -> r.enrollment.getId().equals(sc.getId()))
                    .findFirst().orElse(null);
            if (me == null) continue;

            List<ScoreBar> bars = (lab ? LAB : THEORY).stream()
                    .map(c -> new ScoreBar(c.key(), c.label(), me.scores.get(c.key()),
                            "attendance".equals(c.key()) ? ATTENDANCE_ALERT : SCORE_ALERT,
                            "attendance".equals(c.key()) ? ATTENDANCE_WATCH : SCORE_WATCH))
                    .toList();

            courses.add(new CourseProfile(
                    course.getCourseCode(), course.getCourseTitle(), lab,
                    student.getBatch(), key, bars,
                    me.eval.level, me.eval.alerts, recommendation(me.eval.level),
                    me.eval.overall, me.rank, rows.size(), me.missing));
        }

        return new StudentPerformanceResponse(
                new StudentInfo(student.getStudentId(), student.getFullName(), student.getDepartment(),
                        student.getBatch(), student.getCurrentSemester(), student.getEmail()),
                sem + " " + year, courses);
    }

    // ================================================================ internals

    /** One student of a section with scores and evaluation. */
    private static final class Row {
        StudentCourse enrollment;
        Student student;
        Map<String, BigDecimal> scores;
        int missing;
        Eval eval;
        Integer rank;
    }

    private record Eval(String level, List<String> alerts, BigDecimal overall) {}

    private List<Row> buildRows(List<StudentCourse> enrollments, Course course, String batch, String sectionKey) {

        boolean lab = isLab(course);

        List<StudentCourse> inSection = enrollments.stream()
                .filter(sc -> sc.getStudent().getBatch() != null
                        && sc.getStudent().getBatch().trim().equalsIgnoreCase(batch.trim()))
                .filter(sc -> sectionKey.equalsIgnoreCase(sectionKey(sc, lab)))
                .toList();

        Map<Long, CoursePerformance> perf = new HashMap<>();
        if (!inSection.isEmpty()) {
            performanceRepository.findByEnrollmentIds(inSection.stream().map(StudentCourse::getId).toList())
                    .forEach(p -> perf.put(p.getStudentCourse().getId(), p));
        }

        List<Row> rows = new ArrayList<>();
        for (StudentCourse sc : inSection) {
            CoursePerformance p = perf.get(sc.getId());
            Row r = new Row();
            r.enrollment = sc;
            r.student = sc.getStudent();
            r.scores = scores(p, lab);
            r.missing = p == null || p.getMissingAssessments() == null ? 0 : p.getMissingAssessments();
            r.eval = evaluate(p != null, r.scores, r.missing, lab);
            rows.add(r);
        }

        // Competition ranking on overall score (ties share a rank).
        List<Row> ranked = rows.stream()
                .filter(r -> r.eval.overall != null)
                .sorted((a, b) -> b.eval.overall.compareTo(a.eval.overall))
                .toList();
        for (int i = 0; i < ranked.size(); i++) {
            Row r = ranked.get(i);
            r.rank = (i > 0 && ranked.get(i - 1).eval.overall.compareTo(r.eval.overall) == 0)
                    ? ranked.get(i - 1).rank : i + 1;
        }
        return rows;
    }

    private Map<String, BigDecimal> scores(CoursePerformance p, boolean lab) {
        Map<String, BigDecimal> m = new LinkedHashMap<>();
        for (ComponentInfo c : lab ? LAB : THEORY) {
            m.put(c.key(), p == null ? null : switch (c.key()) {
                case "quiz1" -> p.getQuiz1();
                case "quiz2" -> p.getQuiz2();
                case "quiz3" -> p.getQuiz3();
                case "midterm" -> p.getMidterm();
                case "presentation" -> p.getPresentation();
                case "assignment" -> p.getAssignment();
                case "assessment1" -> p.getAssessment1();
                case "assessment2" -> p.getAssessment2();
                case "assessment3" -> p.getAssessment3();
                case "labPerformance" -> p.getLabPerformance();
                case "labEvaluation" -> p.getLabEvaluation();
                case "labReport" -> p.getLabReport();
                default -> p.getAttendance();
            });
        }
        return m;
    }

    /**
     * 2+ alerts => URGENT_REVIEW; 1 alert or a "watch" value => MONITOR; otherwise ON_TRACK.
     * Overall = plain average of the recorded components.
     */
    private Eval evaluate(boolean hasRecord, Map<String, BigDecimal> scores, int missing, boolean lab) {

        boolean any = scores.values().stream().anyMatch(Objects::nonNull);
        if (!hasRecord || !any) {
            return new Eval("NO_DATA", List.of("No performance data recorded yet."), null);
        }

        List<String> alerts = new ArrayList<>();
        boolean watch = false;

        for (ComponentInfo c : lab ? LAB : THEORY) {
            BigDecimal v = scores.get(c.key());
            if (v == null) continue;
            boolean att = "attendance".equals(c.key());
            int alertBelow = att ? ATTENDANCE_ALERT : SCORE_ALERT;
            int watchBelow = att ? ATTENDANCE_WATCH : SCORE_WATCH;
            if (v.compareTo(BigDecimal.valueOf(alertBelow)) < 0) {
                alerts.add(c.label() + " below " + alertBelow + "%"
                        + (att ? " attendance threshold." : "."));
            } else if (v.compareTo(BigDecimal.valueOf(watchBelow)) < 0) {
                watch = true;
            }
        }
        if (missing > 0) {
            alerts.add(missing + " missing assessment" + (missing > 1 ? "s." : "."));
        }

        String level = alerts.size() >= 2 ? "URGENT_REVIEW"
                : (alerts.size() == 1 || watch) ? "MONITOR" : "ON_TRACK";

        return new Eval(level, alerts, average(scores.values()));
    }

    private Summary summarize(List<Row> rows) {
        int u = 0, m = 0, o = 0, n = 0;
        for (Row r : rows) {
            switch (r.eval.level) {
                case "URGENT_REVIEW" -> u++;
                case "MONITOR" -> m++;
                case "ON_TRACK" -> o++;
                default -> n++;
            }
        }
        return new Summary(rows.size(), rows.size() - n,
                average(rows.stream().map(r -> r.eval.overall).toList()), u, m, o, n, u + m);
    }

    private String recommendation(String level) {
        return switch (level) {
            case "URGENT_REVIEW" -> "Faculty review and student communication recommended.";
            case "MONITOR" -> "Keep monitoring this student's progress over the next few weeks.";
            case "ON_TRACK" -> "No action needed. The student is performing within expected ranges.";
            default -> "No performance data has been recorded for this course yet.";
        };
    }

    // --------------------------------------------------------------- helpers

    static boolean isLab(Course course) {
        return course.getCourseTitle() != null && LAB_TITLE.matcher(course.getCourseTitle()).find();
    }

    private boolean isDemoStudent(Student student) {
        String studentId = student.getStudentId();
        return studentId != null && studentId.regionMatches(true, 0, "DEMO_", 0, 5);
    }

    /** Theory: letter of the section (42_A -> A). Lab: the lab section (A1). */
    private String sectionKey(StudentCourse sc, boolean lab) {
        if (lab) return sc.getLabSection() == null ? "" : sc.getLabSection().trim();
        String s = sc.getSection() == null ? "" : sc.getSection().trim();
        int i = s.lastIndexOf('_');
        return i >= 0 ? s.substring(i + 1) : s;
    }

    private BigDecimal average(Collection<BigDecimal> values) {
        List<BigDecimal> v = values.stream().filter(Objects::nonNull).toList();
        if (v.isEmpty()) return null;
        return v.stream().reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(BigDecimal.valueOf(v.size()), 1, RoundingMode.HALF_UP);
    }

    private List<CourseAssignment> visibleAssignments(String year, String sem) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Not signed in.");

        boolean admin = auth.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        if (admin) return assignmentRepository.findAllForTerm(year, sem);

        return facultyAssignments(auth, year, sem);
    }

    private List<CourseAssignment> facultyAssignments(String year, String sem) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Not signed in.");
        return facultyAssignments(auth, year, sem);
    }

    private List<CourseAssignment> facultyAssignments(Authentication auth, String year, String sem) {
        Faculty faculty = facultyRepository.findByEmployeeId(auth.getName())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Faculty not found."));
        return assignmentRepository.findForFaculty(faculty.getId(), year, sem);
    }
}

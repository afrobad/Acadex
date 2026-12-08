package com.Afrobad.Acadex.features.course_registration.service;

import com.Afrobad.Acadex.features.course_registration.dto.*;
import com.Afrobad.Acadex.features.course_registration.entity.*;
import com.Afrobad.Acadex.features.course_registration.enums.StudentCourseStatus;
import com.Afrobad.Acadex.features.course_registration.enums.StudentStatus;
import com.Afrobad.Acadex.features.course_registration.repository.*;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CourseRegistrationService {

    /** Used when a student has no totalProgramCredits configured. */
    private static final int DEFAULT_PROGRAM_CREDITS = 147;

    /** Seats per section and per lab section. */
    private static final int SECTION_CAPACITY = 50;
    private static final int LAB_CAPACITY = 25;

    private final StudentRepository studentRepository;
    private final StudentCourseRepository studentCourseRepository;
    private final CourseOfferingRepository courseOfferingRepository;
    private final CoursePrerequisiteRepository coursePrerequisiteRepository;
    private final CourseRepository courseRepository;

    public StudentRegistrationOverviewResponse getStudentRegistrationOverview(
            String studentId,
            String academicYear,
            String semester
    ) {

        Student student = studentRepository.findByStudentId(studentId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Student not found: " + studentId
                ));

        List<StudentCourse> studentCourses =
                studentCourseRepository.findByStudentStudentId(studentId);

        Map<String, StudentCourse> latestAttempt = latestAttemptPerCourse(studentCourses);

        List<AcademicHistoryResponse> academicHistory = studentCourses.stream()
                .sorted(Comparator
                        .comparing((StudentCourse sc) -> nullSafe(sc.getAcademicYear()))
                        .thenComparing(sc -> nullSafe(sc.getCourse().getCourseCode())))
                .map(this::toHistory)
                .toList();

        StudentProfileResponse profile = new StudentProfileResponse(
                student.getStudentId(),
                student.getFullName(),
                student.getDepartment(),
                student.getBatch(),
                student.getCurrentSemester(),
                student.getProgramName(),
                (student.getStatus() == null
                        ? StudentStatus.ACTIVE
                        : student.getStatus()).name()
        );

        return new StudentRegistrationOverviewResponse(
                profile,
                buildSummary(student, studentCourses, latestAttempt,
                        academicYear, semester),
                academicHistory,
                buildCourses(student, studentCourses, academicYear, semester),
                buildEnrollment(studentCourses, academicYear, semester),
                sectionSlots(academicYear, semester),
                labSlots(academicYear, semester)
        );
    }

    // ------------------------------------------------------------ enrollment

    /** Replaces the student's ENROLLED rows for the term with the given list. */
    @Transactional
    public StudentRegistrationOverviewResponse saveEnrollment(
            String studentId,
            EnrollmentRequest request
    ) {

        String year = request.academicYear() == null ? "2026" : request.academicYear();
        String sem = request.semester() == null ? "Fall" : request.semester();

        Student student = studentRepository.findByStudentId(studentId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Student not found: " + studentId));

        List<String> codes = request.courseCodes() == null
                ? List.of()
                : request.courseCodes().stream().distinct().toList();

        if (codes.isEmpty()) {
            throw bad("Add at least one course before confirming enrollment.");
        }
        if (isBlank(request.section())) {
            throw bad("Please select a Section before confirming enrollment.");
        }
        if (isBlank(request.labSection())) {
            throw bad("Please select a Lab Section before confirming enrollment.");
        }

        String sec = request.section().trim();
        String lab = request.labSection().trim();

        // Seats taken by OTHER students (this student's own seat is being re-assigned).
        int secTaken = seatsInSection(year, sem, sec, studentId);
        if (secTaken >= SECTION_CAPACITY) {
            throw bad("Section " + sec + " is full (" + SECTION_CAPACITY
                    + "/" + SECTION_CAPACITY + "). Please choose another section.");
        }
        int labTaken = seatsInLab(year, sem, sec, lab, studentId);
        if (labTaken >= LAB_CAPACITY) {
            throw bad("Lab section " + lab + " of " + sec + " is full (" + LAB_CAPACITY
                    + "/" + LAB_CAPACITY + "). Please choose another lab section.");
        }

        List<StudentCourse> studentCourses =
                studentCourseRepository.findByStudentStudentId(studentId);

        Map<String, DepartmentCourseResponse> byCode = buildCourses(
                student, studentCourses, year, sem).stream()
                .collect(Collectors.toMap(DepartmentCourseResponse::courseCode, c -> c));

        // Rule checks (same rules the UI applies, enforced again here).
        for (String code : codes) {
            DepartmentCourseResponse c = byCode.get(code);
            if (c == null) {
                throw bad(code + " is not a course of this student's department.");
            }
            if ("COMPLETED".equals(c.status())) {
                throw bad(code + " is already completed by this student.");
            }
            if (!c.missingPrerequisites().isEmpty()) {
                throw bad("Cannot add " + code + ": missing prerequisites "
                        + String.join(", ", c.missingPrerequisites()) + ".");
            }
        }

        List<String> missingMandatory = byCode.values().stream()
                .filter(DepartmentCourseResponse::mandatoryRetake)
                .map(DepartmentCourseResponse::courseCode)
                .filter(code -> !codes.contains(code))
                .toList();
        if (!missingMandatory.isEmpty()) {
            throw bad("Mandatory retake required: please add "
                    + String.join(", ", missingMandatory) + ".");
        }

        // Existing ENROLLED rows of this term.
        List<StudentCourse> current = studentCourses.stream()
                .filter(sc -> isTermEnrollment(sc, year, sem))
                .toList();

        Set<String> keep = new HashSet<>(codes);

        // Remove registrations the faculty took out.
        List<StudentCourse> toRemove = current.stream()
                .filter(sc -> !keep.contains(sc.getCourse().getCourseCode()))
                .toList();
        studentCourseRepository.deleteAll(toRemove);

        Map<String, StudentCourse> existing = current.stream()
                .filter(sc -> keep.contains(sc.getCourse().getCourseCode()))
                .collect(Collectors.toMap(
                        sc -> sc.getCourse().getCourseCode(), sc -> sc, (a, b) -> a));

        for (String code : codes) {
            StudentCourse row = existing.get(code);

            if (row == null) {
                Course course = courseRepository.findByCourseCode(code)
                        .orElseThrow(() -> bad("Unknown course " + code));

                int attempts = studentCourses.stream()
                        .filter(sc -> sc.getCourse().getCourseCode().equals(code))
                        .filter(sc -> sc.getStatus() != StudentCourseStatus.ENROLLED)
                        .mapToInt(this::attempt)
                        .max().orElse(0);

                row = StudentCourse.builder()
                        .student(student)
                        .course(course)
                        .status(StudentCourseStatus.ENROLLED)
                        .academicYear(year)
                        .semester(sem)
                        .attemptNumber(attempts + 1)
                        .build();
            }

            row.setSection(sec);
            row.setLabSection(lab);
            studentCourseRepository.save(row);
        }

        studentCourseRepository.flush();

        return getStudentRegistrationOverview(studentId, year, sem);
    }

    // ------------------------------------------------------------ seat counts

    private List<SlotResponse> sectionSlots(String year, String sem) {
        return studentCourseRepository
                .countSectionSeats(StudentCourseStatus.ENROLLED, year, sem, "")
                .stream()
                .map(r -> new SlotResponse((String) r[0], (String) r[0],
                        ((Number) r[1]).intValue(), SECTION_CAPACITY))
                .toList();
    }

    private List<SlotResponse> labSlots(String year, String sem) {
        return studentCourseRepository
                .countLabSeats(StudentCourseStatus.ENROLLED, year, sem, "")
                .stream()
                .map(r -> new SlotResponse((String) r[0], (String) r[1],
                        ((Number) r[2]).intValue(), LAB_CAPACITY))
                .toList();
    }

    private int seatsInSection(String year, String sem, String section, String excludeStudentId) {
        return studentCourseRepository
                .countSectionSeats(StudentCourseStatus.ENROLLED, year, sem, excludeStudentId)
                .stream()
                .filter(r -> section.equals(r[0]))
                .mapToInt(r -> ((Number) r[1]).intValue())
                .sum();
    }

    private int seatsInLab(String year, String sem, String section, String lab, String excludeStudentId) {
        return studentCourseRepository
                .countLabSeats(StudentCourseStatus.ENROLLED, year, sem, excludeStudentId)
                .stream()
                .filter(r -> section.equals(r[0]) && lab.equals(r[1]))
                .mapToInt(r -> ((Number) r[2]).intValue())
                .sum();
    }

    // ------------------------------------------------------------ course list

    private EnrollmentStateResponse buildEnrollment(
            List<StudentCourse> studentCourses, String year, String sem) {

        List<StudentCourse> rows = studentCourses.stream()
                .filter(sc -> isTermEnrollment(sc, year, sem))
                .toList();

        return new EnrollmentStateResponse(
                rows.stream().map(sc -> sc.getCourse().getCourseCode()).toList(),
                rows.stream().map(StudentCourse::getSection)
                        .filter(Objects::nonNull).findFirst().orElse(null),
                rows.stream().map(StudentCourse::getLabSection)
                        .filter(Objects::nonNull).findFirst().orElse(null)
        );
    }

    /**
     * Every department course (plus any course offered to the batch or already in
     * the student's record) evaluated for this student.
     */
    private List<DepartmentCourseResponse> buildCourses(
            Student student,
            List<StudentCourse> studentCourses,
            String year,
            String sem
    ) {

        // Universe of courses, keyed by code.
        Map<String, Course> universe = new TreeMap<>();
        courseRepository.findDepartmentCourses(
                student.getDepartment(), student.getProgramName())
                .forEach(c -> universe.put(c.getCourseCode(), c));

        List<CourseOffering> offerings = courseOfferingRepository
                .findBySemesterAndAcademicYearAndBatchAndActiveTrue(
                        sem, year, student.getBatch());

        Set<String> offeredCodes = new HashSet<>();
        for (CourseOffering o : offerings) {
            offeredCodes.add(o.getCourse().getCourseCode());
            universe.putIfAbsent(o.getCourse().getCourseCode(), o.getCourse());
        }

        Map<String, List<String>> prereqs = prerequisitesByCourse();

        // Prerequisite courses of the offered courses become part of the list too.
        for (String offered : new ArrayList<>(offeredCodes)) {
            for (String p : prereqs.getOrDefault(offered, List.of())) {
                if (!universe.containsKey(p)) {
                    courseRepository.findByCourseCode(p)
                            .ifPresent(c -> universe.put(p, c));
                }
            }
        }

        Map<String, String> status = courseStatuses(studentCourses);

        // Prerequisites of offered courses the student has not completed yet.
        Set<String> neededByOffered = new HashSet<>();
        for (String offered : offeredCodes) {
            if ("COMPLETED".equals(status.getOrDefault(offered, "NOT_COMPLETED"))) continue;
            neededByOffered.addAll(prereqs.getOrDefault(offered, List.of()));
        }

        List<DepartmentCourseResponse> result = new ArrayList<>();

        for (Course course : universe.values()) {
            String code = course.getCourseCode();
            List<String> pre = prereqs.getOrDefault(code, List.of());
            String st = status.getOrDefault(code, "NOT_COMPLETED");

            List<String> missing = pre.stream()
                    .filter(p -> !"COMPLETED".equals(status.getOrDefault(p, "NOT_COMPLETED")))
                    .toList();

            boolean mandatory = "FAILED".equals(st)
                    && neededByOffered.contains(code)
                    && missing.isEmpty();

            result.add(new DepartmentCourseResponse(
                    code,
                    course.getCourseTitle(),
                    course.getCredits(),
                    pre,
                    missing,
                    st,
                    offeredCodes.contains(code),
                    mandatory,
                    !"COMPLETED".equals(st) && missing.isEmpty()
            ));
        }

        return result;
    }

    /** COMPLETED if ever passed, else FAILED, else INCOMPLETE, else NOT_COMPLETED. */
    private Map<String, String> courseStatuses(List<StudentCourse> rows) {
        Map<String, String> map = new HashMap<>();
        for (StudentCourse sc : rows) {
            String code = sc.getCourse().getCourseCode();
            String current = map.get(code);
            String next = switch (sc.getStatus()) {
                case COMPLETED -> "COMPLETED";
                case FAILED -> "FAILED";
                case INCOMPLETE -> "INCOMPLETE";
                default -> null;
            };
            if (next == null) continue;
            if (current == null || rank(next) > rank(current)) map.put(code, next);
        }
        return map;
    }

    private int rank(String s) {
        return switch (s) {
            case "COMPLETED" -> 3;
            case "FAILED" -> 2;
            case "INCOMPLETE" -> 1;
            default -> 0;
        };
    }

    private Map<String, List<String>> prerequisitesByCourse() {
        Map<String, List<String>> map = new HashMap<>();
        for (CoursePrerequisite cp : coursePrerequisiteRepository.findAll()) {
            map.computeIfAbsent(cp.getCourse().getCourseCode(), k -> new ArrayList<>())
                    .add(cp.getPrerequisiteCourse().getCourseCode());
        }
        return map;
    }

    private boolean isTermEnrollment(StudentCourse sc, String year, String sem) {
        return sc.getStatus() == StudentCourseStatus.ENROLLED
                && year.equals(sc.getAcademicYear())
                && sem.equalsIgnoreCase(nullSafe(sc.getSemester()));
    }

    private boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    // ---------------------------------------------------------------- summary

    private AcademicSummaryResponse buildSummary(
            Student student,
            List<StudentCourse> studentCourses,
            Map<String, StudentCourse> latestAttempt,
            String academicYear,
            String semester
    ) {

        // CGPA = credit-weighted average over each course's latest graded attempt.
        BigDecimal weightedPoints = BigDecimal.ZERO;
        BigDecimal gradedCredits = BigDecimal.ZERO;

        for (StudentCourse sc : latestAttempt.values()) {
            boolean graded = sc.getStatus() == StudentCourseStatus.COMPLETED
                    || sc.getStatus() == StudentCourseStatus.FAILED;
            if (!graded) continue;

            BigDecimal credits = sc.getCourse().getCredits();
            BigDecimal point = sc.getStatus() == StudentCourseStatus.FAILED
                    || sc.getGradePoint() == null
                    ? BigDecimal.ZERO
                    : sc.getGradePoint();

            weightedPoints = weightedPoints.add(point.multiply(credits));
            gradedCredits = gradedCredits.add(credits);
        }

        BigDecimal cgpa = gradedCredits.signum() == 0
                ? BigDecimal.ZERO.setScale(2)
                : weightedPoints.divide(gradedCredits, 2, RoundingMode.HALF_UP);

        // Credits completed = credits of each distinct course the student passed.
        BigDecimal creditsCompleted = studentCourses.stream()
                .filter(sc -> sc.getStatus() == StudentCourseStatus.COMPLETED)
                .collect(Collectors.toMap(
                        sc -> sc.getCourse().getCourseCode(),
                        sc -> sc.getEarnedCredits() != null
                                ? sc.getEarnedCredits()
                                : sc.getCourse().getCredits(),
                        BigDecimal::max))
                .values().stream()
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal total = BigDecimal.valueOf(
                student.getTotalProgramCredits() != null
                        ? student.getTotalProgramCredits()
                        : DEFAULT_PROGRAM_CREDITS);

        BigDecimal remaining = total.subtract(creditsCompleted).max(BigDecimal.ZERO);

        int percent = total.signum() == 0
                ? 0
                : creditsCompleted.multiply(BigDecimal.valueOf(100))
                        .divide(total, 0, RoundingMode.HALF_UP)
                        .min(BigDecimal.valueOf(100))
                        .intValue();

        return new AcademicSummaryResponse(
                cgpa,
                creditsCompleted,
                remaining,
                total,
                percent,
                semester + " " + academicYear
        );
    }

    // --------------------------------------------------------------- history

    private AcademicHistoryResponse toHistory(StudentCourse sc) {
        return new AcademicHistoryResponse(
                sc.getCourse().getCourseCode(),
                sc.getCourse().getCourseTitle(),
                sc.getCourse().getCredits(),
                sc.getStatus().name(),
                displayStatus(sc),
                sc.getGradePoint(),
                letterGrade(sc),
                sc.getEarnedCredits(),
                sc.getAcademicYear(),
                sc.getSemester(),
                sc.getAttemptNumber()
        );
    }

    private String displayStatus(StudentCourse sc) {
        boolean retake = sc.getAttemptNumber() != null && sc.getAttemptNumber() > 1;

        return switch (sc.getStatus()) {
            case COMPLETED -> "COMPLETED";
            case FAILED -> "FAILED";
            case DROPPED -> "DROPPED";
            case INCOMPLETE -> "NOT_COMPLETED";
            case ENROLLED -> retake ? "RETAKE" : "ENROLLED";
        };
    }

    /** 4.00 scale. Failed attempts show F; dropped courses show W. */
    private String letterGrade(StudentCourse sc) {
        if (sc.getStatus() == StudentCourseStatus.FAILED) return "F";
        if (sc.getStatus() == StudentCourseStatus.DROPPED) return "W";
        if (sc.getGradePoint() == null) return null;

        double gp = sc.getGradePoint().doubleValue();
        if (gp >= 4.00) return "A+";
        if (gp >= 3.75) return "A";
        if (gp >= 3.50) return "A-";
        if (gp >= 3.25) return "B+";
        if (gp >= 3.00) return "B";
        if (gp >= 2.75) return "B-";
        if (gp >= 2.50) return "C+";
        if (gp >= 2.25) return "C";
        if (gp >= 2.00) return "D";
        return "F";
    }

    // --------------------------------------------------------------- helpers

    private Map<String, StudentCourse> latestAttemptPerCourse(List<StudentCourse> list) {
        return list.stream().collect(Collectors.toMap(
                sc -> sc.getCourse().getCourseCode(),
                sc -> sc,
                (a, b) -> attempt(a) >= attempt(b) ? a : b
        ));
    }

    private int attempt(StudentCourse sc) {
        return sc.getAttemptNumber() == null ? 1 : sc.getAttemptNumber();
    }

    private String nullSafe(String s) {
        return s == null ? "" : s;
    }
}
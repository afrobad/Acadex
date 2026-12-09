package com.Afrobad.Acadex.features.performance_analysis.service;

import com.Afrobad.Acadex.features.authentication.entity.Faculty;
import com.Afrobad.Acadex.features.authentication.repository.FacultyRepository;
import com.Afrobad.Acadex.features.course_registration.entity.Course;
import com.Afrobad.Acadex.features.course_registration.entity.Student;
import com.Afrobad.Acadex.features.course_registration.entity.StudentCourse;
import com.Afrobad.Acadex.features.course_registration.enums.StudentCourseStatus;
import com.Afrobad.Acadex.features.course_registration.repository.StudentRepository;
import com.Afrobad.Acadex.features.performance_analysis.dto.PerformanceDtos.DashboardSummary;
import com.Afrobad.Acadex.features.performance_analysis.dto.PerformanceDtos.SectionOverview;
import com.Afrobad.Acadex.features.performance_analysis.entity.CourseAssignment;
import com.Afrobad.Acadex.features.performance_analysis.entity.CoursePerformance;
import com.Afrobad.Acadex.features.performance_analysis.repository.CourseAssignmentRepository;
import com.Afrobad.Acadex.features.performance_analysis.repository.CoursePerformanceRepository;
import com.Afrobad.Acadex.features.performance_analysis.repository.TermEnrollmentRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PerformanceServiceDashboardTest {

    @Mock
    private FacultyRepository facultyRepository;
    @Mock
    private StudentRepository studentRepository;
    @Mock
    private TermEnrollmentRepository enrollmentRepository;
    @Mock
    private CoursePerformanceRepository performanceRepository;
    @Mock
    private CourseAssignmentRepository assignmentRepository;

    @InjectMocks
    private PerformanceService performanceService;

    @BeforeEach
    void signIn() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        "faculty-1",
                        "unused",
                        List.of(new SimpleGrantedAuthority("ROLE_FACULTY"))));
        Faculty faculty = mock(Faculty.class);
        when(faculty.getId()).thenReturn(1L);
        when(facultyRepository.findByEmployeeId("faculty-1")).thenReturn(Optional.of(faculty));
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void dashboardSummaryDeduplicatesStudentsAndCountsAtRiskAcrossAssignedSections() {
        Course firstCourse = course("CS101");
        Course secondCourse = course("CS102");
        Student student = mock(Student.class);
        when(student.getStudentId()).thenReturn("S-1");
        when(student.getBatch()).thenReturn("42");

        StudentCourse firstEnrollment = enrollment(1L, student, "42_A");
        StudentCourse secondEnrollment = enrollment(2L, student, "42_B");
        CoursePerformance firstPerformance = mock(CoursePerformance.class);
        when(firstPerformance.getStudentCourse()).thenReturn(firstEnrollment);
        when(firstPerformance.getAttendance()).thenReturn(BigDecimal.valueOf(55));
        when(firstPerformance.getMissingAssessments()).thenReturn(0);

        CourseAssignment firstAssignment = assignment(firstCourse, "A");
        CourseAssignment secondAssignment = assignment(secondCourse, "B");
        when(assignmentRepository.findForFaculty(1L, "2026", "Fall"))
                .thenReturn(List.of(firstAssignment, secondAssignment));
        when(enrollmentRepository.findByCourse(
                StudentCourseStatus.ENROLLED, "2026", "Fall", "CS101"))
                .thenReturn(List.of(firstEnrollment));
        when(enrollmentRepository.findByCourse(
                StudentCourseStatus.ENROLLED, "2026", "Fall", "CS102"))
                .thenReturn(List.of(secondEnrollment));
        when(performanceRepository.findByEnrollmentIds(anyCollection()))
                .thenAnswer(invocation -> {
                    List<Long> ids = List.copyOf(invocation.getArgument(0));
                    return ids.contains(1L) ? List.of(firstPerformance) : List.of();
                });

        DashboardSummary summary = performanceService.dashboardSummary("2026", "Fall");

        assertEquals(new DashboardSummary("Fall 2026", 1, 2, 1, 2), summary);
    }

    @Test
    void dashboardSummaryReturnsZeroCountsWhenFacultyHasNoAssignedSections() {
        when(assignmentRepository.findForFaculty(1L, "2026", "Fall")).thenReturn(List.of());

        DashboardSummary summary = performanceService.dashboardSummary("2026", "Fall");

        assertEquals(new DashboardSummary("Fall 2026", 0, 0, 0, 0), summary);
    }

    @Test
    void mySectionsIncludesCourseDepartmentForAssignmentFiltering() {
        Course course = course("SE331");
        when(course.getDepartment()).thenReturn("Software Engineering");
        CourseAssignment assignment = assignment(course, "A");
        when(assignmentRepository.findForFaculty(1L, "2026", "Fall")).thenReturn(List.of(assignment));
        when(enrollmentRepository.findByCourse(
                StudentCourseStatus.ENROLLED, "2026", "Fall", "SE331"))
                .thenReturn(List.of());

        List<SectionOverview> sections = performanceService.mySections("2026", "Fall");

        assertEquals("Software Engineering", sections.get(0).department());
    }

    private Course course(String code) {
        Course course = mock(Course.class);
        when(course.getCourseCode()).thenReturn(code);
        when(course.getCourseTitle()).thenReturn("Academic subject");
        return course;
    }

    private StudentCourse enrollment(Long id, Student student, String section) {
        StudentCourse enrollment = mock(StudentCourse.class);
        when(enrollment.getId()).thenReturn(id);
        when(enrollment.getStudent()).thenReturn(student);
        when(enrollment.getSection()).thenReturn(section);
        return enrollment;
    }

    private CourseAssignment assignment(Course course, String section) {
        CourseAssignment assignment = mock(CourseAssignment.class);
        when(assignment.getBatch()).thenReturn("42");
        when(assignment.getCourse()).thenReturn(course);
        when(assignment.getSection()).thenReturn(section);
        return assignment;
    }
}

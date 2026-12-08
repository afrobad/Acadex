package edu.diu.acadex.service;

import edu.diu.acadex.entity.*;
import edu.diu.acadex.repository.CourseSectionRepository;
import edu.diu.acadex.repository.EnrollmentRepository;
import edu.diu.acadex.security.JwtAuthFilter.AuthPrincipal;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class OwnershipService {

    private final CourseSectionRepository sectionRepository;
    private final EnrollmentRepository enrollmentRepository;

    public OwnershipService(CourseSectionRepository sectionRepository,
                            EnrollmentRepository enrollmentRepository) {
        this.sectionRepository = sectionRepository;
        this.enrollmentRepository = enrollmentRepository;
    }

    public AuthPrincipal currentPrincipal() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuthPrincipal p) {
            return p;
        }
        return null;
    }

    public boolean isAdminRole(AuthPrincipal p) {
        if (p == null) return false;
        return "DEPT_ADMIN".equals(p.activeRole()) || "SYS_ADMIN".equals(p.activeRole());
    }

    public boolean isFacultyRole(AuthPrincipal p) {
        return p != null && ("FACULTY".equals(p.activeRole()) || "MENTOR".equals(p.activeRole()));
    }

    public Set<Long> ownedCourseIds(AuthPrincipal p) {
        return sectionRepository.findByFacultyUserId(p.userId()).stream()
                .map(s -> s.getCourse().getId())
                .collect(Collectors.toSet());
    }

    public Set<String> ownedCourseCodes(AuthPrincipal p) {
        return sectionRepository.findByFacultyUserId(p.userId()).stream()
                .map(s -> s.getCourse().getCode().toUpperCase())
                .collect(Collectors.toSet());
    }

    public Set<Long> ownedStudentIds(AuthPrincipal p) {
        List<CourseSection> sections = sectionRepository.findByFacultyUserId(p.userId());
        return sections.stream()
                .flatMap(sec -> enrollmentRepository.findBySectionId(sec.getId()).stream())
                .map(e -> e.getStudent().getId())
                .collect(Collectors.toSet());
    }

    public void requireOwnedCourse(Course course) {
        AuthPrincipal p = currentPrincipal();
        if (p == null || isAdminRole(p)) return;
        if ("STUDENT".equals(p.activeRole())) {
            throw new NoSuchElementException("Course not found");
        }
        boolean ownsDirect = course.getFacultyUserId() != null && course.getFacultyUserId().equals(p.userId());
        boolean ownsSection = ownedCourseIds(p).contains(course.getId());
        if (!ownsDirect && !ownsSection) {
            throw new NoSuchElementException("Course not found: " + course.getCode());
        }
    }

    public void requireOwnedStudent(Student student) {
        AuthPrincipal p = currentPrincipal();
        if (p == null || isAdminRole(p)) return;
        if ("STUDENT".equals(p.activeRole())) {
            if (!p.userId().equals(student.getUserId())) {
                throw new NoSuchElementException("Student not found");
            }
            return;
        }
        if (!ownedStudentIds(p).contains(student.getId())) {
            throw new NoSuchElementException("Student not found: " + student.getStudentId());
        }
    }

    public void requireOwnedCourseCode(String courseCode) {
        AuthPrincipal p = currentPrincipal();
        if (p == null || isAdminRole(p) || courseCode == null || courseCode.isBlank()) return;
        if (!ownedCourseCodes(p).contains(courseCode.trim().toUpperCase())) {
            throw new NoSuchElementException("Course not found: " + courseCode);
        }
    }
}

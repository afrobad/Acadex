package com.Afrobad.Acadex.features.performance_analysis.repository;

import com.Afrobad.Acadex.features.course_registration.entity.StudentCourse;
import com.Afrobad.Acadex.features.course_registration.enums.StudentCourseStatus;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

/** Read-only queries over a term's enrollments (student_courses). */
public interface TermEnrollmentRepository extends JpaRepository<StudentCourse, Long> {

    @Query("""
        select sc from StudentCourse sc
        join fetch sc.student join fetch sc.course
        where sc.status = :status and sc.academicYear = :year
          and lower(sc.semester) = lower(:semester)
          and sc.course.courseCode = :code
        """)
    List<StudentCourse> findByCourse(
            @Param("status") StudentCourseStatus status,
            @Param("year") String year,
            @Param("semester") String semester,
            @Param("code") String courseCode);

    @Query("""
        select sc from StudentCourse sc
        join fetch sc.student join fetch sc.course
        where sc.status = :status and sc.academicYear = :year
          and lower(sc.semester) = lower(:semester)
          and sc.student.studentId = :studentId
        """)
    List<StudentCourse> findByStudent(
            @Param("status") StudentCourseStatus status,
            @Param("year") String year,
            @Param("semester") String semester,
            @Param("studentId") String studentId);
}

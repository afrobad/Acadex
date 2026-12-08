package com.Afrobad.Acadex.features.performance_analysis.repository;

import com.Afrobad.Acadex.features.performance_analysis.entity.CourseAssignment;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface CourseAssignmentRepository extends JpaRepository<CourseAssignment, Long> {

    @Query("""
        select a from CourseAssignment a join fetch a.course
        where a.faculty.id = :facultyId and a.academicYear = :year
          and lower(a.semester) = lower(:semester)
        order by a.batch, a.course.courseCode, a.section
        """)
    List<CourseAssignment> findForFaculty(
            @Param("facultyId") Long facultyId,
            @Param("year") String year,
            @Param("semester") String semester);

    @Query("""
        select a from CourseAssignment a join fetch a.course
        where a.academicYear = :year and lower(a.semester) = lower(:semester)
        order by a.batch, a.course.courseCode, a.section
        """)
    List<CourseAssignment> findAllForTerm(
            @Param("year") String year,
            @Param("semester") String semester);
}

package com.Afrobad.Acadex.features.course_registration.repository;

import com.Afrobad.Acadex.features.course_registration.entity.StudentCourse;
import org.springframework.data.jpa.repository.JpaRepository;
import com.Afrobad.Acadex.features.course_registration.enums.StudentCourseStatus;
import java.util.List;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StudentCourseRepository extends JpaRepository<StudentCourse, Long> {

    List<StudentCourse> findByStudentStudentId(String studentId);

    List<StudentCourse> findByStudentStudentIdAndStatus(
            String studentId,
            StudentCourseStatus status
    );

    List<StudentCourse> findByStudentId(Long studentId);

    /** Rows of [section, distinct students]. Pass "" as exclude to count everyone. */
    @Query("""
        select sc.section, count(distinct sc.student.id)
        from StudentCourse sc
        where sc.status = :status
          and sc.academicYear = :year
          and lower(sc.semester) = lower(:semester)
          and sc.section is not null
          and sc.student.studentId <> :exclude
        group by sc.section
        """)
    List<Object[]> countSectionSeats(
            @Param("status") StudentCourseStatus status,
            @Param("year") String year,
            @Param("semester") String semester,
            @Param("exclude") String excludeStudentId
    );

    /** Rows of [section, labSection, distinct students]. */
    @Query("""
        select sc.section, sc.labSection, count(distinct sc.student.id)
        from StudentCourse sc
        where sc.status = :status
          and sc.academicYear = :year
          and lower(sc.semester) = lower(:semester)
          and sc.section is not null
          and sc.labSection is not null
          and sc.student.studentId <> :exclude
        group by sc.section, sc.labSection
        """)
    List<Object[]> countLabSeats(
            @Param("status") StudentCourseStatus status,
            @Param("year") String year,
            @Param("semester") String semester,
            @Param("exclude") String excludeStudentId
    );
}

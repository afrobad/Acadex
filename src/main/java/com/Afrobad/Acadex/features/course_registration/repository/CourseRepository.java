package com.Afrobad.Acadex.features.course_registration.repository;

import com.Afrobad.Acadex.features.course_registration.entity.Course;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CourseRepository extends JpaRepository<Course, Long> {

    Optional<Course> findByCourseCode(String courseCode);

    boolean existsByCourseCode(String courseCode);

    @Query("""
        select c from Course c
        where c.active = true
          and (lower(c.department) = lower(:department)
               or lower(c.programName) = lower(:program))
        order by c.courseCode
        """)
    List<Course> findDepartmentCourses(
            @Param("department") String department,
            @Param("program") String program
    );
}

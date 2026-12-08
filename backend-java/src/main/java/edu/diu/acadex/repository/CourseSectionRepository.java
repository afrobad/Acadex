package edu.diu.acadex.repository;

import edu.diu.acadex.entity.CourseSection;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CourseSectionRepository extends JpaRepository<CourseSection, Long> {
    List<CourseSection> findByFacultyUserId(Long facultyUserId);
    List<CourseSection> findByCourseId(Long courseId);
    Optional<CourseSection> findByCourseIdAndSectionNameAndSemester(Long courseId, String sectionName, String semester);
}

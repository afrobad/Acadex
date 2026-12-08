package edu.diu.acadex.repository;

import edu.diu.acadex.entity.AssessmentTemplate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AssessmentTemplateRepository extends JpaRepository<AssessmentTemplate, Long> {
    List<AssessmentTemplate> findAllByOrderByCreatedAtDesc();
    List<AssessmentTemplate> findByCourseCodeIgnoreCaseOrderByCreatedAtDesc(String courseCode);
}

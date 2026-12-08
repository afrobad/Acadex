package edu.diu.acadex.repository;

import edu.diu.acadex.entity.AssessmentPlan;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AssessmentPlanRepository extends JpaRepository<AssessmentPlan, Long> {
    Optional<AssessmentPlan> findByCourseId(Long courseId);
    Optional<AssessmentPlan> findByCourse_CodeIgnoreCase(String code);
}

package edu.diu.acadex.repository;

import edu.diu.acadex.entity.AssessmentScore;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AssessmentScoreRepository extends JpaRepository<AssessmentScore, Long> {
    List<AssessmentScore> findByEnrollmentIdOrderByAssessmentIdAsc(Long enrollmentId);
    List<AssessmentScore> findByAssessmentSectionId(Long sectionId);
    Optional<AssessmentScore> findByAssessmentIdAndEnrollmentId(Long assessmentId, Long enrollmentId);
}

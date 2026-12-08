package edu.diu.acadex.repository;

import edu.diu.acadex.entity.Assessment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AssessmentRepository extends JpaRepository<Assessment, Long> {
    List<Assessment> findBySectionIdOrderByIdAsc(Long sectionId);
    List<Assessment> findBySectionId(Long sectionId);
}

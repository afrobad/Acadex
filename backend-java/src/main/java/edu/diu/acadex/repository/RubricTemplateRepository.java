package edu.diu.acadex.repository;

import edu.diu.acadex.entity.RubricTemplate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RubricTemplateRepository extends JpaRepository<RubricTemplate, Long> {
    List<RubricTemplate> findByFacultyIdOrderByCreatedAtDesc(Long facultyId);
    List<RubricTemplate> findAllByOrderByCreatedAtDesc();
}

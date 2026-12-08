package edu.diu.acadex.repository;

import edu.diu.acadex.entity.PolicyDocument;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PolicyDocumentRepository extends JpaRepository<PolicyDocument, Long> {
    Optional<PolicyDocument> findByDocCodeIgnoreCase(String docCode);
    List<PolicyDocument> findByTitleContainingIgnoreCaseOrSummaryContainingIgnoreCaseOrContentContainingIgnoreCase(
            String title, String summary, String content);
    List<PolicyDocument> findAllByOrderByDocCodeAsc();
}

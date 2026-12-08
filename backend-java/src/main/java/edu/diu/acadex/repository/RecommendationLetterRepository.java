package edu.diu.acadex.repository;

import edu.diu.acadex.entity.RecommendationLetter;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface RecommendationLetterRepository extends JpaRepository<RecommendationLetter, Long> {
    List<RecommendationLetter> findAllByOrderByCreatedAtDesc();
    List<RecommendationLetter> findByFacultyUserIdOrderByCreatedAtDesc(Long facultyUserId);
    Optional<RecommendationLetter> findByRefNumberIgnoreCase(String refNumber);
    Optional<RecommendationLetter> findByVerificationCodeIgnoreCase(String verificationCode);
}

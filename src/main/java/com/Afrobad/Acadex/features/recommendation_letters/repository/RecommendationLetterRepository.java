package com.Afrobad.Acadex.features.recommendation_letters.repository;
import com.Afrobad.Acadex.features.recommendation_letters.entity.RecommendationLetter; import org.springframework.data.jpa.repository.JpaRepository; import java.util.List;
public interface RecommendationLetterRepository extends JpaRepository<RecommendationLetter,Long>{List<RecommendationLetter> findByFacultyEmployeeIdOrderByUpdatedAtDesc(String employeeId);}

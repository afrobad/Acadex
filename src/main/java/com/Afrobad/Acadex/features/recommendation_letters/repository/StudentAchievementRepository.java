package com.Afrobad.Acadex.features.recommendation_letters.repository;
import com.Afrobad.Acadex.features.recommendation_letters.entity.StudentAchievement; import org.springframework.data.jpa.repository.JpaRepository; import java.util.List;
public interface StudentAchievementRepository extends JpaRepository<StudentAchievement,Long>{List<StudentAchievement> findByStudentStudentIdOrderByAchievedOnDesc(String studentId);}

package edu.diu.acadex.repository;

import edu.diu.acadex.entity.FacultyTask;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface FacultyTaskRepository extends JpaRepository<FacultyTask, Long> {
    List<FacultyTask> findAllByOrderByDueDateAscIdDesc();
    List<FacultyTask> findByStatusOrderByDueDateAscIdDesc(String status);
    List<FacultyTask> findByFacultyUserIdOrderByDueDateAscIdDesc(Long facultyUserId);
    List<FacultyTask> findByFacultyUserIdAndStatusOrderByDueDateAscIdDesc(Long facultyUserId, String status);
    long countByStatusNot(String status);
}

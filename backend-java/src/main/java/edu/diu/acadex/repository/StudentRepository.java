package edu.diu.acadex.repository;

import edu.diu.acadex.entity.Student;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface StudentRepository extends JpaRepository<Student, Long> {
    Optional<Student> findByStudentIdIgnoreCase(String studentId);
    Optional<Student> findByUserId(Long userId);
    List<Student> findByFullNameContainingIgnoreCaseOrStudentIdContainingIgnoreCase(String fullName, String studentId);
    List<Student> findAllByOrderByCreatedAtDesc();
}

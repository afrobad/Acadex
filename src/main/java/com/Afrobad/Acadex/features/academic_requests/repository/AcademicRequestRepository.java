package com.Afrobad.Acadex.features.academic_requests.repository;
import com.Afrobad.Acadex.features.academic_requests.entity.AcademicRequest; import org.springframework.data.jpa.repository.JpaRepository; import java.util.List;
public interface AcademicRequestRepository extends JpaRepository<AcademicRequest,Long>{ List<AcademicRequest> findByStudentStudentIdOrderByCreatedAtDesc(String studentId); List<AcademicRequest> findByAssignedFacultyEmployeeIdOrderByCreatedAtDesc(String employeeId); }

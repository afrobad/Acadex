package com.Afrobad.Acadex.features.academic_requests.repository;
import com.Afrobad.Acadex.features.academic_requests.entity.CounsellingAppointment; import org.springframework.data.jpa.repository.JpaRepository; import java.util.List;
public interface CounsellingAppointmentRepository extends JpaRepository<CounsellingAppointment,Long>{List<CounsellingAppointment> findByFacultyEmployeeIdOrderByStartsAtAsc(String employeeId); List<CounsellingAppointment> findByStudentStudentIdOrderByStartsAtAsc(String studentId);}

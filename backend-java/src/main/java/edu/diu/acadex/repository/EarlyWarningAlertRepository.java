package edu.diu.acadex.repository;

import edu.diu.acadex.entity.EarlyWarningAlert;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface EarlyWarningAlertRepository extends JpaRepository<EarlyWarningAlert, Long> {
    List<EarlyWarningAlert> findByStudentIdOrderByCreatedAtDesc(Long studentId);
    List<EarlyWarningAlert> findBySectionIdOrderByCreatedAtDesc(Long sectionId);
    List<EarlyWarningAlert> findByStatusOrderByCreatedAtDesc(String status);
    List<EarlyWarningAlert> findBySectionIdInOrderByCreatedAtDesc(List<Long> sectionIds);
    List<EarlyWarningAlert> findByEnrollmentIdAndAlertType(Long enrollmentId, String alertType);
}

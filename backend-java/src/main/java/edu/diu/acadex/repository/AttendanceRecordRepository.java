package edu.diu.acadex.repository;

import edu.diu.acadex.entity.AttendanceRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AttendanceRecordRepository extends JpaRepository<AttendanceRecord, Long> {
    List<AttendanceRecord> findByEnrollmentIdOrderByClassDateDesc(Long enrollmentId);
}

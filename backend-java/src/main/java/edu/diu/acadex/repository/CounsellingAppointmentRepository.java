package edu.diu.acadex.repository;

import edu.diu.acadex.entity.CounsellingAppointment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.Collection;

public interface CounsellingAppointmentRepository extends JpaRepository<CounsellingAppointment, Long> {
    Optional<CounsellingAppointment> findByTicket_Id(Long ticketId);
    List<CounsellingAppointment> findAllByOrderByCreatedAtDesc();
    @Query("select a from CounsellingAppointment a where a.mentorOrFaculty.id = :userId order by a.scheduledAt asc")
    List<CounsellingAppointment> findScheduledByStaff(@Param("userId") Long userId);
    List<CounsellingAppointment> findByStudent_IdOrderByScheduledAtAsc(Long studentId);
    @Query("select a from CounsellingAppointment a where a.mentorOrFaculty.id = :userId and a.status in :statuses")
    List<CounsellingAppointment> findActiveByStaffAndStatus(@Param("userId") Long userId, @Param("statuses") Collection<String> statuses);
}

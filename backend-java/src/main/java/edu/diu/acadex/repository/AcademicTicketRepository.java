package edu.diu.acadex.repository;

import edu.diu.acadex.entity.AcademicTicket;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AcademicTicketRepository extends JpaRepository<AcademicTicket, Long> {
    Optional<AcademicTicket> findByTicketCodeIgnoreCase(String ticketCode);
    List<AcademicTicket> findAllByOrderByCreatedAtDesc();
    List<AcademicTicket> findByStatusOrderByCreatedAtDesc(String status);
    List<AcademicTicket> findByPriorityOrderByCreatedAtDesc(String priority);
    List<AcademicTicket> findByCategoryOrderByCreatedAtDesc(String category);
    long countByStatusIn(List<String> statuses);
    List<AcademicTicket> findByAssignee_IdOrderByCreatedAtDesc(Long assigneeId);
    List<AcademicTicket> findByAssigneeIsNullOrderByCreatedAtDesc();
    List<AcademicTicket> findBySection_IdOrderByCreatedAtDesc(Long sectionId);
}

package edu.diu.acadex.repository;

import edu.diu.acadex.entity.MentorAssignment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MentorAssignmentRepository extends JpaRepository<MentorAssignment, Long> {
    List<MentorAssignment> findByMentorUserId(Long mentorUserId);
}

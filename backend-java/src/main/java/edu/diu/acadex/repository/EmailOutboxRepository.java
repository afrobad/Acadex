package edu.diu.acadex.repository;

import edu.diu.acadex.entity.EmailOutbox;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface EmailOutboxRepository extends JpaRepository<EmailOutbox, Long> {
    List<EmailOutbox> findAllByOrderByCreatedAtDesc();
}

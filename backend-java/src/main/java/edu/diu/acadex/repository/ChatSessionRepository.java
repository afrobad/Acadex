package edu.diu.acadex.repository;

import edu.diu.acadex.entity.ChatSession;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ChatSessionRepository extends JpaRepository<ChatSession, Long> {
    Optional<ChatSession> findBySessionKey(String sessionKey);
    List<ChatSession> findAllByOrderByUpdatedAtDesc();
}

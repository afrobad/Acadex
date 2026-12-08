package edu.diu.acadex.service;

import edu.diu.acadex.entity.AuditLog;
import edu.diu.acadex.repository.AuditLogRepository;
import edu.diu.acadex.security.JwtAuthFilter.AuthPrincipal;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

@Service
public class AuditService {

    private final AuditLogRepository auditLogRepository;

    public AuditService(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    public AuditLog record(String actor, String actionType, String entityType, String entityId, String description) {
        AuditLog log = new AuditLog();
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuthPrincipal p) {
            log.setUserId(p.userId());
            log.setActor(actor != null && !actor.isBlank() ? actor : p.fullName());
            log.setActorRole(p.activeRole());
        } else {
            log.setActor(actor != null && !actor.isBlank() ? actor : "Acadex System");
            log.setActorRole("SYSTEM");
        }
        log.setActionType(actionType);
        log.setEntityType(entityType);
        log.setEntityId(entityId);
        log.setDescription(description);
        return auditLogRepository.save(log);
    }
}

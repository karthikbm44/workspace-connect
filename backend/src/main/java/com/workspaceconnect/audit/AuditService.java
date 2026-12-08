package com.workspaceconnect.audit;

import com.workspaceconnect.common.OfficeClock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Records important administrative actions. Never pass secrets or personal content in {@code detail}. */
@Service
public class AuditService {

    private final AuditLogRepository repo;
    private final OfficeClock clock;

    public AuditService(AuditLogRepository repo, OfficeClock clock) {
        this.repo = repo;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void record(Long actorId, String action, String targetType, Long targetId, String detail) {
        repo.save(new AuditLog(actorId, action, targetType, targetId, detail, clock.now()));
    }
}

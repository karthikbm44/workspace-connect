package com.workspaceconnect.notification;

import com.workspaceconnect.common.OfficeClock;
import com.workspaceconnect.common.exception.ApiException;
import java.util.Collection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationService {

    private final NotificationRepository repo;
    private final OfficeClock clock;

    public NotificationService(NotificationRepository repo, OfficeClock clock) {
        this.repo = repo;
        this.clock = clock;
    }

    @Transactional
    public void notify(Long userId, String type, String message) {
        repo.save(new Notification(userId, type, truncate(message), clock.now()));
    }

    @Transactional
    public void notifyAll(Collection<Long> userIds, String type, String message) {
        userIds.forEach(id -> notify(id, type, message));
    }

    @Transactional(readOnly = true)
    public Page<Notification> list(Long userId, int page, int size) {
        return repo.findByUserIdOrderByCreatedAtDescIdDesc(userId, PageRequest.of(Math.max(page, 0), clamp(size)));
    }

    @Transactional(readOnly = true)
    public long unreadCount(Long userId) {
        return repo.countByUserIdAndReadAtIsNull(userId);
    }

    @Transactional
    public void markRead(Long userId, Long id) {
        Notification n = repo.findByIdAndUserId(id, userId)
                .orElseThrow(() -> ApiException.notFound("Notification not found"));
        n.markRead(clock.now());
    }

    @Transactional
    public void markAllRead(Long userId) {
        repo.markAllRead(userId, clock.now());
    }

    private static int clamp(int size) {
        return Math.min(Math.max(size, 1), 50);
    }

    private static String truncate(String s) {
        return s.length() <= 500 ? s : s.substring(0, 497) + "...";
    }
}

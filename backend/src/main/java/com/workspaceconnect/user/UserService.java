package com.workspaceconnect.user;

import com.workspaceconnect.audit.AuditService;
import com.workspaceconnect.common.OfficeClock;
import com.workspaceconnect.common.exception.ApiException;
import com.workspaceconnect.config.AppProperties;
import com.workspaceconnect.notification.NotificationService;
import java.util.List;
import java.util.Locale;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    public static final int MIN_PASSWORD_LENGTH = 12;

    private final UserRepository repo;
    private final PasswordEncoder encoder;
    private final OfficeClock clock;
    private final AuditService audit;
    private final NotificationService notifications;
    private final AppProperties props;

    public UserService(UserRepository repo, PasswordEncoder encoder, OfficeClock clock, AuditService audit,
                       NotificationService notifications, AppProperties props) {
        this.repo = repo;
        this.encoder = encoder;
        this.clock = clock;
        this.audit = audit;
        this.notifications = notifications;
        this.props = props;
    }

    static final long MAX_PENDING = 50;

    /**
     * Public sign-up request. Creates an inactive, pending EMPLOYEE account for an administrator to approve.
     * Returns normally even when the email is already registered so the form cannot be used to discover accounts.
     */
    @Transactional
    public void register(String fullName, String email, String password) {
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        List<String> domains = props.registration() == null || props.registration().allowedDomains() == null
                ? List.of() : props.registration().allowedDomains();
        List<String> allowed = domains.stream().map(d -> d.trim().toLowerCase(Locale.ROOT))
                .filter(d -> !d.isEmpty()).toList();
        if (!allowed.isEmpty()) {
            String domain = normalized.substring(normalized.lastIndexOf('@') + 1);
            if (!allowed.contains(domain)) {
                throw ApiException.badRequest("Registration is limited to approved company email addresses");
            }
        }
        validatePassword(password);
        if (repo.existsByEmailIgnoreCase(normalized)) {
            return;
        }
        if (repo.countByPendingTrue() >= MAX_PENDING) {
            throw ApiException.tooManyRequests("Too many pending requests. Please contact an administrator.");
        }
        User u = new User(fullName.trim(), normalized, encoder.encode(password), Role.EMPLOYEE, clock.now());
        u.setActive(false);
        u.setPending(true);
        repo.save(u);
        List<Long> approvers = repo.findByRoleInAndActiveTrue(List.of(Role.MANAGER, Role.ADMIN)).stream()
                .map(User::getId).toList();
        notifications.notifyAll(approvers, "ACCOUNT_REQUEST",
                "New account request from " + u.getFullName() + " is waiting for approval.");
    }

    @Transactional
    public User approve(Long actorId, Long id) {
        User u = get(id);
        if (!u.isPending()) {
            throw ApiException.conflict("This account is not awaiting approval");
        }
        u.setPending(false);
        u.setActive(true);
        u.touch(clock.now());
        audit.record(actorId, "ACCOUNT_APPROVED", "USER", id, null);
        return u;
    }

    /** Declines a sign-up request. Pending accounts have no activity, so the record is removed. */
    @Transactional
    public void reject(Long actorId, Long id) {
        User u = get(id);
        if (!u.isPending()) {
            throw ApiException.conflict("This account is not awaiting approval");
        }
        repo.delete(u);
        audit.record(actorId, "ACCOUNT_REQUEST_REJECTED", "USER", id, null);
    }

    public long count() {
        return repo.count();
    }

    @Transactional(readOnly = true)
    public User get(Long id) {
        return repo.findById(id).orElseThrow(() -> ApiException.notFound("User not found"));
    }

    @Transactional(readOnly = true)
    public List<User> listActive() {
        return repo.findByActiveTrueOrderByFullNameAsc();
    }

    @Transactional(readOnly = true)
    public List<User> listAll() {
        return repo.findAllByOrderByFullNameAsc();
    }

    @Transactional
    public User create(String fullName, String email, String password, Role role) {
        validatePassword(password);
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        if (repo.existsByEmailIgnoreCase(normalized)) {
            throw ApiException.conflict("An account with this email already exists");
        }
        return repo.save(new User(fullName.trim(), normalized, encoder.encode(password), role, clock.now()));
    }

    @Transactional
    public User createByAdmin(Long actorId, String fullName, String email, String password, Role role) {
        User u = create(fullName, email, password, role);
        audit.record(actorId, "USER_CREATED", "USER", u.getId(), "role=" + role);
        return u;
    }

    @Transactional
    public User updateByAdmin(Long actorId, Long id, Role role, Boolean active) {
        User u = get(id);
        boolean demotesSelf = u.getId().equals(actorId)
                && ((role != null && role != Role.ADMIN) || Boolean.FALSE.equals(active));
        if (demotesSelf) {
            throw ApiException.badRequest("You cannot remove your own administrator access or deactivate yourself");
        }
        if (role != null && role != u.getRole()) {
            u.setRole(role);
            audit.record(actorId, "USER_ROLE_CHANGED", "USER", id, "role=" + role);
        }
        if (active != null && active != u.isActive()) {
            u.setActive(active);
            if (active) {
                u.setPending(false);
            }
            audit.record(actorId, active ? "USER_ACTIVATED" : "USER_DEACTIVATED", "USER", id, null);
        }
        u.touch(clock.now());
        return u;
    }

    @Transactional
    public User updateProfile(Long id, String fullName) {
        User u = get(id);
        u.setFullName(fullName.trim());
        u.touch(clock.now());
        return u;
    }

    @Transactional
    public void changePassword(Long id, String currentPassword, String newPassword) {
        User u = get(id);
        if (!encoder.matches(currentPassword, u.getPasswordHash())) {
            throw ApiException.badRequest("Current password is incorrect");
        }
        validatePassword(newPassword);
        u.setPasswordHash(encoder.encode(newPassword));
        u.touch(clock.now());
    }

    private static void validatePassword(String password) {
        if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
            throw ApiException.badRequest("Password must be at least " + MIN_PASSWORD_LENGTH + " characters");
        }
    }
}

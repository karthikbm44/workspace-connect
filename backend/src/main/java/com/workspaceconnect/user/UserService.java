package com.workspaceconnect.user;

import com.workspaceconnect.audit.AuditService;
import com.workspaceconnect.auth.MailService;
import com.workspaceconnect.common.OfficeClock;
import com.workspaceconnect.common.exception.ApiException;
import com.workspaceconnect.config.AppProperties;
import com.workspaceconnect.notification.NotificationService;
import com.workspaceconnect.social.ImageStorageService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class UserService {

    public static final int MIN_PASSWORD_LENGTH = 12;
    static final Duration OTP_VALID_FOR = Duration.ofMinutes(10);
    static final int MAX_OTP_REQUESTS_PER_HOUR = 5;

    private final UserRepository repo;
    private final PasswordChangeOtpRepository otpRepo;
    private final PasswordEncoder encoder;
    private final OfficeClock clock;
    private final AuditService audit;
    private final NotificationService notifications;
    private final AppProperties props;
    private final MailService mail;
    private final ImageStorageService images;
    private final String publicUrl;
    private final SecureRandom secureRandom = new SecureRandom();

    public UserService(UserRepository repo, PasswordChangeOtpRepository otpRepo, PasswordEncoder encoder,
                       OfficeClock clock, AuditService audit, NotificationService notifications,
                       AppProperties props, MailService mail, ImageStorageService images,
                       @Value("${app.public-url:http://localhost:5173}") String publicUrl) {
        this.repo = repo;
        this.otpRepo = otpRepo;
        this.encoder = encoder;
        this.clock = clock;
        this.audit = audit;
        this.notifications = notifications;
        this.props = props;
        this.mail = mail;
        this.images = images;
        this.publicUrl = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
    }

    static final long MAX_PENDING = 50;

    /**
     * Public sign-up request. Creates an inactive, pending EMPLOYEE account for an administrator to approve.
     * Returns normally even when the email is already registered so the form cannot be used to discover accounts.
     */
    @Transactional
    public void register(String firstName, String lastName, String email, String phone, String password) {
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        List<String> domains = props.registration() == null || props.registration().allowedDomains() == null
                ? List.of() : props.registration().allowedDomains();
        List<String> allowed = domains.stream().map(d -> d.trim().toLowerCase(Locale.ROOT))
                .filter(d -> !d.isEmpty()).toList();
        if (!allowed.isEmpty()) {
            String domain = normalized.substring(normalized.lastIndexOf('@') + 1);
            if (!allowed.contains(domain)) {
                throw ApiException.badRequest("Registration is limited to approved email addresses");
            }
        }
        validatePassword(password);
        if (repo.existsByEmailIgnoreCase(normalized)) {
            return;
        }
        if (repo.countByPendingTrue() >= MAX_PENDING) {
            throw ApiException.tooManyRequests("Too many pending requests. Please contact an administrator.");
        }
        User u = new User(firstName.trim() + " " + lastName.trim(), normalized, encoder.encode(password),
                Role.EMPLOYEE, clock.now());
        u.setPhone(phone);
        u.setActive(false);
        u.setPending(true);
        repo.save(u);
        List<Long> approvers = repo.findByRoleInAndActiveTrue(List.of(Role.MANAGER, Role.ADMIN)).stream()
                .map(User::getId).toList();
        notifications.notifyAll(approvers, "ACCOUNT_REQUEST",
                "New account request from " + u.getFullName() + " is waiting for approval.");
        // One separate email per administrator, so their addresses are never shown to each other.
        repo.findByRoleInAndActiveTrue(List.of(Role.ADMIN)).forEach(admin ->
                mail.sendAccountRequestNotice(admin.getEmail(), u.getFullName(), u.getEmail(), publicUrl + "/admin"));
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
        mail.sendAccountApproved(u.getEmail(), u.getFullName(), publicUrl + "/login");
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
    public User updateProfilePhoto(Long id, MultipartFile file) {
        User u = get(id);
        String oldKey = u.getProfileImageKey();
        String newKey = images.store(file);
        u.setProfileImageKey(newKey);
        u.touch(clock.now());
        if (oldKey != null) {
            images.delete(oldKey);
        }
        return u;
    }

    @Transactional
    public User deleteProfilePhoto(Long id) {
        User u = get(id);
        String oldKey = u.getProfileImageKey();
        u.setProfileImageKey(null);
        u.touch(clock.now());
        if (oldKey != null) {
            images.delete(oldKey);
        }
        return u;
    }

    /** Sets a new password without asking for the old one. Only for flows that already proved ownership. */
    @Transactional
    public void setNewPassword(Long id, String newPassword) {
        User u = get(id);
        validatePassword(newPassword);
        u.setPasswordHash(encoder.encode(newPassword));
        u.touch(clock.now());
    }

    @Transactional
    public void requestPasswordChangeOtp(Long userId, String currentPassword, String newPassword) {
        User u = get(userId);
        if (!encoder.matches(currentPassword, u.getPasswordHash())) {
            throw ApiException.badRequest("Current password is incorrect");
        }
        validatePassword(newPassword);
        if (currentPassword.equals(newPassword)) {
            throw ApiException.badRequest("New password must be different from current password");
        }
        Instant now = clock.now();
        if (otpRepo.countByUserIdAndCreatedAtAfter(userId, now.minus(Duration.ofHours(1))) >= MAX_OTP_REQUESTS_PER_HOUR) {
            throw ApiException.tooManyRequests("Too many verification code requests. Please try again later.");
        }
        for (PasswordChangeOtp old : otpRepo.findByUserIdAndUsedAtIsNull(userId)) {
            old.setUsedAt(now);
        }
        int code = secureRandom.nextInt(1_000_000);
        String otp = String.format(Locale.ROOT, "%06d", code);
        otpRepo.save(new PasswordChangeOtp(userId, hashOtp(userId, otp), now.plus(OTP_VALID_FOR), now));
        mail.sendPasswordChangeOtp(u.getEmail(), u.getFullName(), otp, OTP_VALID_FOR.toMinutes());
        notifications.notify(userId, "PASSWORD_OTP", "Your password change verification code is " + otp);
    }

    @Transactional
    public void confirmPasswordChange(Long userId, String currentPassword, String newPassword, String otp) {
        User u = get(userId);
        if (!encoder.matches(currentPassword, u.getPasswordHash())) {
            throw ApiException.badRequest("Current password is incorrect");
        }
        validatePassword(newPassword);
        if (otp == null || !otp.trim().matches("^[0-9]{6}$")) {
            throw ApiException.badRequest("Verification code must be exactly 6 digits");
        }
        Instant now = clock.now();
        PasswordChangeOtp token = otpRepo.findByUserIdAndOtpHashAndUsedAtIsNull(userId, hashOtp(userId, otp.trim()))
                .orElse(null);
        if (token == null || token.getUsedAt() != null || !now.isBefore(token.getExpiresAt())) {
            throw ApiException.badRequest("Verification code is invalid or has expired. Please request a new code.");
        }
        token.setUsedAt(now);
        for (PasswordChangeOtp other : otpRepo.findByUserIdAndUsedAtIsNull(userId)) {
            other.setUsedAt(now);
        }
        u.setPasswordHash(encoder.encode(newPassword));
        u.touch(now);
        audit.record(userId, "PASSWORD_CHANGED", "USER", userId, null);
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

    public static String hashOtp(Long userId, String otp) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest((userId + ":" + otp).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void validatePassword(String password) {
        if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
            throw ApiException.badRequest("Password must be at least " + MIN_PASSWORD_LENGTH + " characters");
        }
    }
}

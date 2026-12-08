package com.workspaceconnect.auth;

import com.workspaceconnect.audit.AuditService;
import com.workspaceconnect.common.OfficeClock;
import com.workspaceconnect.common.exception.ApiException;
import com.workspaceconnect.user.User;
import com.workspaceconnect.user.UserRepository;
import com.workspaceconnect.user.UserService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** "Forgot password": emails a one-time link and sets the new password when the link is used. */
@Service
public class PasswordResetService {

    static final Duration VALID_FOR = Duration.ofMinutes(30);
    /** At most this many reset emails per account per hour, so the form cannot be used to flood a mailbox. */
    static final int MAX_REQUESTS_PER_HOUR = 3;

    private final SecureRandom random = new SecureRandom();
    private final UserRepository users;
    private final PasswordResetTokenRepository tokens;
    private final UserService userService;
    private final MailService mail;
    private final AuditService audit;
    private final OfficeClock clock;
    private final String publicUrl;

    public PasswordResetService(UserRepository users, PasswordResetTokenRepository tokens, UserService userService,
                                MailService mail, AuditService audit, OfficeClock clock,
                                @Value("${app.public-url:http://localhost:5173}") String publicUrl) {
        this.users = users;
        this.tokens = tokens;
        this.userService = userService;
        this.mail = mail;
        this.audit = audit;
        this.clock = clock;
        this.publicUrl = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
    }

    /**
     * Starts a reset. Returns normally whether or not the email belongs to an account, so the form cannot be used to
     * find out who has an account. Only active accounts get an email.
     */
    @Transactional
    public void request(String email) {
        User user = users.findByEmailIgnoreCase(email.trim().toLowerCase(Locale.ROOT)).orElse(null);
        if (user == null || !user.isActive()) {
            return;
        }
        Instant now = clock.now();
        if (tokens.countByUserIdAndCreatedAtAfter(user.getId(), now.minus(Duration.ofHours(1)))
                >= MAX_REQUESTS_PER_HOUR) {
            return;
        }
        // A new request replaces any link that has not been used yet.
        for (PasswordResetToken old : tokens.findByUserIdAndUsedAtIsNull(user.getId())) {
            old.setUsedAt(now);
        }
        byte[] raw = new byte[32];
        random.nextBytes(raw);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        tokens.save(new PasswordResetToken(user.getId(), hash(token), now.plus(VALID_FOR), now));
        mail.sendPasswordReset(user.getEmail(), user.getFullName(),
                publicUrl + "/reset-password?token=" + token, VALID_FOR.toMinutes());
    }

    /** Sets the new password if the link is valid, unused and not expired. The link then stops working. */
    @Transactional
    public void reset(String token, String newPassword) {
        Instant now = clock.now();
        PasswordResetToken t = tokens.findByTokenHash(hash(token)).orElse(null);
        if (t == null || t.getUsedAt() != null || !now.isBefore(t.getExpiresAt())) {
            throw ApiException.badRequest("This reset link is invalid or has expired. Please request a new one.");
        }
        User user = users.findById(t.getUserId()).filter(User::isActive)
                .orElseThrow(() -> ApiException.badRequest(
                        "This reset link is invalid or has expired. Please request a new one."));
        userService.setNewPassword(user.getId(), newPassword);
        t.setUsedAt(now);
        for (PasswordResetToken other : tokens.findByUserIdAndUsedAtIsNull(user.getId())) {
            other.setUsedAt(now);
        }
        audit.record(user.getId(), "PASSWORD_RESET", "USER", user.getId(), null);
    }

    static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}

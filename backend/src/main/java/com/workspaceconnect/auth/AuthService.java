package com.workspaceconnect.auth;

import com.workspaceconnect.common.OfficeClock;
import com.workspaceconnect.common.exception.ApiException;
import com.workspaceconnect.security.JwtService;
import com.workspaceconnect.user.User;
import com.workspaceconnect.user.UserRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class AuthService {

    private static final int MAX_FAILURES = 5;
    private static final Duration LOCK_WINDOW = Duration.ofMinutes(15);
    /** Pre-computed hash so unknown-email logins cost the same as known ones. */
    private final String dummyHash;

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final OfficeClock clock;
    private final ConcurrentHashMap<String, Attempts> attempts = new ConcurrentHashMap<>();

    public AuthService(UserRepository users, PasswordEncoder encoder, JwtService jwt, OfficeClock clock) {
        this.users = users;
        this.encoder = encoder;
        this.jwt = jwt;
        this.clock = clock;
        this.dummyHash = encoder.encode("not-a-real-password");
    }

    public record LoginResult(User user, String token) {
    }

    public LoginResult login(String email, String password) {
        String key = email.trim().toLowerCase(Locale.ROOT);
        Instant now = clock.now();
        Attempts a = attempts.get(key);
        if (a != null && a.failures >= MAX_FAILURES && now.isBefore(a.lastFailure.plus(LOCK_WINDOW))) {
            throw ApiException.tooManyRequests("Too many failed attempts. Try again later.");
        }
        User user = users.findByEmailIgnoreCase(key).orElse(null);
        boolean passwordOk = encoder.matches(password, user != null ? user.getPasswordHash() : dummyHash)
                && user != null;
        if (passwordOk && user.isPending()) {
            // Only revealed to someone who proved they know the password they registered with.
            throw ApiException.forbidden("Your account is waiting for administrator approval.");
        }
        boolean ok = passwordOk && user.isActive();
        if (!ok) {
            attempts.merge(key, new Attempts(1, now), (old, n) ->
                    now.isAfter(old.lastFailure.plus(LOCK_WINDOW)) ? n : new Attempts(old.failures + 1, now));
            throw ApiException.unauthorized("Invalid email or password");
        }
        attempts.remove(key);
        return new LoginResult(user, jwt.issue(user.getId(), now));
    }

    private record Attempts(int failures, Instant lastFailure) {
    }
}

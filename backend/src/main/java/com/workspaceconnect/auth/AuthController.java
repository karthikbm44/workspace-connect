package com.workspaceconnect.auth;

import com.workspaceconnect.config.AppProperties;
import com.workspaceconnect.security.CurrentUser;
import com.workspaceconnect.security.JwtCookieFilter;
import com.workspaceconnect.user.UserService;
import com.workspaceconnect.user.dto.UserResponse;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    public record LoginRequest(@NotBlank @Size(max = 150) String email, @NotBlank @Size(max = 200) String password) {
    }

    public record ForgotPasswordRequest(@NotBlank @Size(max = 150) String email) {
    }

    public record ResetPasswordRequest(
            @NotBlank @Size(max = 100) String token,
            @NotBlank @Pattern(regexp = PASSWORD_REGEX,
                    message = "Password must be at least 12 characters with upper-case, lower-case, a number and a special character")
            String password) {
    }

    /** Letters only (with space, hyphen, apostrophe inside a name), 1-45 characters so first + last fits 100. */
    static final String NAME_REGEX = "^\\p{L}[\\p{L} '\\-]{0,44}$";
    /** Gmail address for now: 6-30 letters, digits or dots, not starting or ending with a dot. */
    static final String EMAIL_REGEX = "^[a-z0-9][a-z0-9.]{4,28}[a-z0-9]@gmail\\.com$";
    /** Exactly 10 digits. */
    static final String PHONE_REGEX = "^[0-9]{10}$";
    /** 12-200 characters with a lower-case letter, an upper-case letter, a digit and a special character. */
    static final String PASSWORD_REGEX = "^(?=.*[a-z])(?=.*[A-Z])(?=.*[0-9])(?=.*[^A-Za-z0-9]).{12,200}$";

    public record RegisterRequest(
            @NotBlank @Pattern(regexp = NAME_REGEX, message = "First name may contain letters only") String firstName,
            @NotBlank @Pattern(regexp = NAME_REGEX, message = "Last name may contain letters only") String lastName,
            @NotBlank @Pattern(regexp = EMAIL_REGEX, flags = Pattern.Flag.CASE_INSENSITIVE,
                    message = "Enter a valid Gmail address (name@gmail.com)") String email,
            @NotBlank @Pattern(regexp = PHONE_REGEX, message = "Mobile number must be exactly 10 digits") String phone,
            @NotBlank @Pattern(regexp = PASSWORD_REGEX,
                    message = "Password must be at least 12 characters with upper-case, lower-case, a number and a special character")
            String password) {
    }

    private final AuthService auth;
    private final AppProperties props;
    private final UserService users;
    private final PasswordResetService passwordReset;

    public AuthController(AuthService auth, AppProperties props, UserService users,
                          PasswordResetService passwordReset) {
        this.auth = auth;
        this.props = props;
        this.users = users;
        this.passwordReset = passwordReset;
    }

    /** Emails a one-time reset link. The reply is the same whether or not the email has an account. */
    @PostMapping("/forgot-password")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public java.util.Map<String, String> forgotPassword(@Valid @RequestBody ForgotPasswordRequest req) {
        passwordReset.request(req.email());
        return java.util.Map.of("message",
                "If an account exists for that email, a password reset link has been sent. It expires in 30 minutes.");
    }

    @PostMapping("/reset-password")
    public java.util.Map<String, String> resetPassword(@Valid @RequestBody ResetPasswordRequest req) {
        passwordReset.reset(req.token(), req.password());
        return java.util.Map.of("message", "Your password has been changed. You can now sign in.");
    }

    /** Public sign-up request; the account stays pending until an administrator approves it. */
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public java.util.Map<String, String> register(@Valid @RequestBody RegisterRequest req) {
        users.register(req.firstName(), req.lastName(), req.email(), req.phone(), req.password());
        return java.util.Map.of("message", "Request received. An administrator must approve your account before you can sign in.");
    }

    /** No-op endpoint; the response carries the XSRF-TOKEN cookie. */
    @GetMapping("/csrf")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void csrf() {
    }

    @PostMapping("/login")
    public UserResponse login(@Valid @RequestBody LoginRequest req, HttpServletResponse res) {
        AuthService.LoginResult result = auth.login(req.email(), req.password());
        res.addHeader(HttpHeaders.SET_COOKIE, sessionCookie(result.token(), props.jwt().ttl()).toString());
        return UserResponse.from(result.user());
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(HttpServletResponse res) {
        res.addHeader(HttpHeaders.SET_COOKIE, sessionCookie("", Duration.ZERO).toString());
    }

    private ResponseCookie sessionCookie(String value, Duration maxAge) {
        return ResponseCookie.from(JwtCookieFilter.COOKIE_NAME, value)
                .httpOnly(true)
                .secure(props.jwt().cookieSecure())
                .sameSite("Strict")
                .path("/")
                .maxAge(maxAge)
                .build();
    }
}

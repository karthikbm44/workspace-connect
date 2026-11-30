package com.workspaceconnect.auth;

import com.workspaceconnect.config.AppProperties;
import com.workspaceconnect.security.CurrentUser;
import com.workspaceconnect.security.JwtCookieFilter;
import com.workspaceconnect.user.UserService;
import com.workspaceconnect.user.dto.UserResponse;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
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

    public record RegisterRequest(@NotBlank @Size(max = 100) String fullName,
                                  @NotBlank @jakarta.validation.constraints.Email @Size(max = 150) String email,
                                  @NotBlank @Size(max = 200) String password) {
    }

    private final AuthService auth;
    private final AppProperties props;
    private final UserService users;

    public AuthController(AuthService auth, AppProperties props, UserService users) {
        this.auth = auth;
        this.props = props;
        this.users = users;
    }

    /** Public sign-up request; the account stays pending until an administrator approves it. */
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public java.util.Map<String, String> register(@Valid @RequestBody RegisterRequest req) {
        users.register(req.fullName(), req.email(), req.password());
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
        CurrentUser.get();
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

package com.workspaceconnect.user;

import com.workspaceconnect.common.exception.ApiException;
import com.workspaceconnect.security.CurrentUser;
import com.workspaceconnect.security.JwtCookieFilter;
import com.workspaceconnect.social.ImageStorageService;
import com.workspaceconnect.user.dto.ChangePasswordRequest;
import com.workspaceconnect.user.dto.CreateUserRequest;
import com.workspaceconnect.user.dto.RequestPasswordOtpRequest;
import com.workspaceconnect.user.dto.UpdateProfileRequest;
import com.workspaceconnect.user.dto.UpdateUserRequest;
import com.workspaceconnect.user.dto.UserResponse;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService users;
    private final ImageStorageService images;

    public UserController(UserService users, ImageStorageService images) {
        this.users = users;
        this.images = images;
    }

    @GetMapping("/me")
    public UserResponse me() {
        return UserResponse.from(users.get(CurrentUser.id()));
    }

    @PatchMapping("/me")
    public UserResponse updateMe(@Valid @RequestBody UpdateProfileRequest req) {
        return UserResponse.from(users.updateProfile(CurrentUser.id(), req.fullName()));
    }

    @PostMapping("/me/password/request-otp")
    public Map<String, String> requestPasswordOtp(@Valid @RequestBody RequestPasswordOtpRequest req) {
        users.requestPasswordChangeOtp(CurrentUser.id(), req.currentPassword(), req.newPassword());
        return Map.of("message", "A 6-digit verification code has been sent to your email.");
    }

    @PutMapping("/me/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(@Valid @RequestBody ChangePasswordRequest req, HttpServletResponse res) {
        users.confirmPasswordChange(CurrentUser.id(), req.currentPassword(), req.newPassword(), req.otp());
        // Clear session cookie so user signs in again with new password
        ResponseCookie cookie = ResponseCookie.from(JwtCookieFilter.COOKIE_NAME, "")
                .httpOnly(true)
                .secure(true)
                .sameSite("Strict")
                .path("/")
                .maxAge(Duration.ZERO)
                .build();
        res.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    @PostMapping(value = "/me/photo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public UserResponse updatePhoto(@RequestPart MultipartFile image) {
        return UserResponse.from(users.updateProfilePhoto(CurrentUser.id(), image));
    }

    @DeleteMapping("/me/photo")
    public UserResponse deletePhoto() {
        return UserResponse.from(users.deleteProfilePhoto(CurrentUser.id()));
    }

    @GetMapping("/{id}/photo")
    public ResponseEntity<FileSystemResource> getPhoto(@PathVariable Long id) {
        User u = users.get(id);
        if (u.getProfileImageKey() == null) {
            throw ApiException.notFound("Profile photo not found");
        }
        ImageStorageService.StoredImage img = images.load(u.getProfileImageKey());
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(img.contentType()))
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline")
                .cacheControl(CacheControl.noCache().cachePrivate())
                .body(new FileSystemResource(img.path()));
    }

    /** Active employees. Managers/admins can request the full list including inactive accounts. */
    @GetMapping
    public List<UserResponse> list(@RequestParam(defaultValue = "false") boolean all) {
        if (all) {
            if (!CurrentUser.role().isManagerOrAdmin()) {
                throw ApiException.forbidden("Not allowed");
            }
            return users.listAll().stream().map(UserResponse::from).toList();
        }
        return users.listActive().stream().map(UserResponse::from).toList();
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse create(@Valid @RequestBody CreateUserRequest req) {
        return UserResponse.from(users.createByAdmin(CurrentUser.id(), req.fullName(), req.email(),
                req.password(), req.role()));
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasRole('ADMIN')")
    public UserResponse approve(@PathVariable Long id) {
        return UserResponse.from(users.approve(CurrentUser.id(), id));
    }

    @DeleteMapping("/{id}/registration")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reject(@PathVariable Long id) {
        users.reject(CurrentUser.id(), id);
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public UserResponse update(@PathVariable Long id, @Valid @RequestBody UpdateUserRequest req) {
        return UserResponse.from(users.updateByAdmin(CurrentUser.id(), id, req.role(), req.active()));
    }
}

package com.workspaceconnect.user;

import com.workspaceconnect.security.CurrentUser;
import com.workspaceconnect.user.dto.ChangePasswordRequest;
import com.workspaceconnect.user.dto.CreateUserRequest;
import com.workspaceconnect.user.dto.UpdateProfileRequest;
import com.workspaceconnect.user.dto.UpdateUserRequest;
import com.workspaceconnect.user.dto.UserResponse;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService users;

    public UserController(UserService users) {
        this.users = users;
    }

    @GetMapping("/me")
    public UserResponse me() {
        return UserResponse.from(users.get(CurrentUser.id()));
    }

    @PatchMapping("/me")
    public UserResponse updateMe(@Valid @RequestBody UpdateProfileRequest req) {
        return UserResponse.from(users.updateProfile(CurrentUser.id(), req.fullName()));
    }

    @PutMapping("/me/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(@Valid @RequestBody ChangePasswordRequest req) {
        users.changePassword(CurrentUser.id(), req.currentPassword(), req.newPassword());
    }

    /** Active employees. Managers/admins can request the full list including inactive accounts. */
    @GetMapping
    public List<UserResponse> list(@org.springframework.web.bind.annotation.RequestParam(defaultValue = "false") boolean all) {
        if (all) {
            if (!CurrentUser.role().isManagerOrAdmin()) {
                throw com.workspaceconnect.common.exception.ApiException.forbidden("Not allowed");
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

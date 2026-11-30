package com.workspaceconnect.user.dto;

import com.workspaceconnect.user.User;

public record UserResponse(Long id, String fullName, String email, String role, boolean active, boolean pending) {

    public static UserResponse from(User u) {
        return new UserResponse(u.getId(), u.getFullName(), u.getEmail(), u.getRole().name(), u.isActive(),
                u.isPending());
    }
}

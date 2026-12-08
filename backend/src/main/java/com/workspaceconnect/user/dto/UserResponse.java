package com.workspaceconnect.user.dto;

import com.workspaceconnect.user.User;
import java.time.Instant;

public record UserResponse(
        Long id,
        String fullName,
        String email,
        String phone,
        String role,
        boolean active,
        boolean pending,
        boolean hasProfileImage,
        Instant createdAt
) {

    public static UserResponse from(User u) {
        return new UserResponse(
                u.getId(),
                u.getFullName(),
                u.getEmail(),
                u.getPhone(),
                u.getRole().name(),
                u.isActive(),
                u.isPending(),
                u.getProfileImageKey() != null && !u.getProfileImageKey().isBlank(),
                u.getCreatedAt()
        );
    }
}

package com.workspaceconnect.user.dto;

import com.workspaceconnect.user.Role;

public record UpdateUserRequest(Role role, Boolean active) {
}

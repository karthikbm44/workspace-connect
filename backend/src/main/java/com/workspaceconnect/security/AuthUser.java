package com.workspaceconnect.security;

import com.workspaceconnect.user.Role;

public record AuthUser(Long id, Role role) {
}

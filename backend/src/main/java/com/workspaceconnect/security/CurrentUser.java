package com.workspaceconnect.security;

import com.workspaceconnect.common.exception.ApiException;
import com.workspaceconnect.user.Role;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** Access to the authenticated principal of the current request. */
public final class CurrentUser {

    private CurrentUser() {
    }

    public static AuthUser get() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof AuthUser u)) {
            throw ApiException.unauthorized("Authentication required");
        }
        return u;
    }

    public static Long id() {
        return get().id();
    }

    public static Role role() {
        return get().role();
    }
}

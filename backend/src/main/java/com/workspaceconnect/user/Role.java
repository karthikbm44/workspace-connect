package com.workspaceconnect.user;

public enum Role {
    EMPLOYEE, MANAGER, ADMIN;

    public boolean isManagerOrAdmin() {
        return this == MANAGER || this == ADMIN;
    }
}

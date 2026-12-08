package com.workspaceconnect.user;

public enum Role {
    EMPLOYEE, MANAGER, ADMIN,
    /** Display-only account for the screen in the work zone. It can show the rotating QR code and nothing else. */
    FACILITY;

    public boolean isManagerOrAdmin() {
        return this == MANAGER || this == ADMIN;
    }
}

package com.workspaceconnect.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RequestPasswordOtpRequest(
        @NotBlank @Size(max = 200) String currentPassword,
        @NotBlank @Pattern(regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*[0-9])(?=.*[^A-Za-z0-9]).{12,200}$",
                message = "Password must be at least 12 characters with upper-case, lower-case, a number and a special character")
        String newPassword
) {
}

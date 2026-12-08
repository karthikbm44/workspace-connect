package com.workspaceconnect.user;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PasswordChangeOtpRepository extends JpaRepository<PasswordChangeOtp, Long> {

    Optional<PasswordChangeOtp> findByUserIdAndOtpHashAndUsedAtIsNull(Long userId, String otpHash);

    List<PasswordChangeOtp> findByUserIdAndUsedAtIsNull(Long userId);

    long countByUserIdAndCreatedAtAfter(Long userId, Instant after);
}

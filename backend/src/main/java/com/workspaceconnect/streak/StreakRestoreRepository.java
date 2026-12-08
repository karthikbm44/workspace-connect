package com.workspaceconnect.streak;

import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StreakRestoreRepository extends JpaRepository<StreakRestore, Long> {

    List<StreakRestore> findByMissedDateBetween(LocalDate from, LocalDate to);

    List<StreakRestore> findByUserId(Long userId);

    boolean existsByUserIdAndRestoreMonth(Long userId, String restoreMonth);
}

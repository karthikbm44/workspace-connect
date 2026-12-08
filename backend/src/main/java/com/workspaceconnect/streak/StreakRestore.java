package com.workspaceconnect.streak;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;

/** One missed working day that a person restored so their streak carries on. */
@Entity
@Table(name = "streak_restores")
public class StreakRestore {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "missed_date", nullable = false)
    private LocalDate missedDate;

    /** The month (yyyy-MM) in which the restore was made. */
    @Column(name = "restore_month", nullable = false, length = 7)
    private String restoreMonth;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected StreakRestore() {
    }

    public StreakRestore(Long userId, LocalDate missedDate, String restoreMonth, Instant createdAt) {
        this.userId = userId;
        this.missedDate = missedDate;
        this.restoreMonth = restoreMonth;
        this.createdAt = createdAt;
    }

    public Long getUserId() {
        return userId;
    }

    public LocalDate getMissedDate() {
        return missedDate;
    }

    public String getRestoreMonth() {
        return restoreMonth;
    }
}

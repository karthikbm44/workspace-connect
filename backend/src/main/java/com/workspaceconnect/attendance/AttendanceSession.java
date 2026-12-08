package com.workspaceconnect.attendance;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "attendance_sessions")
public class AttendanceSession {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "work_date", nullable = false)
    private LocalDate workDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "work_mode", nullable = false, length = 20)
    private WorkMode workMode;

    /** Whether the employee chose to share this entry on the team presence view. */
    @Column(nullable = false)
    private boolean shared = true;

    /** Result of the office-network check at check-in: true/false, or null when not configured. */
    @Column(name = "on_office_network")
    private Boolean onOfficeNetwork;

    /** Set when the employee scanned the rotating code in the work zone. */
    @Column(name = "zone_verified_at")
    private Instant zoneVerifiedAt;

    @Column(name = "check_in_at")
    private Instant checkInAt;

    @Column(name = "check_out_at")
    private Instant checkOutAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AttendanceStatus status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected AttendanceSession() {
    }

    public AttendanceSession(Long userId, LocalDate workDate, WorkMode workMode, boolean shared, Instant now) {
        this.userId = userId;
        this.workDate = workDate;
        this.workMode = workMode;
        this.shared = shared;
        this.status = AttendanceStatus.PLANNED;
        this.createdAt = now;
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public LocalDate getWorkDate() {
        return workDate;
    }

    public WorkMode getWorkMode() {
        return workMode;
    }

    public void setWorkMode(WorkMode workMode) {
        this.workMode = workMode;
    }

    public boolean isShared() {
        return shared;
    }

    public void setShared(boolean shared) {
        this.shared = shared;
    }

    public Boolean getOnOfficeNetwork() {
        return onOfficeNetwork;
    }

    public void setOnOfficeNetwork(Boolean onOfficeNetwork) {
        this.onOfficeNetwork = onOfficeNetwork;
    }

    public Instant getZoneVerifiedAt() {
        return zoneVerifiedAt;
    }

    public void setZoneVerifiedAt(Instant zoneVerifiedAt) {
        this.zoneVerifiedAt = zoneVerifiedAt;
    }

    public Instant getCheckInAt() {
        return checkInAt;
    }

    public void setCheckInAt(Instant checkInAt) {
        this.checkInAt = checkInAt;
    }

    public Instant getCheckOutAt() {
        return checkOutAt;
    }

    public void setCheckOutAt(Instant checkOutAt) {
        this.checkOutAt = checkOutAt;
    }

    public AttendanceStatus getStatus() {
        return status;
    }

    public void setStatus(AttendanceStatus status) {
        this.status = status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}

package com.workspaceconnect.attendance;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AttendanceRepository extends JpaRepository<AttendanceSession, Long> {

    Optional<AttendanceSession> findByUserIdAndWorkDate(Long userId, LocalDate workDate);

    Optional<AttendanceSession> findByIdAndUserId(Long id, Long userId);

    List<AttendanceSession> findByWorkDateAndSharedTrueAndStatusNot(LocalDate workDate, AttendanceStatus status);

    List<AttendanceSession> findByUserIdAndWorkDateBetweenOrderByWorkDateAsc(Long userId, LocalDate from, LocalDate to);

    List<AttendanceSession> findByWorkDateBetween(LocalDate from, LocalDate to);

    @Query("select count(a) from AttendanceSession a where a.workDate between :from and :to "
            + "and a.workMode = com.workspaceconnect.attendance.WorkMode.OFFICE and a.checkInAt is not null "
            + "and a.onOfficeNetwork = true")
    long countNetworkVerifiedCheckIns(@Param("from") LocalDate from, @Param("to") LocalDate to);

    @Query("select count(a) from AttendanceSession a where a.workDate between :from and :to "
            + "and a.workMode = com.workspaceconnect.attendance.WorkMode.OFFICE and a.checkInAt is not null")
    long countOfficeCheckIns(@Param("from") LocalDate from, @Param("to") LocalDate to);
}

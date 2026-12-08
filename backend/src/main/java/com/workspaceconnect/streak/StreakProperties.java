package com.workspaceconnect.streak;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Streak settings. {@code holidays} are dates (yyyy-MM-dd) that are not working days: they never break a streak and
 * never count towards one. Set them with {@code app.streak.holidays} or the env var {@code STREAK_HOLIDAYS}
 * (comma-separated).
 */
@ConfigurationProperties(prefix = "app.streak")
public record StreakProperties(List<String> holidays) {
}

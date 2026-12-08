package com.workspaceconnect.streak;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Which days are working days: Monday to Friday, except the configured holidays. */
@Component
public class WorkCalendar {

    private final Set<LocalDate> holidays = new HashSet<>();

    public WorkCalendar(StreakProperties props) {
        if (props.holidays() != null) {
            for (String h : props.holidays()) {
                if (h != null && !h.isBlank()) {
                    holidays.add(LocalDate.parse(h.trim())); // fails at startup on a malformed date
                }
            }
        }
    }

    public boolean isWorkday(LocalDate d) {
        DayOfWeek w = d.getDayOfWeek();
        return w != DayOfWeek.SATURDAY && w != DayOfWeek.SUNDAY && !holidays.contains(d);
    }

    /** The closest working day strictly before {@code d}. */
    public LocalDate previousWorkday(LocalDate d) {
        LocalDate p = d.minusDays(1);
        while (!isWorkday(p)) {
            p = p.minusDays(1);
        }
        return p;
    }
}

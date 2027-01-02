package org.saha.ai.core;

import java.time.*;
import java.util.List;

/** One occurrence at a time, in the zone chosen when the daily reminder was set. */
public final class DailyReminder {
    private DailyReminder(){}
    public static Instant nextAfter(Instant after,LocalTime time,ZoneId zone){
        if(after==null||time==null||zone==null)throw new IllegalArgumentException("Invalid daily reminder.");
        LocalDate date=after.atZone(zone).toLocalDate();
        for(int day=0;day<370;day++){
            LocalDateTime local=date.plusDays(day).atTime(time);
            List<ZoneOffset> offsets=zone.getRules().getValidOffsets(local);
            // Skip days where the requested wall-clock time is nonexistent or ambiguous.
            if(offsets.size()!=1)continue;
            Instant due=local.toInstant(offsets.get(0));
            if(due.isAfter(after))return due;
        }
        throw new IllegalArgumentException("No unambiguous daily reminder time found.");
    }
}

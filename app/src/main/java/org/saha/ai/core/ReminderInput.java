package org.saha.ai.core;

import java.time.*;
import java.time.format.*;
import java.util.List;

/** Validate one user-selected local date/time without silently shifting an ambiguous wall time. */
public final class ReminderInput {
    private ReminderInput(){}
    public record Request(String message,Instant when){}
    public static Request parse(String message,String dateTime,Clock clock){
        String text=message==null?"":message.trim();
        if(text.isEmpty()||text.length()>2000)throw new IllegalArgumentException("Enter reminder text (1–2,000 characters).");
        LocalDateTime local;
        try{local=LocalDateTime.parse(dateTime==null?"":dateTime.trim(),DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm").withResolverStyle(ResolverStyle.STRICT));}
        catch(DateTimeException e){throw new IllegalArgumentException("Use a valid date and time: YYYY-MM-DD HH:mm.");}
        List<ZoneOffset> offsets=clock.getZone().getRules().getValidOffsets(local);
        if(offsets.size()!=1)throw new IllegalArgumentException("That local time is ambiguous or unavailable. Choose another time.");
        Instant when=local.toInstant(offsets.get(0));
        if(!when.isAfter(clock.instant()))throw new IllegalArgumentException("Choose a future time.");
        return new Request(text,when);
    }
}

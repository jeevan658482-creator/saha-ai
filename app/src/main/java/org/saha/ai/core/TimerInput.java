package org.saha.ai.core;

import java.util.regex.Pattern;

/** Explicit bounded timer request; clock app owns actual countdown and dismissal. */
public record TimerInput(int seconds,String label) {
    private static final Pattern COMMAND=Pattern.compile("^(?:(?:set|start)\\s+(?:a\\s+)?)?timer(?:\\s+for)?(?:\\s+(.+))?$",Pattern.CASE_INSENSITIVE);
    private static final Pattern DURATION=Pattern.compile("^(?:(\\d{1,5})\\s*(?:hours?|hrs?|h)\\s*(?:and\\s+)?)?(?:(\\d{1,5})\\s*(?:minutes?|mins?|m)\\s*(?:and\\s+)?)?(?:(\\d{1,5})\\s*(?:seconds?|secs?|s))?$",Pattern.CASE_INSENSITIVE);
    public static TimerInput parse(String text){
        if(text==null)return null;
        var command=COMMAND.matcher(text.trim());
        if(!command.matches())return null;
        String example="Use a timer duration such as 5 minutes, 1 hour 20 minutes, or 30 seconds (up to 24 hours).";
        String raw=command.group(1);
        if(raw==null)throw new IllegalArgumentException(example);
        String[] pieces=raw.trim().split("(?i)\\s+(?:for|named)\\s+",2);
        if(pieces[0].trim().matches("(?i).*\\band$"))throw new IllegalArgumentException(example);
        var duration=DURATION.matcher(pieces[0].trim());
        if(!duration.matches())throw new IllegalArgumentException(example);
        int hours=num(duration.group(1)),minutes=num(duration.group(2)),secs=num(duration.group(3));
        // Long before multiplying keeps malformed large numbers from overflowing.
        long total=hours*3600L+minutes*60L+secs;
        if(total<1||total>86400)throw new IllegalArgumentException(example);
        String label=pieces.length==2?pieces[1].trim():"Saha timer";
        if(label.isEmpty()||label.length()>100||label.codePoints().anyMatch(Character::isISOControl))throw new IllegalArgumentException("Timer label must be 1–100 characters.");
        return new TimerInput((int)total,label);
    }
    private static int num(String n){return n==null?0:Integer.parseInt(n);}
}

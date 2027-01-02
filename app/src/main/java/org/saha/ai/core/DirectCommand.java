package org.saha.ai.core;

import java.util.Locale;
import java.util.regex.*;

/** Conservative explicit intent aliases. No implied or model-generated actions. */
public final class DirectCommand {
    private DirectCommand(){}
    private static final int I=Pattern.CASE_INSENSITIVE;
    private static final Pattern POLITE=Pattern.compile("^(?:please\\s+|(?:can|could|would) you\\s+(?:please\\s+)?)",I);
    private static final Pattern SUPPORTED=Pattern.compile("^(?:calculate|open|launch|start app|note|take a note|take note|remember that|remind me|add|shopping|read|show|cancel reminder|alarm|set alarm|timer|set timer|set a timer|start timer|start a timer|calendar|draft|search|dial|ask local|ask ai)(?:\\s|:|$)",I);
    private static final Pattern NOTE=Pattern.compile("^(?:take (?:a )?note|remember that)\\s*[:]?\\s+(.+)$",I);
    private static final Pattern SHOPPING=Pattern.compile("^add (.+?) to (?:my |the )?shopping list$",I);
    private static final String TIME="(?:\\d{1,2}:\\d{2}(?:\\s*(?:am|pm))?|\\d{1,2}\\s*(?:am|pm))";
    private static final String TIMES=TIME+"(?:\\s+and\\s+(?:at )?"+TIME+")*";
    private static final String DATE="(?:today|tomorrow|\\d{4}-\\d{2}-\\d{2})";
    private static final Pattern DAILY=Pattern.compile("^remind me (?:every day|daily) at ("+TIME+") to (.+)$",I);
    private static final Pattern DAILY_TRAILING=Pattern.compile("^remind me to (.+?) (?:every day|daily) at ("+TIME+")$",I);
    private static final Pattern REMINDER=Pattern.compile("^remind me to (.+?)\\s+(?:("+DATE+")\\s+)?at ("+TIMES+")$",I);
    private static final Pattern REMINDER_AFTER=Pattern.compile("^remind me to (.+?)\\s+at ("+TIMES+")\\s+("+DATE+")$",I);
    private static final Pattern HOUR=Pattern.compile("(?i)\\b(\\d{1,2})(?=\\s*(?:am|pm)\\b)");
    public static String normalize(String original){
        if(original==null)return null;
        String text=original.trim();
        if(text.length()>2000)return text;
        Matcher polite=POLITE.matcher(text);
        if(polite.find()){
            String rest=text.substring(polite.end()).trim();
            if(SUPPORTED.matcher(rest).find())text=rest;
        }
        String lower=text.toLowerCase(Locale.ROOT);
        if(lower.equals("show my notes")||lower.equals("show notes")||lower.equals("read my notes"))return "read notes";
        if(lower.equals("show my shopping list")||lower.equals("show shopping list")||lower.equals("what's on my shopping list?")||lower.equals("what is on my shopping list?"))return "shopping list";
        if(lower.equals("show my reminders")||lower.equals("show reminders")||lower.equals("what are my reminders?"))return "read reminders";
        Matcher note=NOTE.matcher(text);if(note.matches())return "note "+note.group(1);
        Matcher shop=SHOPPING.matcher(text);if(shop.matches())return "shopping "+shop.group(1);
        Matcher daily=DAILY.matcher(text),dailyTrailing=DAILY_TRAILING.matcher(text);
        if(daily.matches())return daily(daily.group(1),daily.group(2));
        if(dailyTrailing.matches())return daily(dailyTrailing.group(2),dailyTrailing.group(1));
        Matcher before=REMINDER.matcher(text),after=REMINDER_AFTER.matcher(text);
        if(before.matches())return reminder(before.group(2),before.group(3),before.group(1));
        if(after.matches())return reminder(after.group(3),after.group(2),after.group(1));
        if(lower.startsWith("launch "))return "open "+stripQuestion(text.substring(7));
        if(lower.startsWith("start app "))return "open app "+stripQuestion(text.substring(10));
        if(lower.startsWith("open ")&&text.endsWith("?")&&!original.trim().equals(text))return stripQuestion(text);
        return text;
    }
    private static String stripQuestion(String name){return name.endsWith("?")?name.substring(0,name.length()-1).trim():name;}
    private static String daily(String time,String message){
        if(!time.contains(":"))time=HOUR.matcher(time).replaceFirst("$1:00");
        return "remind me daily at "+time+" to "+message;
    }
    private static String reminder(String date,String times,String message){
        // Canonicalize hour-only AM/PM values only in the time segment; preserve the note verbatim.
        String[] parts=times.split("(?i)\\s+and\\s+(?:at )?");
        for(int i=0;i<parts.length;i++)if(!parts[i].contains(":"))parts[i]=HOUR.matcher(parts[i]).replaceFirst("$1:00");
        return "remind me "+(date==null?"":date+" ")+"at "+String.join(" and ",parts)+" to "+message;
    }
}

package org.saha.ai.core;

import java.time.*;
import java.util.*;
import java.util.regex.*;

/** Deterministic baseline: only explicitly supported actions can execute. */
public final class CommandEngine {
    public interface Store {
        boolean save(String category, String value);
        List<String> read(String category);
    }
    public interface Reminders {
        boolean schedule(String message, Instant when);
        default List<String> list(){ return Collections.emptyList(); }
        default String cancelAt(Instant when){ return "No matching reminder."; }
    }
    private static final String TIME = "\\d{1,2}:\\d{2}(?:\\s*(?:am|pm))?";
    private static final String DATE = "(?:today|tomorrow|\\d{4}-\\d{2}-\\d{2})";
    private static final Pattern REMIND = Pattern.compile(
            "^remind me (?:(?:on )?("+DATE+")\\s+)?(?:at )?("+TIME+"(?:\\s+and\\s+(?:at )?"+TIME+")*)\\s+(?:to\\s+)?(.+)$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern TIME_PART = Pattern.compile(
            "^(\\d{1,2}):(\\d{2})(?:\\s*(am|pm))?$", Pattern.CASE_INSENSITIVE);
    public interface DraftActions {
        boolean whatsapp(String message);
        default String readWhatsApp(){return "WhatsApp notification access is not enabled.";}
        boolean calendar(String title, Instant start, Instant end);
    }
    private final DraftActions drafts;
    private static final Pattern CALENDAR = Pattern.compile(
        "^calendar (?:event )?(?:(?:on )?("+DATE+")\\s+)?(?:at )?(\\d{1,2}:\\d{2})\\s+to\\s+(\\d{1,2}:\\d{2})\\s+(.+)$",Pattern.CASE_INSENSITIVE);
    private static final Pattern CANCEL = Pattern.compile("^cancel reminder(?: (?:on )?("+DATE+"))?(?: at)? (\\d{1,2}:\\d{2})$",Pattern.CASE_INSENSITIVE);
    private final Store store;
    private final Reminders reminders;
    private final Clock clock;
    public CommandEngine(Store store, Reminders reminders, Clock clock) {
        this(store,reminders,clock,null);
    }
    public CommandEngine(Store store, Reminders reminders, Clock clock, DraftActions drafts) {
        this.drafts=drafts;
        this.store = Objects.requireNonNull(store);
        this.reminders = Objects.requireNonNull(reminders);
        this.clock = Objects.requireNonNull(clock);
    }
    public String handle(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "I didn't catch that. Try again.";
        String text = raw.trim();
        if (text.length() > 2000) return "Please shorten that command.";
        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.equals("read notes") || lower.equals("what did i note") ||
                lower.equals("ನೋಟ್ ಓದು") || lower.equals("ನಾನು ಏನು ಹೇಳಿದ್ದೆ") || lower.equals("ನೋಟ್ ಹೇಳು")) return read("notes");
        if (lower.equals("shopping list") || lower.equals("read shopping list") ||
                lower.equals("ತರಕಾರಿ ಪಟ್ಟಿ") || lower.equals("ತರಕಾರಿ ಲಿಸ್ಟ್")) return read("shopping");
        if (lower.equals("read reminders") || lower.equals("reminders") || lower.equals("ರಿಮೈಂಡರ್ ಹೇಳು")) {
            List<String> list=reminders.list();
            return list.isEmpty()?"No saved reminders.":String.join("; ",list);
        }
        Matcher cancel=CANCEL.matcher(text);
        if(cancel.matches()){
            LocalDate date=parseDate(cancel.group(1));
            Instant when=parseDate24(date,cancel.group(2));
            return when==null?"Invalid or ambiguous time.":reminders.cancelAt(when);
        }
        if(lower.equals("read whatsapp")||lower.equals("whatsapp messages")||lower.equals("ವಾಟ್ಸಾಪ್ ಮೆಸೇಜ್ ಓದು")){
            return drafts==null?"WhatsApp notification access is not enabled.":drafts.readWhatsApp();
        }
        if(lower.startsWith("draft whatsapp ")) {
            String message=text.substring("draft whatsapp ".length()).trim();
            if(message.isEmpty()) return "What should the WhatsApp draft say?";
            return drafts!=null && drafts.whatsapp(message)
                ? "WhatsApp draft opened. Choose the recipient and tap Send yourself."
                : "I could not open WhatsApp. No message was sent.";
        }
        Matcher calendar=CALENDAR.matcher(text);
        if(calendar.matches()){
            LocalDate date=parseDate(calendar.group(1));
            Instant start=parseDate24(date,calendar.group(2)),end=parseDate24(date,calendar.group(3));
            if(start==null||end==null||!start.isAfter(clock.instant())||!end.isAfter(start))
                return "Use a valid date and two future times, with end after start.";
            return drafts!=null && drafts.calendar(calendar.group(4).trim(),start,end)
                ? "Calendar draft opened. Review and tap Save."
                : "I could not open the calendar. No event was saved.";
        }
        if (lower.startsWith("note ") || lower.startsWith("note:") ||
                text.startsWith("ನೋಟ್ ಮಾಡು ") || text.startsWith("ನೋಟ್ ಮಾಡಿಕೋ ") ||
                text.startsWith("ನೆನಪಿಟ್ಟುಕೋ ")) {
            String prefix = text.startsWith("ನೋಟ್ ಮಾಡು ") ? "ನೋಟ್ ಮಾಡು " :
                    text.startsWith("ನೋಟ್ ಮಾಡಿಕೋ ") ? "ನೋಟ್ ಮಾಡಿಕೋ " :
                    text.startsWith("ನೆನಪಿಟ್ಟುಕೋ ") ? "ನೆನಪಿಟ್ಟುಕೋ " : "note";
            return save("notes", text.substring(prefix.length()).replaceFirst("^:", "").trim());
        }
        if(text.startsWith("ತರಕಾರಿ ಲಿಸ್ಟ್ ")) return save("shopping",text.substring("ತರಕಾರಿ ಲಿಸ್ಟ್ ".length()).trim());
        if(text.startsWith("ತರಕಾರಿ ಪಟ್ಟಿ ")) return save("shopping",text.substring("ತರಕಾರಿ ಪಟ್ಟಿ ".length()).trim());
        if (lower.startsWith("shopping ") || lower.startsWith("add to shopping list ")) {
            int length = lower.startsWith("shopping ") ? 9 : 21;
            return save("shopping", text.substring(length).trim());
        }
        Matcher m = REMIND.matcher(text);
        if (m.matches()) {
            LocalDate date=parseDate(m.group(1));
            if(date==null) return "That date is invalid. Try tomorrow or YYYY-MM-DD.";
            String[] parts = m.group(2).split("(?i)\\s+and\\s+(?:at )?");
            if (parts.length > 10) return "Please set at most ten reminders at a time.";
            String message = m.group(3).trim();
            if (message.toLowerCase(Locale.ROOT).startsWith("and "))
                return "Please specify each reminder time explicitly.";
            ZonedDateTime now = ZonedDateTime.now(clock);
            Map<Instant,String> times = new LinkedHashMap<>();
            // Validate the entire request before performing any scheduling.
            for (String part : parts) {
                Matcher tm = TIME_PART.matcher(part.trim());
                if (!tm.matches()) return "That time is invalid.";
                int hours = Integer.parseInt(tm.group(1)), minutes = Integer.parseInt(tm.group(2));
                String meridiem = tm.group(3);
                if (minutes > 59 || (meridiem == null && hours > 23) ||
                        (meridiem != null && (hours < 1 || hours > 12)))
                    return "That time is invalid. Try 16:20 or 4:20 pm.";
                if (meridiem != null) hours = hours % 12 + (meridiem.equalsIgnoreCase("pm") ? 12 : 0);
                LocalDateTime local = date.atTime(hours, minutes);
                List<ZoneOffset> offsets = clock.getZone().getRules().getValidOffsets(local);
                if (offsets.size() != 1) return "That local time is ambiguous or unavailable. Choose another time.";
                Instant when = local.toInstant(offsets.get(0));
                if (!when.isAfter(now.toInstant()))
                    return date.equals(now.toLocalDate()) ? "That time has passed today. Choose a later time." : "That date and time have passed. Choose a future date.";
                times.put(when, (date.equals(now.toLocalDate()) ? "" : date+" ")+local.toLocalTime());
            }
            List<String> scheduled = new ArrayList<>(), failed = new ArrayList<>();
            for (Map.Entry<Instant,String> time : times.entrySet()) {
                (reminders.schedule(message, time.getKey()) ? scheduled : failed).add(time.getValue());
            }
            if (scheduled.isEmpty()) return "I could not set the reminder. Check notification and exact alarm permission.";
            String result = (scheduled.size()==1 ? "Reminder set for " : "Reminders set for ")+String.join(", ",scheduled)+".";
            if (!failed.isEmpty()) result += " Not set: "+String.join(", ",failed)+". Check permissions.";
            return result;
        }
        return "I can save a note, read notes, add to a shopping list, or set a reminder. Try a supported command.";
    }
    private LocalDate parseDate(String value){
        LocalDate today=LocalDate.now(clock);
        if(value==null||value.equalsIgnoreCase("today"))return today;
        if(value.equalsIgnoreCase("tomorrow"))return today.plusDays(1);
        try{return LocalDate.parse(value);}catch(DateTimeException e){return null;}
    }
    private Instant parseDate24(LocalDate date,String time){
        if(date==null)return null;
        try{
            LocalTime t=LocalTime.parse(time,java.time.format.DateTimeFormatter.ofPattern("H:mm")
                .withResolverStyle(java.time.format.ResolverStyle.STRICT));
            LocalDateTime local=date.atTime(t);
            List<ZoneOffset> offsets=clock.getZone().getRules().getValidOffsets(local);
            return offsets.size()==1 ? local.toInstant(offsets.get(0)) : null;
        }catch(DateTimeException e){return null;}
    }
    private String save(String category, String value) {
        if (value.isEmpty()) return "What should I note?";
        return store.save(category, value) ? "I noted: " + value : "I could not save that.";
    }
    private String read(String category) {
        List<String> items = store.read(category);
        return items.isEmpty() ? "Nothing saved yet." : String.join("; ", items);
    }
}

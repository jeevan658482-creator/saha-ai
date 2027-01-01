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
    }
    private static final String TIME = "\\d{1,2}:\\d{2}(?:\\s*(?:am|pm))?";
    private static final Pattern REMIND = Pattern.compile(
            "^remind me (?:at )?("+TIME+"(?:\\s+and\\s+(?:at )?"+TIME+")*)\\s+(?:to\\s+)?(.+)$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern TIME_PART = Pattern.compile(
            "^(\\d{1,2}):(\\d{2})(?:\\s*(am|pm))?$", Pattern.CASE_INSENSITIVE);
    private final Store store;
    private final Reminders reminders;
    private final Clock clock;
    public CommandEngine(Store store, Reminders reminders, Clock clock) {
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
                lower.equals("ನೋಟ್ ಓದು")) return read("notes");
        if (lower.equals("shopping list") || lower.equals("read shopping list") ||
                lower.equals("ತರಕಾರಿ ಪಟ್ಟಿ")) return read("shopping");
        if (lower.startsWith("note ") || lower.startsWith("note:") ||
                text.startsWith("ನೋಟ್ ಮಾಡು ")) {
            String prefix = text.startsWith("ನೋಟ್ ಮಾಡು ") ? "ನೋಟ್ ಮಾಡು " : "note";
            return save("notes", text.substring(prefix.length()).replaceFirst("^:", "").trim());
        }
        if (lower.startsWith("shopping ") || lower.startsWith("add to shopping list ")) {
            int length = lower.startsWith("shopping ") ? 9 : 21;
            return save("shopping", text.substring(length).trim());
        }
        Matcher m = REMIND.matcher(text);
        if (m.matches()) {
            String[] parts = m.group(1).split("(?i)\\s+and\\s+(?:at )?");
            if (parts.length > 10) return "Please set at most ten reminders at a time.";
            String message = m.group(2).trim();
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
                LocalDateTime local = now.toLocalDate().atTime(hours, minutes);
                List<ZoneOffset> offsets = clock.getZone().getRules().getValidOffsets(local);
                if (offsets.size() != 1) return "That local time is ambiguous or unavailable. Choose another time.";
                Instant when = local.toInstant(offsets.get(0));
                if (!when.isAfter(now.toInstant()))
                    return "That time has passed today. Choose a later time.";
                times.put(when, local.toLocalTime().toString());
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
    private String save(String category, String value) {
        if (value.isEmpty()) return "What should I note?";
        return store.save(category, value) ? "I noted: " + value : "I could not save that.";
    }
    private String read(String category) {
        List<String> items = store.read(category);
        return items.isEmpty() ? "Nothing saved yet." : String.join("; ", items);
    }
}

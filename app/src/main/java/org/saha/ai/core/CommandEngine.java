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
    private static final Pattern REMIND = Pattern.compile(
            "^remind me (?:at )?(\\d{1,2}):(\\d{2})(?:\\s*(am|pm))?\\s+(?:to\\s+)?(.+)$",
            Pattern.CASE_INSENSITIVE);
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
            int hours = Integer.parseInt(m.group(1)), minutes = Integer.parseInt(m.group(2));
            String meridiem = m.group(3);
            if (minutes > 59 || (meridiem == null && hours > 23) ||
                    (meridiem != null && (hours < 1 || hours > 12)))
                return "That time is invalid. Try 16:20 or 4:20 pm.";
            if (meridiem != null) hours = hours % 12 + (meridiem.equalsIgnoreCase("pm") ? 12 : 0);
            ZonedDateTime now = ZonedDateTime.now(clock);
            LocalDateTime local = now.toLocalDate().atTime(hours, minutes);
            ZonedDateTime when = local.atZone(clock.getZone());
            if (!when.toInstant().isAfter(now.toInstant()))
                return "That time has passed today. Choose a later time.";
            return reminders.schedule(m.group(4).trim(), when.toInstant())
                    ? "Reminder set for " + when.toLocalTime() + "."
                    : "I could not set the reminder. Check notification and exact alarm permission.";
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

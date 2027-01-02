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
        default boolean scheduleDaily(String message,Instant first,LocalTime time,ZoneId zone){return false;}
        default List<String> list(){ return Collections.emptyList(); }
        default String cancelAt(Instant when){ return "No matching reminder."; }
    }
    private static final String TIME = "\\d{1,2}:\\d{2}(?:\\s*(?:am|pm))?";
    private static final String DATE = "(?:today|tomorrow|\\d{4}-\\d{2}-\\d{2})";
    private static final Pattern REMIND = Pattern.compile(
            "^remind me (?:(?:on )?("+DATE+")\\s+)?(?:at )?("+TIME+"(?:\\s+and\\s+(?:at )?"+TIME+")*)\\s+(?:to\\s+)?(.+)$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern DAILY=Pattern.compile("^remind me (?:every day|daily) at ("+TIME+") to (.+)$",Pattern.CASE_INSENSITIVE);
    private static final Pattern DAILY_AFTER=Pattern.compile("^remind me to (.+?) (?:every day|daily) at ("+TIME+")$",Pattern.CASE_INSENSITIVE);
    private static final Pattern TIME_PART = Pattern.compile(
            "^(\\d{1,2}):(\\d{2})(?:\\s*(am|pm))?$", Pattern.CASE_INSENSITIVE);
    public interface DraftActions {
        boolean whatsapp(String message);
        default String readWhatsApp(){return "WhatsApp notification access is not enabled.";}
        boolean calendar(String title, Instant start, Instant end);
        default boolean alarm(String label,LocalTime time){return false;}
        default boolean showAlarms(){return false;}
        default boolean timer(String label,int seconds){return false;}
        default boolean showTimers(){return false;}
        default boolean openZoom(){return false;}
        default String openApp(String label){return "App opening is not available.";}
        default boolean nativeHandoff(NativeActionRequest request){return false;}
    }
    private static final Pattern ALARM = Pattern.compile(
        "^(?:set )?alarm(?: at)? ("+TIME+")(?:\\s+(.+))?$",Pattern.CASE_INSENSITIVE);
    private static final String KTIME="[0-9೦-೯]{1,2}:[0-9೦-೯]{2}(?:\\s*(?:am|pm))?(?:ಕ್ಕೆ)?";
    private static final Pattern KREMIND=Pattern.compile(
        "^(?:ರಿಮೈಂಡರ್ ಹಾಕು|ನೆನಪಿಸು)\\s+(?:(ಇಂದು|ನಾಳೆ|today|tomorrow|[0-9೦-೯]{4}-[0-9೦-೯]{2}-[0-9೦-೯]{2})\\s+)?("+KTIME+"(?:\\s+(?:and|ಮತ್ತು)\\s+"+KTIME+")*)\\s+(.+)$",Pattern.CASE_INSENSITIVE);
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
    public static String stripGreeting(String text){
        if(text==null)return null;
        return text.trim().replaceFirst("(?i)^(?:hi|hey|hello)\\s+saha(?:\\s*[,!:]\\s*|\\s+|$)","").trim();
    }
    public String handle(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "I didn't catch that. Try again.";
        String text = raw.trim();
        if (text.length() > 2000) return "Please shorten that command.";
        text=DirectCommand.normalize(stripGreeting(text));
        if(text.isEmpty())return "Hi! What can I do for you?";
        Matcher km=KREMIND.matcher(text);
        if(km.matches()){
            String date=km.group(1);
            date=date==null?"":date.equals("ಇಂದು")?"today ":date.equals("ನಾಳೆ")?"tomorrow ":asciiDigits(date)+" ";
            // Only the explicit date/time prefix is normalized; keep the user's note verbatim.
            String times=asciiDigits(km.group(2)).replace("ಕ್ಕೆ","").replace("ಮತ್ತು","and");
            text="remind me "+date+"at "+times+" to "+km.group(3);
        }
        String lower = text.toLowerCase(Locale.ROOT);
        if(lower.equals("help")||lower.equals("commands")||lower.equals("ಸಹಾಯ"))
            return "Try: calculate 17 + 26; calculate 15% off 240; note buy milk; shopping list; read notes; find memory milk; remind me tomorrow at 16:20 to meeting; remind me daily at 07:30 to study; remind me tomorrow at 18:00 to read shopping list; read reminders; cancel reminder tomorrow at 16:20; alarm at 7:30 am; show alarms; timer 5 minutes for tea; show timers; open Calendar; open app Settings; calendar event tomorrow 09:00 to 09:30 lecture; draft WhatsApp hello; read WhatsApp; open Zoom; draft Zoom link <join URL>; search web <query>; search maps <place>; dial <number>; draft email subject | message; draft SMS <message>; ask AI a question (only when connected).";
        String calculation=OfflineCalculator.command(text);
        if(calculation!=null)return calculation;
        if(lower.equals("find memory")||text.equals("ನೆನಪು ಹುಡುಕು"))return "What saved memory should I find?";
        if(lower.startsWith("find memory ")||text.startsWith("ನೆನಪು ಹುಡುಕು ")){
            String query=text.substring(text.startsWith("ನೆನಪು ಹುಡುಕು ")?"ನೆನಪು ಹುಡುಕು ".length():"find memory ".length()).trim();
            try{return MemorySearch.search(query,store.read("notes"),store.read("shopping"),reminders.list(),3).shortReadback();}
            catch(IllegalArgumentException e){return e.getMessage();}
        }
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
        try{
            NativeActionRequest request=NativeActionRequest.parse(text);
            if(request!=null)return drafts!=null&&drafts.nativeHandoff(request)?request.successMessage():"No compatible app opened. No message or call was sent.";
        }catch(IllegalArgumentException invalid){return invalid.getMessage();}
        if(lower.equals("open zoom")||lower.equals("create zoom meeting")){
            return drafts!=null&&drafts.openZoom()
                ?"Zoom opened. Create or schedule your meeting there; no meeting has been created by Saha."
                :"Zoom could not be opened. No meeting was created.";
        }
        if(lower.equals("open")||lower.equals("open app"))return "Which app should I open?";
        if(lower.startsWith("open ")){
            String name=text.substring(5).trim();
            if(name.toLowerCase(Locale.ROOT).startsWith("app "))name=name.substring(4).trim();
            if(name.isEmpty()||name.length()>100||name.codePoints().anyMatch(Character::isISOControl))return "Please say an installed app name.";
            return drafts==null?"App opening is not available.":drafts.openApp(name);
        }
        if(lower.startsWith("draft zoom link ")){
            String link=text.substring("draft zoom link ".length()).trim();
            if(!ZoomJoinLink.valid(link))return "Use a participant Zoom join link (https://zoom.us/j/...). Host start links and other URLs are not accepted.";
            return drafts!=null&&drafts.whatsapp("Join Zoom meeting: "+link)
                ?"Zoom join link draft opened in WhatsApp. Choose the group and tap Send yourself."
                :"Could not open WhatsApp. No link was sent.";
        }
        if(lower.equals("show alarms")||lower.equals("ಅಲಾರಂ ತೋರಿಸು"))
            return drafts!=null&&drafts.showAlarms()?"Clock alarms opened.":"I could not open the Clock app.";
        if(lower.equals("show timers"))return drafts!=null&&drafts.showTimers()?"Clock timers opened.":"I could not open the Clock timers.";
        try{
            TimerInput timer=TimerInput.parse(text);
            if(timer!=null)return drafts!=null&&drafts.timer(timer.label(),timer.seconds())?
                "Timer requested in Clock for "+timer.seconds()+" seconds. Check Clock to confirm.":"Timer not confirmed. I could not open a compatible Clock app.";
        }catch(IllegalArgumentException ex){return ex.getMessage();}
        Matcher alarm=ALARM.matcher(text);
        if(alarm.matches()){
            LocalTime t=parseClockTime(alarm.group(1));
            if(t==null)return "That alarm time is invalid. Try 07:30 or 7:30 am.";
            String label=alarm.group(2)==null?"Saha alarm":alarm.group(2).trim();
            return drafts!=null&&drafts.alarm(label,t)?"Alarm requested in Clock for "+t+". Check the alarm and its date in Clock."
                :"I could not open the Clock app. Alarm not confirmed.";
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
        Matcher daily=DAILY.matcher(text),dailyAfter=DAILY_AFTER.matcher(text);
        boolean dailyFirst=daily.matches();
        if(dailyFirst||dailyAfter.matches()){
            LocalTime time=parseClockTime(dailyFirst?daily.group(1):dailyAfter.group(2));
            String message=(dailyFirst?daily.group(2):dailyAfter.group(1)).trim();
            if(time==null||message.isEmpty())return "Use an explicit daily time and reminder text.";
            if(Set.of("shopping list","my shopping list","read shopping list","read my shopping list","show shopping list").contains(message.toLowerCase(Locale.ROOT)))
                return "Daily shopping-list snapshots are not supported yet. Set a one-time shopping list reminder, or use explicit daily reminder text.";
            ZoneId zone=clock.getZone();
            Instant first=DailyReminder.nextAfter(clock.instant(),time,zone);
            boolean ok=reminders.scheduleDaily(message,first,time,zone);
            return ok?"Daily reminder set at "+time+" ("+zone+"). Next: "+first.atZone(zone).toLocalDate()+". Cancel it in Manage reminders to stop repeating.":"Daily reminder not set. Check notification and exact alarm permissions.";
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
            boolean listReminder=Set.of("shopping list","my shopping list","read shopping list","read my shopping list","show shopping list","ತರಕಾರಿ ಪಟ್ಟಿ","ತರಕಾರಿ ಲಿಸ್ಟ್").contains(message.toLowerCase(Locale.ROOT));
            if(listReminder){
                // An explicitly requested snapshot with every quantity, not a silent truncation.
                // Later edits do not change the reminder. No notes or unrelated memory included.
                List<String> saved=store.read("shopping");
                if(saved.isEmpty())return "Your shopping list is empty. Add items before setting its reminder.";
                StringBuilder snapshot=new StringBuilder("Shopping list (saved at scheduling time):");
                for(String item:saved){
                    if(item==null||item.isBlank())return "The shopping list contains an invalid item. Check Memories first.";
                    if(snapshot.length()+item.length()+3>2000)return "The shopping list is too long for one reminder. Shorten it first; no reminder was set.";
                    snapshot.append("\n• ").append(item);
                }
                message=snapshot.toString();
            }
            List<String> scheduled = new ArrayList<>(), failed = new ArrayList<>();
            for (Map.Entry<Instant,String> time : times.entrySet()) {
                (reminders.schedule(message, time.getKey()) ? scheduled : failed).add(time.getValue());
            }
            if (scheduled.isEmpty()) return "I could not set the reminder. Check notification and exact alarm permission.";
            String result = (scheduled.size()==1 ? "Reminder set for " : "Reminders set for ")+String.join(", ",scheduled)+".";
            if(listReminder) result += " I saved a snapshot of your current list with quantities. Later list edits will not change it.";
            if (!failed.isEmpty()) result += " Not set: "+String.join(", ",failed)+". Check permissions.";
            return result;
        }
        if(text.startsWith("ರಿಮೈಂಡರ್ ಹಾಕು")||text.startsWith("ನೆನಪಿಸು"))
            return "Use an explicit reminder time, for example: ರಿಮೈಂಡರ್ ಹಾಕು ನಾಳೆ 16:20 ಮೀಟಿಂಗ್.";
        return "I can save notes, shopping lists, reminders, alarms and calendar drafts. Try a supported command.";
    }
    private static String asciiDigits(String text){
        StringBuilder out=new StringBuilder();
        for(char ch:text.toCharArray()){
            int digit=Character.digit(ch,10);
            if(digit>=0)out.append((char)('0'+digit));else out.append(ch);
        }
        return out.toString();
    }
    private static LocalTime parseClockTime(String raw){
        Matcher tm=TIME_PART.matcher(raw.trim());
        if(!tm.matches())return null;
        int h=Integer.parseInt(tm.group(1)),m=Integer.parseInt(tm.group(2));
        String meridiem=tm.group(3);
        if(m>59||(meridiem==null&&h>23)||(meridiem!=null&&(h<1||h>12)))return null;
        if(meridiem!=null)h=h%12+(meridiem.equalsIgnoreCase("pm")?12:0);
        return LocalTime.of(h,m);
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

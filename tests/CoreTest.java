import java.time.*;
import java.util.*;
import org.saha.ai.core.CommandEngine;

class CoreTest {
    static int testCount=0;
    static void check(boolean condition,String message){
        if(!condition)throw new AssertionError(message);
        testCount++;
    }
    public static void main(String[] args) {
        Map<String,List<String>> items=new HashMap<>();
        List<Instant> times=new ArrayList<>();
        CommandEngine.Store store=new CommandEngine.Store(){
            public boolean save(String c,String v){items.computeIfAbsent(c,k->new ArrayList<>()).add(v);return true;}
            public List<String> read(String c){return items.getOrDefault(c,List.of());}
        };
        Clock clock=Clock.fixed(Instant.parse("2027-01-01T09:30:00Z"),ZoneId.of("Asia/Kolkata"));
        CommandEngine engine=new CommandEngine(store,(m,t)->{times.add(t);return true;},clock);
        check(engine.handle("read notes").equals("Nothing saved yet."),"empty");
        check(engine.handle("note Buy carrots 1 kg").contains("Buy carrots 1 kg"),"note");
        check(engine.handle("note: tomatoes").contains("tomatoes"),"colon");
        check(engine.handle("read notes").contains("Buy carrots 1 kg; tomatoes"),"recall");
        check(engine.handle("shopping Potato 1 kg").contains("Potato 1 kg"),"shopping");
        check(engine.handle("add to shopping list milk").contains("milk"),"shopping prefix");
        check(engine.handle("shopping list").equals("Potato 1 kg; milk"),"shopping separate");
        check(engine.handle("ನೋಟ್ ಮಾಡು ಹಾಲು").contains("ಹಾಲು"),"Kannada note");
        check(engine.handle("ನೋಟ್ ಓದು").contains("ಹಾಲು"),"Kannada recall");
        check(engine.handle("remind me at 4:20 pm to meeting").contains("16:20"),"reminder");
        check(times.get(0).equals(Instant.parse("2027-01-01T10:50:00Z")),"IST exact instant");
        check(engine.handle("remind me 16:25 meeting").contains("16:25"),"second reminder");
        check(times.size()==2,"2 reminders");
        check(engine.handle("remind me 2:00 pm old").contains("passed"),"past reject");
        check(engine.handle("remind me 25:00 bad").contains("invalid"),"invalid hour");
        check(engine.handle("remind me 16:60 bad").contains("invalid"),"invalid minute");
        check(engine.handle("remind me 0:00 pm bad").contains("invalid"),"invalid 12-hour");
        check(engine.handle("send WhatsApp").contains("supported command"),"unsupported reject");
        check(engine.handle("").contains("catch"),"blank reject");
        check(engine.handle("note: ").contains("What should"),"empty note");
        check(engine.handle("x".repeat(2001)).contains("shorten"),"size bound");
        CommandEngine denied=new CommandEngine(store,(m,t)->false,clock);
        check(denied.handle("remind me 16:30 test").contains("could not"),"permission fail honest");
        check(times.size()==2,"no invalid schedules");
        check(engine.handle("remind me at 4:20 pm and 4:25 pm to meeting").contains("16:20, 16:25"),"multi-time");
        check(times.size()==4,"two additional alarms");
        check(engine.handle("remind me at 16:30 and 25:00 to invalid").contains("invalid"),"reject entire invalid request");
        check(times.size()==4,"no partial scheduling on validation");
        check(engine.handle("remind me at 16:20 and 16:20 to duplicate").equals("Reminder set for 16:20."),"deduplicate");
        check(times.size()==5,"duplicate scheduled once");
        CommandEngine partial=new CommandEngine(store,(m,t)->t.equals(Instant.parse("2027-01-01T10:50:00Z")),clock);
        String response=partial.handle("remind me at 16:20 and 16:25 to meeting");
        check(response.contains("Reminder set for 16:20")&&response.contains("Not set: 16:25"),"honest partial failure");
        System.out.println(testCount+" core checks passed.");
    }
}

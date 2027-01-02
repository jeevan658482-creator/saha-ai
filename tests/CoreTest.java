import java.time.*;
import java.util.*;
import org.saha.ai.core.CommandEngine;

class CoreTest {
    static int testCount=0;
    static void check(boolean condition,String message){
        if(!condition)throw new AssertionError(message);
        testCount++;
    }
    static String throwBench() throws Exception {throw new Exception("synthetic failure");}
    public static void main(String[] args) {
        var release=new org.saha.ai.core.UpdatePolicy.Release(10,"0.8.0","v0.8.0","a".repeat(64),1000);
        check(release.newer(9)&&!release.newer(10)&&!release.newer(11),"only newer version");
        check(org.saha.ai.core.UpdatePolicy.allowed(java.net.URI.create(release.apkUrl())),"official asset");
        check(org.saha.ai.core.UpdatePolicy.allowed(java.net.URI.create(org.saha.ai.core.UpdatePolicy.MANIFEST)),"official manifest");
        check(!org.saha.ai.core.UpdatePolicy.allowed(java.net.URI.create("https://github.com/other/project/releases/download/v0.8.0/Saha-AI.apk")),"wrong repo");
        check(!org.saha.ai.core.UpdatePolicy.allowed(java.net.URI.create("http://github.com/jeevan658482-creator/saha-ai/releases/latest/download/saha-update.json")),"https required");
        check(org.saha.ai.core.UpdatePolicy.allowed(java.net.URI.create("https://release-assets.githubusercontent.com/file?sig=example")),"official redirect");
        check(!org.saha.ai.core.UpdatePolicy.allowed(java.net.URI.create("https://github.com.evil.test/file")),"deceptive host");
        check(org.saha.ai.core.UpdatePolicy.accepts("org.saha.ai","org.saha.ai",9,10,10,"a".repeat(64),"a".repeat(64)),"trusted signer");
        check(!org.saha.ai.core.UpdatePolicy.accepts("org.saha.ai","org.saha.ai",9,10,10,"a".repeat(64),"b".repeat(64)),"wrong signer");
        check(!org.saha.ai.core.UpdatePolicy.accepts("org.saha.ai","org.saha.ai.trial",9,10,10,"a".repeat(64),"a".repeat(64)),"wrong package");
        check(!org.saha.ai.core.UpdatePolicy.accepts("org.saha.ai","org.saha.ai",10,9,9,"a".repeat(64),"a".repeat(64)),"no downgrade");
        var memoryList=List.of("apple","milk","apple");
        var edited=org.saha.ai.core.MemoryEntries.change("shopping",memoryList,memoryList,2," pears ");
        check(edited.orElseThrow().equals(List.of("apple","milk","pears")),"only selected duplicate edited");
        check(org.saha.ai.core.MemoryEntries.change("shopping",memoryList,memoryList,0,null).orElseThrow().equals(List.of("milk","apple")),"only one purchase removed");
        check(org.saha.ai.core.MemoryEntries.change("notes",memoryList,List.of("apple","milk"),0,null).isEmpty(),"stale snapshot rejected");
        check(org.saha.ai.core.MemoryEntries.change("reminders",memoryList,memoryList,0,null).isEmpty(),"unrelated categories blocked");
        check(org.saha.ai.core.MemoryEntries.change("notes",memoryList,memoryList,3,null).isEmpty(),"invalid index rejected");
        check(org.saha.ai.core.MemoryEntries.change("notes",memoryList,memoryList,0,"  ").isEmpty(),"blank edit rejected");
        check(org.saha.ai.core.MemoryEntries.change("notes",memoryList,memoryList,0,"x".repeat(2001)).isEmpty(),"oversize edit rejected");
        check(memoryList.equals(List.of("apple","milk","apple")),"source snapshot not modified");
        check(org.saha.ai.core.EndpointPolicy.explicitLocalQuestion("Ask LOCAL explain gravity").equals("explain gravity"),"explicit local question");
        check(org.saha.ai.core.EndpointPolicy.explicitLocalQuestion("ask AI explain gravity")==null,"remote request not local");
        check(org.saha.ai.core.EndpointPolicy.explicitQuestion("ask local explain gravity")==null,"local never routed remotely");
        check(org.saha.ai.core.EndpointPolicy.requestsLocal("ask local"),"empty local request identified");
        check(org.saha.ai.core.EndpointPolicy.explicitLocalQuestion("ask local ")==null,"empty local question rejected");
        var worker=java.util.concurrent.Executors.newSingleThreadExecutor();
        Object ownerA=new Object(),ownerB=new Object();
        var entered=new java.util.concurrent.CountDownLatch(1);var jobRelease=new java.util.concurrent.CountDownLatch(1);
        var cancelled=new java.util.concurrent.atomic.AtomicInteger();
        try{
            var job=org.saha.ai.core.LocalJobs.submit(worker,ownerA,()->{entered.countDown();try{jobRelease.await();}catch(InterruptedException ignored){Thread.currentThread().interrupt();}},cancelled::incrementAndGet);
            check(job!=null&&entered.await(3,java.util.concurrent.TimeUnit.SECONDS)&&org.saha.ai.core.LocalJobs.busy(),"one model job has lease");
            check(org.saha.ai.core.LocalJobs.submit(worker,ownerB,()->{},()->{})==null,"competing model or import rejected");
            check(!org.saha.ai.core.LocalJobs.cancel(ownerB)&&cancelled.get()==0,"other surface cannot cancel");
            check(org.saha.ai.core.LocalJobs.cancel(ownerA)&&cancelled.get()==1&&org.saha.ai.core.LocalJobs.busy(),"owner cancellation retains lease until exit");
            jobRelease.countDown();job.get(3,java.util.concurrent.TimeUnit.SECONDS);
            check(!org.saha.ai.core.LocalJobs.busy(),"completed job releases lease");
            var nextJob=org.saha.ai.core.LocalJobs.submit(worker,ownerB,()->{},()->{});
            nextJob.get(3,java.util.concurrent.TimeUnit.SECONDS);
            check(!org.saha.ai.core.LocalJobs.busy(),"next owner can start after completion");
        }catch(Exception e){throw new AssertionError(e);}finally{jobRelease.countDown();worker.shutdownNow();}
        var ready=new org.saha.ai.core.CapabilityStatus(true,true,true,true,true,true,false);
        check(ready.floatingReady()&&ready.voiceReady()&&ready.remindersReady(),"permission readiness independent of battery exemption");
        check(ready.report().contains("not proof"),"readiness not delivery guarantee");
        var missingSpeech=new org.saha.ai.core.CapabilityStatus(true,true,true,true,true,false,true);
        check(missingSpeech.floatingReady()&&!missingSpeech.voiceReady()&&missingSpeech.remindersReady(),"typed and reminders work without speech prerequisite");
        var blockedChannel=new org.saha.ai.core.CapabilityStatus(true,true,true,false,true,true,true);
        check(!blockedChannel.remindersReady(),"blocked channel cannot claim reminder readiness");
        var blockedOverlay=new org.saha.ai.core.CapabilityStatus(false,true,true,true,true,true,true);
        check(!blockedOverlay.floatingReady()&&!blockedOverlay.voiceReady(),"missing overlay permission not reported ready");
        check(org.saha.ai.core.DirectCommand.normalize("Could you open Calendar?").equals("open Calendar"),"polite app opening alias");
        check(org.saha.ai.core.DirectCommand.normalize("launch Calculator").equals("open Calculator"),"launch alias");
        check(org.saha.ai.core.DirectCommand.normalize("please take a note: Buy 1 kg Milk").equals("note Buy 1 kg Milk"),"note alias preserves content");
        check(org.saha.ai.core.DirectCommand.normalize("remember that 5 kg needed").equals("note 5 kg needed"),"memory alias");
        check(org.saha.ai.core.DirectCommand.normalize("add 1 kg Carrots to my shopping list").equals("shopping 1 kg Carrots"),"natural shopping alias");
        check(org.saha.ai.core.DirectCommand.normalize("show my reminders").equals("read reminders"),"show reminders alias");
        check(org.saha.ai.core.DirectCommand.normalize("remind me to Call Mom tomorrow at 4:20 pm and 4:25 pm").equals("remind me tomorrow at 4:20 pm and 4:25 pm to Call Mom"),"task-first multi-time reminder");
        check(org.saha.ai.core.DirectCommand.normalize("remind me to wake up at 7 am tomorrow").equals("remind me tomorrow at 7:00 am to wake up"),"hour-only time and trailing date");
        for(String unsupported:List.of("don't open Settings","How do I open Calendar?","I said open Calendar","please send WhatsApp hello","can you call someone","quote: open Camera"))
            check(org.saha.ai.core.DirectCommand.normalize(unsupported).equals(unsupported),"unsupported or non-imperative remains inert");
        check(org.saha.ai.core.DirectCommand.normalize("note please open Calendar").equals("note please open Calendar"),"note contents never recursively executed");
        check(org.saha.ai.core.DirectCommand.normalize("please ask local What is gravity?").equals("ask local What is gravity?"),"explicit local query remains explicit");
        check(org.saha.ai.core.DirectCommand.normalize("Could you calculate 17 + 26?").equals("calculate 17 + 26?"),"polite calculation remains explicit");
        check(org.saha.ai.core.OfflineCalculator.command("calculate 17 + 26").equals("Result: 43"),"exact addition");
        check(org.saha.ai.core.OfflineCalculator.command("calculate 3*45+2*20").equals("Result: 175"),"precedence and quantity total");
        check(org.saha.ai.core.OfflineCalculator.command("calculate (17 + 26) times 2").equals("Result: 86"),"parentheses and spoken alias");
        check(org.saha.ai.core.OfflineCalculator.command("calculate 0.1 + 0.2").equals("Result: 0.3"),"decimal not binary error");
        check(org.saha.ai.core.OfflineCalculator.command("what is 15% off 240?").equals("Result: 204"),"discount calculated offline");
        check(org.saha.ai.core.OfflineCalculator.command("calculate 15 percent of 240").equals("Result: 36"),"percentage of amount");
        check(org.saha.ai.core.OfflineCalculator.command("calculate 1/3").equals("Approximate result: 0.333333333333"),"nonterminating division marked approximate");
        check(org.saha.ai.core.OfflineCalculator.command("calculate 1/0").contains("divide by zero"),"zero denominator rejected");
        check(org.saha.ai.core.OfflineCalculator.command("calculate -2 * (3+4)").equals("Result: -14"),"signed numbers");
        check(org.saha.ai.core.OfflineCalculator.command("calculate 150% off 240").contains("cannot exceed"),"invalid discount rejected");
        for(String invalid:List.of("calculate 2+","calculate (2+3","calculate 2^9","calculate 999999999999*999999999999","calculate open Calendar"))
            check(org.saha.ai.core.OfflineCalculator.command(invalid).contains("Try calculate"),"invalid or oversized expression rejected");
        check(org.saha.ai.core.OfflineCalculator.command("what is gravity?")==null,"ordinary questions not hijacked");
        check(org.saha.ai.core.OfflineCalculator.command("note calculate 2+2")==null,"saved note text remains inert");
        Map<String,List<String>> items=new HashMap<>();
        List<Instant> times=new ArrayList<>();
        CommandEngine.Store store=new CommandEngine.Store(){
            public boolean save(String c,String v){items.computeIfAbsent(c,k->new ArrayList<>()).add(v);return true;}
            public List<String> read(String c){return items.getOrDefault(c,List.of());}
        };
        Clock clock=Clock.fixed(Instant.parse("2027-01-01T09:30:00Z"),ZoneId.of("Asia/Kolkata"));
        var form=org.saha.ai.core.ReminderInput.parse("  meeting  ","2027-01-01 16:20",clock);
        check(form.message().equals("meeting")&&form.when().equals(Instant.parse("2027-01-01T10:50:00Z")),"reminder form uses exact local time");
        for(String bad:List.of("2027-02-30 12:00","2027-01-01 14:00","2027-01-01 25:01")){
            try{org.saha.ai.core.ReminderInput.parse("meeting",bad,clock);throw new AssertionError("invalid reminder form");}
            catch(IllegalArgumentException expected){check(true,"invalid date/time rejected");}
        }
        try{org.saha.ai.core.ReminderInput.parse(" ","2027-01-01 16:20",clock);throw new AssertionError("blank reminder form");}
        catch(IllegalArgumentException expected){check(true,"blank reminder form rejected");}
        Clock formDst=Clock.fixed(Instant.parse("2027-01-01T00:00:00Z"),ZoneId.of("America/New_York"));
        for(String ambiguous:List.of("2027-03-14 02:30","2027-11-07 01:30")){
            try{org.saha.ai.core.ReminderInput.parse("meeting",ambiguous,formDst);throw new AssertionError("ambiguous local time accepted");}
            catch(IllegalArgumentException expected){check(true,"DST ambiguous/nonexistent time rejected");}
        }
        ZoneId dailyZone=ZoneId.of("Asia/Kolkata");
        check(org.saha.ai.core.DailyReminder.nextAfter(clock.instant(),LocalTime.of(16,20),dailyZone).equals(Instant.parse("2027-01-01T10:50:00Z")),"daily first today");
        check(org.saha.ai.core.DailyReminder.nextAfter(clock.instant(),LocalTime.of(7,30),dailyZone).equals(Instant.parse("2027-01-02T02:00:00Z")),"daily tomorrow when passed");
        check(org.saha.ai.core.DailyReminder.nextAfter(Instant.parse("2027-01-01T10:50:00Z"),LocalTime.of(16,20),dailyZone).equals(Instant.parse("2027-01-02T10:50:00Z")),"strictly next day not replay");
        ZoneId ny=ZoneId.of("America/New_York");
        check(org.saha.ai.core.DailyReminder.nextAfter(Instant.parse("2027-03-14T00:00:00Z"),LocalTime.of(2,30),ny).equals(Instant.parse("2027-03-15T06:30:00Z")),"spring gap skipped");
        check(org.saha.ai.core.DailyReminder.nextAfter(Instant.parse("2027-11-07T00:00:00Z"),LocalTime.of(1,30),ny).equals(Instant.parse("2027-11-08T06:30:00Z")),"fall overlap skipped");
        List<String> dailyCalls=new ArrayList<>();
        CommandEngine dailyEngine=new CommandEngine(store,new CommandEngine.Reminders(){
            public boolean schedule(String message,Instant due){throw new AssertionError("daily wrongly became one-time");}
            public boolean scheduleDaily(String message,Instant first,LocalTime time,ZoneId zone){dailyCalls.add(message+"|"+first+"|"+time+"|"+zone);return true;}
        },clock);
        check(dailyEngine.handle("remind me every day at 7:30 am to Study Python").contains("Daily reminder set"),"explicit daily command");
        check(dailyCalls.get(0).equals("Study Python|2027-01-02T02:00:00Z|07:30|Asia/Kolkata"),"correct daily record");
        check(dailyEngine.handle("remind me to Call Mom daily at 4 pm").contains("Daily reminder set"),"task-first daily alias");
        check(dailyCalls.get(1).equals("Call Mom|2027-01-01T10:30:00Z|16:00|Asia/Kolkata"),"task-first daily correct time");
        check(dailyEngine.handle("remind me daily at 25:00 to test").contains("explicit daily time")&&dailyCalls.size()==2,"invalid daily clock rejected");
        check(dailyEngine.handle("note remind me daily at 07:30 to study").contains("remind me daily")&&dailyCalls.size()==2,"daily command inside note is inert");
        items.clear();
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
        List<String> drafts=new ArrayList<>();
        CommandEngine.DraftActions actions=new CommandEngine.DraftActions(){
            public boolean whatsapp(String msg){drafts.add("WA:"+msg);return true;}
            public String readWhatsApp(){return "Current message: hello";}
            public boolean calendar(String title,Instant s,Instant e){drafts.add("CAL:"+title);return true;}
            public boolean alarm(String label,LocalTime time){drafts.add("ALARM:"+time+":"+label);return true;}
            public boolean showAlarms(){drafts.add("ALARM_LIST");return true;}
            public boolean timer(String label,int seconds){drafts.add("TIMER:"+seconds+":"+label);return true;}
            public boolean showTimers(){drafts.add("TIMERS_LIST");return true;}
            public boolean openZoom(){drafts.add("ZOOM_OPEN");return true;}
            public String openApp(String label){return "Opened "+label;}
            public boolean nativeHandoff(org.saha.ai.core.NativeActionRequest r){drafts.add(r.type()+":"+r.primary()+":"+r.secondary());return true;}
        };
        CommandEngine e3=new CommandEngine(store,new CommandEngine.Reminders(){
            public boolean schedule(String m,Instant t){return true;}
            public List<String> list(){return List.of("Jan 1 16:20 meeting");}
            public String cancelAt(Instant t){return t.equals(Instant.parse("2027-01-01T10:50:00Z"))?"Reminder cancelled.":"No matching reminder.";}
        },clock,actions);
        check(e3.handle("Hi Saha, open Calendar").equals("Opened Calendar"),"wake greeting and calendar");
        check(e3.handle("open app Settings").equals("Opened Settings"),"generic app label");
        check(e3.handle("open app").contains("Which app"),"missing app");
        check(e3.handle("Hey Saha").startsWith("Hi!"),"greeting only");
        check(e3.handle("ನೋಟ್ ಮಾಡಿಕೋ ಹಾಲು").contains("ಹಾಲು"),"Kannada alternate");
        check(e3.handle("ನಾನು ಏನು ಹೇಳಿದ್ದೆ").contains("ಹಾಲು"),"Kannada recall");
        check(e3.handle("ತರಕಾರಿ ಲಿಸ್ಟ್ ಕ್ಯಾರೆಟ್ 1 ಕೆಜಿ").contains("ಕ್ಯಾರೆಟ್"),"Kannada quantity");
        check(e3.handle("read reminders").contains("meeting"),"list reminders");
        check(e3.handle("cancel reminder at 16:20").contains("cancelled"),"cancel exact");
        check(e3.handle("cancel reminder at 24:20").contains("Invalid"),"cancel invalid");
        check(e3.handle("draft whatsapp hello").contains("tap Send yourself")&&drafts.get(0).equals("WA:hello"),"draft only");
        check(e3.handle("calendar event 16:20 to 16:25 meeting").contains("tap Save")&&drafts.get(1).equals("CAL:meeting"),"calendar draft");
        check(e3.handle("calendar event 16:25 to 16:20 bad").contains("end after start"),"calendar invalid");
        check(drafts.size()==2,"only valid handoffs");
        check(e3.handle("read whatsapp").equals("Current message: hello"),"explicit read");
        check(e3.handle("ವಾಟ್ಸಾಪ್ ಮೆಸೇಜ್ ಓದು").equals("Current message: hello"),"Kannada explicit read");
        check(drafts.size()==2,"reading does not send");
        check(org.saha.ai.core.EndpointPolicy.explicitQuestion("ask ai hello").equals("hello"),"explicit AI");
        check(org.saha.ai.core.EndpointPolicy.explicitQuestion("note private") == null,"notes never sent");
        check(org.saha.ai.core.EndpointPolicy.explicitQuestion("what is weather")==null,"no silent fallback");
        check(org.saha.ai.core.EndpointPolicy.validate("https://ai.example.com/v1/chat/completions").getHost().equals("ai.example.com"),"HTTPS endpoint");
        for(String url:List.of("http://ai.example.com/v1/chat/completions","https://user:pw@ai.example.com/v1/chat/completions","https://ai.example.com/v1/chat/completions?token=x","https://ai.example.com/other")){
            boolean rejected=false;try{org.saha.ai.core.EndpointPolicy.validate(url);}catch(IllegalArgumentException ex){rejected=true;}
            check(rejected,"reject insecure/invalid endpoint");
        }

        int beforeDates=times.size();
        check(engine.handle("remind me tomorrow at 4:20 pm and 4:25 pm to meeting").equals("Reminders set for 2027-01-02 16:20, 2027-01-02 16:25."),"tomorrow pair");
        check(times.get(beforeDates).equals(Instant.parse("2027-01-02T10:50:00Z")),"tomorrow IST date");
        check(times.get(beforeDates+1).equals(Instant.parse("2027-01-02T10:55:00Z")),"tomorrow five minute pair");
        check(engine.handle("remind me on 2027-02-03 at 09:15 submit assignment").contains("2027-02-03 09:15"),"explicit date");
        check(times.get(beforeDates+2).equals(Instant.parse("2027-02-03T03:45:00Z")),"explicit date UTC");
        int beforeInvalid=times.size();
        check(engine.handle("remind me on 2027-02-30 at 09:15 invalid").contains("date is invalid"),"reject impossible date");
        check(engine.handle("remind me on 2026-12-31 at 16:20 passed").contains("passed"),"reject prior date");
        check(engine.handle("remind me tomorrow at 16:20 and 25:00 invalid").contains("invalid"),"reject partial dated batch");
        check(times.size()==beforeInvalid,"invalid dated requests schedule nothing");
        check(e3.handle("cancel reminder on 2027-01-01 at 16:20").contains("cancelled"),"dated cancel exact");
        check(e3.handle("cancel reminder tomorrow at 16:20").contains("No matching"),"cancel does not select same time today");
        check(e3.handle("cancel reminder on 2027-02-30 at 16:20").contains("Invalid"),"invalid date cancel");
        check(e3.handle("calendar event tomorrow 09:00 to 09:30 lecture").contains("tap Save"),"future calendar draft");
        check(drafts.get(drafts.size()-1).equals("CAL:lecture"),"calendar title retained");
        check(e3.handle("calendar event on 2027-02-30 09:00 to 09:30 invalid").contains("valid date"),"invalid calendar date");
        Clock dst=Clock.fixed(Instant.parse("2027-03-13T12:00:00Z"),ZoneId.of("America/New_York"));
        CommandEngine dstEngine=new CommandEngine(store,(m,t)->{throw new AssertionError("DST gap was scheduled");},dst);
        check(dstEngine.handle("remind me tomorrow at 02:30 impossible").contains("ambiguous or unavailable"),"reject DST gap");

        int beforeKannada=times.size();
        check(engine.handle("ರಿಮೈಂಡರ್ ಹಾಕು ನಾಳೆ ೧೬:೨೦ಕ್ಕೆ ಮತ್ತು ೧೬:೨೫ಕ್ಕೆ ಮೀಟಿಂಗ್ ೨ ಜನ").contains("2027-01-02 16:20, 2027-01-02 16:25"),"Kannada future pair");
        check(times.get(beforeKannada).equals(Instant.parse("2027-01-02T10:50:00Z")),"Kannada digits normalize time");
        check(times.get(beforeKannada+1).equals(Instant.parse("2027-01-02T10:55:00Z")),"Kannada second time");
        check(engine.handle("ರಿಮೈಂಡರ್ ಹಾಕು ನಾಳೆ ನಾಲ್ಕು ಗಂಟೆ").contains("explicit reminder time"),"ambiguous spoken words rejected");
        check(engine.handle("ರಿಮೈಂಡರ್ ಹಾಕು ನಾಳೆ 25:20 ತಪ್ಪು").contains("invalid"),"invalid Kannada time rejected");
        check(times.size()==beforeKannada+2,"invalid Kannada inputs schedule nothing");
        check(e3.handle("alarm at 7:30 am wake up").contains("07:30"),"explicit alarm handoff");
        check(drafts.get(drafts.size()-1).equals("ALARM:07:30:wake up"),"alarm payload");
        check(e3.handle("alarm at 7:30 pm evening").contains("19:30"),"PM alarm conversion");
        int alarmDrafts=drafts.size();
        check(e3.handle("alarm at 25:00 bad").contains("invalid"),"bad alarm rejected");
        check(drafts.size()==alarmDrafts,"invalid alarm no native intent");
        check(e3.handle("show alarms").equals("Clock alarms opened."),"show alarms");
        check(engine.handle("alarm at 7:30 am").contains("not confirmed"),"no false alarm success");
        check(e3.handle("Hi Saha, set a timer for 5 minutes for Tea").contains("300 seconds"),"explicit timer requests clock");
        check(drafts.get(drafts.size()-1).equals("TIMER:300:Tea"),"timer exact duration and label");
        check(e3.handle("Could you start timer 1 hour and 20 minutes named Study?").contains("4800 seconds"),"compound spoken timer");
        check(drafts.get(drafts.size()-1).equals("TIMER:4800:Study?"),"compound timer exact seconds");
        check(e3.handle("timer 30 seconds").contains("30 seconds"),"seconds only");
        check(e3.handle("timer 1h 5m 2s").contains("3902 seconds"),"compact duration");
        check(e3.handle("timer 24 hours").contains("86400 seconds"),"bounded timer maximum");
        check(e3.handle("show timers").equals("Clock timers opened.")&&drafts.get(drafts.size()-1).equals("TIMERS_LIST"),"show timers handoff");
        int beforeBadTimers=drafts.size();
        for(String bad:List.of("timer","timer 0 minutes","timer 25 hours","timer 5 minutes and","timer 5.5 minutes","timer 1 hour 2 hours","timer 100000 hours","timer -5 minutes","timer 5 minutes for "+"x".repeat(101)))
            {String rejectedTimer=e3.handle(bad);check(rejectedTimer.contains("Use a timer duration")||rejectedTimer.contains("Timer label"),"invalid timer request rejected");}
        check(drafts.size()==beforeBadTimers,"no clock intent for malformed timers");
        check(engine.handle("timer 5 minutes").contains("not confirmed"),"unavailable Clock not claimed started");
        check(e3.handle("note timer 5 minutes").contains("timer 5 minutes")&&drafts.size()==beforeBadTimers,"note timer text never executes");
        List<String> savedMessages=new ArrayList<>();
        CommandEngine knMessages=new CommandEngine(store,(m,t)->{savedMessages.add(m);return true;},clock);
        check(knMessages.handle("ರಿಮೈಂಡರ್ ಹಾಕು ನಾಳೆ ೧೬:೨೦ಕ್ಕೆ ಹಾಲು ೨ ಲೀಟರ್").contains("16:20"),"localized date and exact time");
        check(savedMessages.equals(List.of("ಹಾಲು ೨ ಲೀಟರ್")),"Kannada reminder message not changed");
        check(e3.handle("alarm at 0:00 pm bad").contains("invalid"),"invalid 12-hour alarm");
        int beforeHelp=times.size();
        check(engine.handle("help").contains("remind me tomorrow at 16:20"),"command help");
        check(engine.handle("ಸಹಾಯ").contains("shopping list"),"Kannada help alias");
        check(times.size()==beforeHelp,"help does not execute actions");
        var candidates=org.saha.ai.core.LocalEngineCandidate.values();
        check(candidates.length==3,"three engine trial candidates");
        check(Arrays.stream(candidates).filter(c->c.recommended()).count()==1,"only one recommendation");
        check(org.saha.ai.core.LocalEngineCandidate.preferred(null)==org.saha.ai.core.LocalEngineCandidate.LLAMA_CPP,"llama default trial choice");
        check(org.saha.ai.core.LocalEngineCandidate.preferred("LITERT_LM")==org.saha.ai.core.LocalEngineCandidate.LITERT_LM,"restore LiteRT choice");
        check(org.saha.ai.core.LocalEngineCandidate.preferred("MLC_LLM")==org.saha.ai.core.LocalEngineCandidate.MLC_LLM,"restore MLC choice");
        check(org.saha.ai.core.LocalEngineCandidate.preferred("unknown")==org.saha.ai.core.LocalEngineCandidate.LLAMA_CPP,"invalid stored trial preference safe");
        check(org.saha.ai.core.LocalEngineCandidate.LLAMA_CPP.displayLabel().contains("Recommended"),"recommendation visible");
        check(!org.saha.ai.core.LocalEngineCandidate.MLC_LLM.recommended(),"alternatives remain available");
        var fit=org.saha.ai.core.InferenceMemory.assess(1_915_305_312L,8_000_000_000L,5_500_000_000L,500_000_000L,false,true);
        check(fit.allowed()&&fit.estimatedBytes()==3_958_610_624L&&fit.reserveBytes()==1_000_000_000L,"3B file has estimated memory and system reserve");
        check(!org.saha.ai.core.InferenceMemory.assess(1_915_305_312L,8_000_000_000L,4_500_000_000L,500_000_000L,false,true).allowed(),"refuses when available RAM falls below estimate even on 8GB phone");
        check(!org.saha.ai.core.InferenceMemory.assess(1_000_000L,8_000_000_000L,7_000_000_000L,500_000_000L,true,true).allowed(),"Android low memory takes precedence");
        check(!org.saha.ai.core.InferenceMemory.assess(1_000_000L,8_000_000_000L,7_000_000_000L,500_000_000L,false,false).allowed(),"32 bit not allowed");
        check(!org.saha.ai.core.InferenceMemory.assess(1_000_000L,4_000_000_000L,5_000_000_000L,500_000_000L,false,true).allowed(),"invalid RAM readings rejected");
        check(!org.saha.ai.core.InferenceMemory.assess(1_000_000L,4_000_000_000L,900_000_000L,-1,false,true).allowed(),"unknown threshold rejected");
        check(org.saha.ai.core.InferenceMemory.assess(1_000_000L,2_000_000_000L,800_000_000L,256_000_000L,false,true).allowed(),"tiny model uses appropriately small estimate");
        check(!org.saha.ai.core.InferenceMemory.assess(1_000_000L,2_000_000_000L,400_000_000L,350_000_000L,false,true).allowed(),"Android threshold reserve respected even for small models");
        check(!org.saha.ai.core.InferenceMemory.assess(0,8_000_000_000L,7_000_000_000L,500_000_000L,false,true).allowed(),"missing model refused");
        check(!org.saha.ai.core.InferenceMemory.assess(Long.MAX_VALUE,8_000_000_000L,7_000_000_000L,500_000_000L,false,true).allowed(),"oversize input cannot overflow estimate");
        var light=org.saha.ai.core.LocalModelProfile.LIGHTWEIGHT;
        var balanced=org.saha.ai.core.LocalModelProfile.RECOMMENDED;
        var advancedModel=org.saha.ai.core.LocalModelProfile.ADVANCED;
        long gb=org.saha.ai.core.LocalModelProfile.GB;
        check(org.saha.ai.core.LocalModelProfile.primaryDefaultCandidate().contains("Qwen2.5")&&org.saha.ai.core.LocalModelProfile.primaryDefaultCandidate().contains("not activated"),"primary default candidate is an advisory, not activation");
        check(light.candidate().contains("Qwen2.5")&&light.estimatedFileBytes()==924_455_968L&&light.storageNeeded()==1_224_455_968L,"lightweight candidate exact file and storage reserve");
        var lowCap=new org.saha.ai.core.LocalModelProfile.Capacity(4*gb,3*gb,gb/2,2*gb,false,true);
        check(lowCap.suggest()==light&&lowCap.fits(light)&&!lowCap.fits(balanced),"light profile fits only with system headroom");
        var midCap=new org.saha.ai.core.LocalModelProfile.Capacity(8*gb,5*gb,gb/2,4*gb,false,true);
        check(midCap.suggest()==balanced&&midCap.fits(balanced)&&!midCap.fits(advancedModel),"balanced desired profile");
        var highCap=new org.saha.ai.core.LocalModelProfile.Capacity(12*gb,10*gb,gb,10*gb,false,true);
        check(highCap.fits(advancedModel)&&highCap.suggest()==balanced,"advanced optional not default");
        check(advancedModel.planningOnly()&&!balanced.planningOnly(),"larger-file runtime limitation disclosed");
        check(new org.saha.ai.core.LocalModelProfile.Capacity(8*gb,5*gb,gb,gb,false,true).suggest()==null,"storage headroom enforced");
        check(new org.saha.ai.core.LocalModelProfile.Capacity(8*gb,5*gb,gb,8*gb,true,true).suggest()==null,"Android low memory denies fit");
        check(new org.saha.ai.core.LocalModelProfile.Capacity(8*gb,5*gb,gb,8*gb,false,false).suggest()==null,"64 bit local runtime required");
        check(new org.saha.ai.core.LocalModelProfile.Capacity(8*gb,9*gb,gb,8*gb,false,true).suggest()==null,"invalid memory metrics not trusted");
        check(new org.saha.ai.core.LocalModelProfile.Capacity(8*gb,5*gb,2*gb,8*gb,false,true).suggest()==light,"Android threshold larger than minimum reserve respected");
        check(org.saha.ai.core.LocalModelProfile.fromSaved("RECOMMENDED")==balanced&&org.saha.ai.core.LocalModelProfile.fromSaved("bad")==null,"profile selection validates saved value");
        check(balanced.estimatedFileBytes()<org.saha.ai.core.LocalModelImport.MAX_BYTES&&advancedModel.estimatedFileBytes()>org.saha.ai.core.LocalModelImport.MAX_BYTES,"supported trial file limit separate from RAM targets");

        try{
            java.io.File dir=java.nio.file.Files.createTempDirectory("saha-model-import-test").toFile();
            java.io.File saved=new java.io.File(dir,"chosen-model.gguf");
            byte[] valid={'G','G','U','F',1,2,3};
            check(org.saha.ai.core.LocalModelImport.copyGguf(new java.io.ByteArrayInputStream(valid),dir,32)==7,"bounded GGUF import");
            long reserve=org.saha.ai.core.LocalModelImport.RESERVE_BYTES;
            check(org.saha.ai.core.LocalModelImport.allowedCopyBytes(-1,reserve+32)==32,"unknown size limited by free storage");
            check(org.saha.ai.core.LocalModelImport.allowedCopyBytes(7,reserve+32)==32,"known size fits before opening");
            try{org.saha.ai.core.LocalModelImport.allowedCopyBytes(33,reserve+32);throw new AssertionError("storage preflight ignored");}catch(java.io.IOException expected){check(true,"known size exceeding storage rejected");}
            try{org.saha.ai.core.LocalModelImport.allowedCopyBytes(org.saha.ai.core.LocalModelImport.MAX_BYTES+1,Long.MAX_VALUE);throw new AssertionError("oversize declared");}catch(java.io.IOException expected){check(true,"declared limit enforced");}
            try{org.saha.ai.core.LocalModelImport.copyChecked(new java.io.ByteArrayInputStream(valid),dir,false,8,()->reserve+32);throw new AssertionError("truncated source accepted");}catch(java.io.IOException expected){check(true,"declared mismatch rejected");}
            try{org.saha.ai.core.LocalModelImport.copyChecked(new java.io.ByteArrayInputStream(valid),dir,false,6,()->reserve+32);throw new AssertionError("longer stream accepted");}catch(java.io.IOException expected){check(true,"longer than document declaration rejected");}
            check(Arrays.equals(java.nio.file.Files.readAllBytes(saved.toPath()),valid),"mismatch preserves original model");
            java.util.concurrent.atomic.AtomicInteger space=new java.util.concurrent.atomic.AtomicInteger();
            try{org.saha.ai.core.LocalModelImport.copyChecked(new java.io.ByteArrayInputStream(valid),dir,false,7,()->space.getAndIncrement()==0?reserve+32:reserve);throw new AssertionError("space drop accepted");}catch(java.io.IOException expected){check(true,"storage change aborts safely");}
            check(org.saha.ai.core.LocalModelImport.copyChecked(new java.io.ByteArrayInputStream(valid),dir,false,7,()->reserve+32)==7,"checked import valid exact stream");
            check(org.saha.ai.core.ModelIdentity.label("8334b850b7bd46238c16b0c550df2138f0889bf433809008cc17a8b05761863e").contains("SmolLM3"),"known verified fingerprint label");
            check(org.saha.ai.core.ModelIdentity.label("58cb5c05ecef48e82961f1a2be6544145ea26136f69dddda4bbbd092f0e4b993").contains("Qwen2.5"),"known lightweight model fingerprint");
            check(org.saha.ai.core.ModelIdentity.label("d2387ca2dbfee2ffabce7120d3770dadca0b293052bc2f0e138fdc940d9bc7b5").contains("Qwen3-1.7B"),"known alternative model fingerprint");
            check(org.saha.ai.core.ModelIdentity.label("arbitrary").contains("Unrecognized"),"unknown checksum not identified");
            check(Arrays.equals(java.nio.file.Files.readAllBytes(saved.toPath()),valid),"imported bytes retained");
            try{org.saha.ai.core.LocalModelImport.copyGguf(new java.io.ByteArrayInputStream(new byte[]{1,2,3,4,5}),dir,32);throw new AssertionError("bad magic accepted");}catch(java.io.IOException expected){check(true,"reject bad model format");}
            try{org.saha.ai.core.LocalModelImport.copyGguf(new java.io.ByteArrayInputStream(valid),dir,5);throw new AssertionError("size cap ignored");}catch(java.io.IOException expected){check(true,"reject oversized stream");}
            check(Arrays.equals(java.nio.file.Files.readAllBytes(saved.toPath()),valid),"bad import preserves old model");
            byte[] fresh={'G','G','U','F',4,5,6};
            String hash;
            try{hash=java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(fresh));}
            catch(java.security.NoSuchAlgorithmException ex){throw new AssertionError(ex);}
            java.util.concurrent.atomic.AtomicLong progress=new java.util.concurrent.atomic.AtomicLong();
            check(org.saha.ai.core.LocalModelImport.copyVerifiedGguf(new java.io.ByteArrayInputStream(fresh),dir,7,hash,()->reserve+32,()->false,progress::set)==7,"verified model stream imports");
            check(progress.get()==7&&Arrays.equals(java.nio.file.Files.readAllBytes(saved.toPath()),fresh),"verified stream progress and bytes");
            try{org.saha.ai.core.LocalModelImport.copyVerifiedGguf(new java.io.ByteArrayInputStream(valid),dir,7,hash,()->reserve+32,()->false,n->{});throw new AssertionError("wrong digest accepted");}catch(java.io.IOException expected){check(true,"wrong SHA rejected");}
            try{org.saha.ai.core.LocalModelImport.copyVerifiedGguf(new java.io.ByteArrayInputStream(fresh),dir,8,hash,()->reserve+32,()->false,n->{});throw new AssertionError("truncated download accepted");}catch(java.io.IOException expected){check(true,"truncated download rejected");}
            try{org.saha.ai.core.LocalModelImport.copyVerifiedGguf(new java.io.ByteArrayInputStream(fresh),dir,6,hash,()->reserve+32,()->false,n->{});throw new AssertionError("long download accepted");}catch(java.io.IOException expected){check(true,"longer download rejected");}
            java.util.concurrent.atomic.AtomicBoolean downloadCancelled=new java.util.concurrent.atomic.AtomicBoolean(false);
            try{org.saha.ai.core.LocalModelImport.copyVerifiedGguf(new java.io.ByteArrayInputStream(fresh),dir,7,hash,()->reserve+32,downloadCancelled::get,n->downloadCancelled.set(true));throw new AssertionError("cancelled download committed");}catch(java.io.IOException expected){check(true,"cancel before commit rejected");}
            check(Arrays.equals(java.nio.file.Files.readAllBytes(saved.toPath()),fresh),"failed downloads preserve previous verified model");
            check(org.saha.ai.core.ModelDownload.Model.values()[0]==org.saha.ai.core.ModelDownload.Model.QWEN25,"Qwen preselected catalogue");
            check(org.saha.ai.core.ModelDownload.Model.QWEN25.guidance().contains("development CPU")&&org.saha.ai.core.ModelDownload.Model.SMOLLM3.guidance().contains("3.45 GB"),"desktop memory estimates explicitly labeled");
            for(var model:org.saha.ai.core.ModelDownload.Model.values()){
                check(model.bytes>0&&model.bytes<=org.saha.ai.core.LocalModelImport.MAX_BYTES&&model.sha.matches("[0-9a-f]{64}"),"catalogue pinned bytes and SHA");
                check(org.saha.ai.core.ModelDownload.trusted(java.net.URI.create(model.source)).getHost().equals("huggingface.co"),"catalogue HTTPS source");
            }
            for(String bad:new String[]{"http://huggingface.co/a","https://evil.invalid/a","https://huggingface.co.evil.invalid/a","https://user@huggingface.co/a","https://huggingface.co:444/a","https://huggingface.co/a#fragment"}){
                try{org.saha.ai.core.ModelDownload.trusted(java.net.URI.create(bad));throw new AssertionError("untrusted redirect accepted");}catch(java.io.IOException expected){check(true,"untrusted redirect rejected");}
            }
            check(org.saha.ai.core.ModelDownload.trusted(java.net.URI.create("https://us.aws.cdn.hf.co/model")).getHost().equals("us.aws.cdn.hf.co"),"official observed CDN accepted");
            java.util.concurrent.atomic.AtomicInteger networkCalls=new java.util.concurrent.atomic.AtomicInteger();
            try{org.saha.ai.core.ModelDownload.download(org.saha.ai.core.ModelDownload.Model.QWEN25,dir,()->reserve+32,()->false,n->{},uri->{networkCalls.incrementAndGet();throw new java.io.IOException();});throw new AssertionError("storage preflight ignored");}catch(java.io.IOException expected){check(networkCalls.get()==0,"download preflight before networking");}
            try{org.saha.ai.core.ModelDownload.download(org.saha.ai.core.ModelDownload.Model.QWEN25,dir,()->Long.MAX_VALUE,()->true,n->{},uri->{networkCalls.incrementAndGet();throw new java.io.IOException();});throw new AssertionError("cancel preflight ignored");}catch(java.io.IOException expected){check(networkCalls.get()==0,"cancel before networking");}
            try{org.saha.ai.core.ModelDownload.download(org.saha.ai.core.ModelDownload.Model.QWEN25,dir,()->Long.MAX_VALUE,()->false,n->{},uri->{
                networkCalls.incrementAndGet();
                return new java.net.HttpURLConnection(uri.toURL()){
                    public void connect(){} public void disconnect(){} public boolean usingProxy(){return false;}
                    public int getResponseCode(){return 302;}
                    public String getHeaderField(String k){return "Location".equals(k)?"https://evil.invalid/file":null;}
                };
            });throw new AssertionError("unsafe redirect accepted");}catch(java.io.IOException expected){check(networkCalls.get()==1,"untrusted redirect never opened");}
            check(Arrays.equals(java.nio.file.Files.readAllBytes(saved.toPath()),fresh),"network failure preserves old file");
            check(Objects.requireNonNull(dir.list()).length==1,"temporary imports cleaned");
            byte[] lite={'L','I','T','E','R','T','L','M',1,2,3};
            check(org.saha.ai.core.LocalModelImport.copyLiteRt(new java.io.ByteArrayInputStream(lite),dir,32)==11,"bounded LiteRT import");
            java.io.File litert=new java.io.File(dir,"chosen-model.litertlm");
            check(Arrays.equals(java.nio.file.Files.readAllBytes(litert.toPath()),lite),"LiteRT bytes retained");
            try{org.saha.ai.core.LocalModelImport.copyLiteRt(new java.io.ByteArrayInputStream(valid),dir,32);throw new AssertionError("wrong model format accepted");}catch(java.io.IOException expected){check(true,"reject mismatched model format");}
            java.io.File gguf=new java.io.File(dir,"chosen-model.gguf");
            check(!org.saha.ai.core.LocalModelImport.remove(dir,false,gguf.length()+1,gguf.lastModified()),"stale model removal denied");
            check(gguf.isFile(),"stale removal retains file");
            check(org.saha.ai.core.LocalModelImport.remove(dir,false,gguf.length(),gguf.lastModified()),"explicit removal deletes private selected copy");
            check(!gguf.exists()&&new java.io.File(dir,"chosen-model.litertlm").isFile(),"other imported model preserved");

            check(Arrays.equals(java.nio.file.Files.readAllBytes(litert.toPath()),lite),"bad format retains LiteRT model");
            java.nio.file.Files.delete(litert.toPath());java.nio.file.Files.deleteIfExists(saved.toPath());java.nio.file.Files.delete(dir.toPath());
        }catch(java.io.IOException ex){throw new AssertionError(ex);}
        check(e3.handle("create Zoom meeting").contains("no meeting has been created"),"Zoom handoff honest");
        check(drafts.get(drafts.size()-1).equals("ZOOM_OPEN"),"Zoom opens only");
        check(e3.handle("draft Zoom link https://us02web.zoom.us/j/12345678901?pwd=test123").contains("tap Send yourself"),"valid Zoom participant draft");
        check(drafts.get(drafts.size()-1).equals("WA:Join Zoom meeting: https://us02web.zoom.us/j/12345678901?pwd=test123"),"Zoom unsent payload");
        int beforeBadZoom=drafts.size();
        for(String link:List.of("https://zoom.us/s/12345678901?zak=secret","https://zoom.us.evil.test/j/12345678901","https://evil.test@zoom.us/j/12345678901","http://zoom.us/j/12345678901","https://zoom.us/j/12345678901?zak=secret","https://zoom.us/j/12345678901?pwd=ok&redirect=bad","https://zoom.us/j/12345678901#secret"))
            check(e3.handle("draft Zoom link "+link).contains("not accepted"),"reject unsafe Zoom link");
        check(drafts.size()==beforeBadZoom,"unsafe Zoom link never shared");
        check(engine.handle("open Zoom").contains("No meeting was created"),"unavailable Zoom honest");
        var prompts=org.saha.ai.core.EngineBenchmark.prompts();
        check(prompts.size()==10,"fixed comparison questions");
        check(prompts.stream().filter(p->p.language().equals("Kannada")).count()==2,"Kannada secondary");
        check(prompts.get(0).language().equals("English"),"English first");
        var tick=new java.util.concurrent.atomic.AtomicLong();
        var bench=org.saha.ai.core.EngineBenchmark.run(q->q.equals(prompts.get(0).question())?"43":q.equals(prompts.get(1).question())?"wrong":throwBench(),()->tick.getAndAdd(10),()->false);
        check(bench.size()==10,"all comparison results preserved");
        check(bench.get(0).status().equals("exact match")&&bench.get(0).elapsedMillis()==10,"exact result and time");
        check(bench.get(1).status().equals("human review / not exact"),"wrong answer not marked correct");
        check(bench.get(2).status().equals("failed"),"failure explicit");
        check(org.saha.ai.core.EngineBenchmark.report(bench).contains("Exact matches: 1/6"),"report separates exact and human review");
        var stopped=org.saha.ai.core.EngineBenchmark.run(q->"43",()->0L,()->true);
        check(stopped.isEmpty(),"cancelled comparison does not run");
        var summary=org.saha.ai.core.EngineBenchmark.summarize(bench);
        check(summary.completed()==10&&summary.exact()==1&&summary.failed()==8&&summary.review()==1,"benchmark summary keeps quality and failures separate");
        check(summary.medianMillis()==10&&summary.successful()==2,"latency median excludes failed answers");
        check(org.saha.ai.core.EngineBenchmark.summarize(stopped).medianMillis()==-1,"empty benchmark has no speed metric");
        var varied=List.of(new org.saha.ai.core.EngineBenchmark.Result(prompts.get(0),"43",20,"exact match"),new org.saha.ai.core.EngineBenchmark.Result(prompts.get(1),"1000",40,"exact match"),new org.saha.ai.core.EngineBenchmark.Result(prompts.get(2),"",999,"failed"));
        check(org.saha.ai.core.EngineBenchmark.summarize(varied).medianMillis()==30,"median uses two successful timings");
        try{
            var fingerprintFile=java.nio.file.Files.createTempFile("saha-fingerprint",".fixture");
            try{
                java.nio.file.Files.writeString(fingerprintFile,"abc");
                check(org.saha.ai.core.EngineBenchmark.fingerprint(fingerprintFile.toFile(),()->false).equals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"),"model identity hash is exact");
                try{org.saha.ai.core.EngineBenchmark.fingerprint(fingerprintFile.toFile(),()->true);throw new AssertionError("cancelled hash accepted");}catch(java.io.InterruptedIOException expected){check(true,"model hash cancellation");}
            }finally{java.nio.file.Files.deleteIfExists(fingerprintFile);}
        }catch(Exception e){throw new AssertionError(e);}

        try{
            var transfer= new org.saha.ai.core.MemoryTransfer.Snapshot(List.of("Synthetic note","ಕ್ಯಾರೆಟ್ ೧ ಕೆಜಿ"),List.of("Rice 2 kg"));
            var key=new javax.crypto.spec.SecretKeySpec(new byte[32],"AES");
            byte[] encoded=org.saha.ai.core.MemoryTransfer.seal(transfer,key,"phone","laptop",1);
            var opened=org.saha.ai.core.MemoryTransfer.open(encoded,key,"phone","laptop",0);
            check(opened.sequence()==1&&opened.snapshot().equals(transfer),"encrypted memory round-trip");
            check(!new String(encoded,java.nio.charset.StandardCharsets.UTF_8).contains("Synthetic note"),"payload not plaintext");
            byte[] second=org.saha.ai.core.MemoryTransfer.seal(transfer,key,"phone","laptop",2);
            check(!Arrays.equals(encoded,second),"fresh encryption nonces");
            try{org.saha.ai.core.MemoryTransfer.open(encoded,key,"phone","laptop",1);throw new AssertionError("replay accepted");}catch(java.io.IOException expected){check(true,"replay rejected");}
            try{org.saha.ai.core.MemoryTransfer.open(encoded,key,"phone","tablet",0);throw new AssertionError("wrong recipient accepted");}catch(java.security.GeneralSecurityException expected){check(true,"wrong recipient rejected");}
            byte[] wrong=new byte[32];wrong[0]=1;
            try{org.saha.ai.core.MemoryTransfer.open(encoded,new javax.crypto.spec.SecretKeySpec(wrong,"AES"),"phone","laptop",0);throw new AssertionError("wrong key accepted");}catch(java.security.GeneralSecurityException expected){check(true,"wrong key rejected");}
            byte[] changed=encoded.clone();changed[changed.length-1]^=1;
            try{org.saha.ai.core.MemoryTransfer.open(changed,key,"phone","laptop",0);throw new AssertionError("tampering accepted");}catch(java.security.GeneralSecurityException expected){check(true,"tampering rejected");}
            try{org.saha.ai.core.MemoryTransfer.seal(new org.saha.ai.core.MemoryTransfer.Snapshot(List.of("x".repeat(8193)),List.of()),key,"phone","laptop",3);throw new AssertionError("oversized input accepted");}catch(java.io.IOException expected){check(true,"oversized snapshot rejected");}
        }catch(java.io.IOException|java.security.GeneralSecurityException ex){throw new AssertionError(ex);}
        var past=List.of(new org.saha.ai.core.ConversationContext.Turn("private prior","prior answer"));
        var standalone=org.saha.ai.core.ConversationContext.build("new question",past,false);
        check(standalone.size()==1&&standalone.get(0).text().equals("new question"),"no history by default");
        var context=org.saha.ai.core.ConversationContext.build("new question",past,true);
        check(context.size()==3&&context.get(0).role().equals("user")&&context.get(1).role().equals("assistant"),"approved history role order");
        var many=new java.util.ArrayList<org.saha.ai.core.ConversationContext.Turn>();
        for(int i=0;i<12;i++)many.add(new org.saha.ai.core.ConversationContext.Turn("q"+i,"a"+i));
        var bounded=org.saha.ai.core.ConversationContext.build("new question",many,true);
        check(bounded.size()==9&&bounded.get(0).text().equals("q8"),"at most four recent turns");
        var huge=org.saha.ai.core.ConversationContext.build("q",List.of(new org.saha.ai.core.ConversationContext.Turn("u","a".repeat(7000))),true);
        check(huge.size()==1,"oversized historical turn not sent");
        try{
            var snapshot=new org.saha.ai.core.MemoryTransfer.Snapshot(List.of("synthetic note", "ಕ್ಯಾರೆಟ್"),List.of("Rice 2 kg"));
            char[] password="disposable test passphrase".toCharArray();
            byte[] file=org.saha.ai.core.MemoryBackup.seal(snapshot,password);
            check(org.saha.ai.core.MemoryBackup.open(file,password).equals(snapshot),"password-protected backup round-trip");
            check(!new String(file,java.nio.charset.StandardCharsets.UTF_8).contains("synthetic note"),"encrypted backup contains no plaintext note");
            check(!Arrays.equals(file,org.saha.ai.core.MemoryBackup.seal(snapshot,password)),"fresh salt and nonce");
            try{org.saha.ai.core.MemoryBackup.open(file,"incorrect passphrase".toCharArray());throw new AssertionError("wrong password accepted");}catch(java.security.GeneralSecurityException expected){check(true,"wrong backup passphrase rejected");}
            byte[] altered=file.clone();altered[altered.length-1]^=1;
            try{org.saha.ai.core.MemoryBackup.open(altered,password);throw new AssertionError("tamper accepted");}catch(java.security.GeneralSecurityException expected){check(true,"tampered backup rejected");}
            try{org.saha.ai.core.MemoryBackup.open(new byte[org.saha.ai.core.MemoryBackup.MAX_FILE_BYTES+1],password);throw new AssertionError("oversize accepted");}catch(java.io.IOException expected){check(true,"oversized backup rejected");}
            try{org.saha.ai.core.MemoryBackup.seal(snapshot,"short".toCharArray());throw new AssertionError("short passphrase accepted");}catch(IllegalArgumentException expected){check(true,"short passphrase rejected");}
            Arrays.fill(password,'\0');
        }catch(java.io.IOException|java.security.GeneralSecurityException e){throw new AssertionError(e);}
        int nativeBefore=drafts.size();
        check(e3.handle("search maps Bengaluru").contains("requested")&&drafts.get(nativeBefore).equals("MAP_SEARCH:Bengaluru:"),"explicit maps search");
        check(e3.handle("search web Android development").contains("requested"),"explicit web search");
        check(e3.handle("draft email Meeting | Please review").contains("tap Send yourself")&&drafts.get(nativeBefore+2).equals("EMAIL_DRAFT:Meeting:Please review"),"email draft only");
        check(e3.handle("draft SMS Running late").contains("tap Send yourself"),"SMS draft only");
        check(e3.handle("dial +91 99999-00000").contains("No call was placed")&&drafts.get(nativeBefore+4).equals("DIAL:+919999900000:"),"dialer handoff only");
        int afterNative=drafts.size();
        check(e3.handle("dial *#06#").contains("not supported"),"USSD/MMI rejected");
        check(e3.handle("call +919999900000").contains("supported command"),"call execution unsupported");
        check(e3.handle("draft email Missing divider").contains("subject | message"),"invalid email grammar");
        check(drafts.size()==afterNative,"invalid actions never handed off");
        check(e3.handle("Hi Saha, could you open Calendar?").equals("Opened Calendar"),"natural app request reaches existing approved handoff");
        int beforeNatural=times.size();
        check(engine.handle("Hi Saha, remind me to Read a book tomorrow at 7 am").contains("2027-01-02 07:00"),"natural reminder schedules exact future date");
        check(times.size()==beforeNatural+1&&times.get(times.size()-1).equals(Instant.parse("2027-01-02T01:30:00Z")),"natural reminder actual timestamp");
        check(engine.handle("please take a note: don't open Settings").contains("don't open Settings"),"natural note stores inert quoted command");
        check(engine.handle("How do I open Calendar?").contains("supported command"),"question about actions does not launch");
        try{
            var phone=org.saha.ai.core.DevicePairing.begin();var tablet=org.saha.ai.core.DevicePairing.begin();
            var p=phone.derive(tablet.invitation());var t=tablet.derive(phone.invitation());
            check(p.verification().equals(t.verification())&&p.verification().matches("[0-9A-F]{4}-[0-9A-F]{4}"),"both devices derive matching fingerprint");
            check(p.localId().equals(t.peerId())&&p.peerId().equals(t.localId()),"pair identity direction");
            check(Arrays.equals(p.memoryKey().getEncoded(),t.memoryKey().getEncoded()),"both independently derive same AES key");
            check(p.memoryKey().getEncoded().length==32,"paired key is 256-bit");
            var fresh=org.saha.ai.core.DevicePairing.begin();
            var different=phone.derive(fresh.invitation());
            check(!Arrays.equals(p.memoryKey().getEncoded(),different.memoryKey().getEncoded()),"fresh peer derives different key");
            try{phone.derive(phone.invitation());throw new AssertionError("self-pair accepted");}catch(java.security.GeneralSecurityException expected){check(true,"self pairing rejected");}
            try{phone.derive("SAHA1.xyz");throw new AssertionError("invalid invitation accepted");}catch(java.security.GeneralSecurityException expected){check(true,"invalid public key rejected");}
            var notes=new org.saha.ai.core.MemoryTransfer.Snapshot(List.of("paired synthetic note"),List.of("paired shopping"));
            byte[] encrypted=org.saha.ai.core.MemoryTransfer.seal(notes,p.memoryKey(),p.localId(),p.peerId(),1);
            check(org.saha.ai.core.MemoryTransfer.open(encrypted,t.memoryKey(),t.peerId(),t.localId(),0).snapshot().equals(notes),"paired encrypted memory round-trip");
            try{org.saha.ai.core.MemoryTransfer.open(encrypted,t.memoryKey(),t.peerId(),t.localId(),1);throw new AssertionError("replay accepted");}catch(java.io.IOException expected){check(true,"paired replay rejected");}
        }catch(Exception ex){throw new AssertionError(ex);}
        try{
            var local=org.saha.ai.core.PeerLanProtocol.privateAddress("192.168.1.42");
            check(local.getHostAddress().equals("192.168.1.42"),"LAN literal private address only");
            for(String bad:List.of("8.8.8.8","127.0.0.1","0.0.0.0","localhost","192.168.001.1","192.168.1.255","172.32.0.5","10.0.0.999","::1")){
                try{org.saha.ai.core.PeerLanProtocol.privateAddress(bad);throw new AssertionError("unsafe destination");}catch(java.io.IOException expected){check(true,"reject non-peer address");}
            }
            check(org.saha.ai.core.PeerLanProtocol.port("49152")==49152,"port bounds");
            for(String bad:List.of("80","65536","-100","https:443")){try{org.saha.ai.core.PeerLanProtocol.port(bad);throw new AssertionError("bad port");}catch(java.io.IOException ok){check(true,"reject invalid LAN port");}}
            var peerKey=new javax.crypto.spec.SecretKeySpec(new byte[32],"AES");
            var snapshot=new org.saha.ai.core.MemoryTransfer.Snapshot(List.of("test note"),List.of("rice"));
            byte[] envelope=org.saha.ai.core.MemoryTransfer.seal(snapshot,peerKey,"phone","tablet",3);
            // A duplex in-memory stream, not an external connection.
            var fromSender=new java.io.PipedInputStream(65536);var toReceiver=new java.io.PipedOutputStream(fromSender);
            var fromReceiver=new java.io.PipedInputStream(65536);var toSender=new java.io.PipedOutputStream(fromReceiver);
            var lanWorker=java.util.concurrent.Executors.newSingleThreadExecutor();
            try{
                var received=lanWorker.submit(()->{try(var in=fromSender;var out=toSender){return org.saha.ai.core.PeerLanProtocol.receive(in,out,peerKey,"phone","tablet",2);}});
                try(var in=fromReceiver;var out=toReceiver){org.saha.ai.core.PeerLanProtocol.send(in,out,peerKey,"phone","tablet",envelope);}
                check(received.get(5,java.util.concurrent.TimeUnit.SECONDS).snapshot().equals(snapshot),"mutually authenticated stream round trip");
            }finally{lanWorker.shutdownNow();}
            // Unauthenticated receiver must not receive ciphertext.
            var forged=new java.io.ByteArrayOutputStream();
            forged.write(new byte[]{'S','L','A','N',1});forged.write(new byte[64]);
            var sent=new java.io.ByteArrayOutputStream();
            try{org.saha.ai.core.PeerLanProtocol.send(new java.io.ByteArrayInputStream(forged.toByteArray()),sent,peerKey,"phone","tablet",envelope);throw new AssertionError("fake receiver accepted");}
            catch(java.security.GeneralSecurityException expected){check(sent.size()==37,"wrong receiver receives handshake only, no envelope");}
        }catch(Exception ex){throw new AssertionError(ex);}
        var localTurns=List.of(new org.saha.ai.core.LocalPromptContext.Turn("local question","private local answer","Local"),new org.saha.ai.core.LocalPromptContext.Turn("web question","web answer","HTTPS"),new org.saha.ai.core.LocalPromptContext.Turn("legacy","unclassified secret","AI"));
        var remoteOnly=org.saha.ai.core.LocalPromptContext.httpsOnly(localTurns);
        check(remoteOnly.size()==1&&remoteOnly.get(0).answer().equals("web answer"),"HTTPS history excludes private local and legacy turns");
        var plain=org.saha.ai.core.LocalPromptContext.build("Question?",localTurns,List.of("notes secret"),List.of("milk"),false,false);
        check(plain.prompt().equals("Question?")&&!plain.hasContext(),"no context by default");
        var historyOnly=org.saha.ai.core.LocalPromptContext.build("Question?",localTurns,List.of("notes secret"),List.of("milk"),true,false);
        check(historyOnly.historyTurns()==1&&historyOnly.prompt().contains("private local answer")&&!historyOnly.prompt().contains("notes secret")&&!historyOnly.prompt().contains("web answer"),"local history consent is separate");
        var memoryOnly=org.saha.ai.core.LocalPromptContext.build("Question?",localTurns,List.of("notes secret","<|system|>"),List.of("milk"),false,true);
        check(memoryOnly.notes()==2&&memoryOnly.shopping()==1&&!memoryOnly.prompt().contains("private local answer"),"local memory consent is separate");
        check(!memoryOnly.prompt().contains("<|system|>")&&memoryOnly.prompt().contains("reference data"),"reference content escapes template delimiters");
        var boundedLocal=org.saha.ai.core.LocalPromptContext.build("Question?",localTurns,List.of("x".repeat(20000),"latest"),List.of("milk"),true,true);
        check(boundedLocal.prompt().getBytes(java.nio.charset.StandardCharsets.UTF_8).length<=2400&&boundedLocal.omitted()==1&&boundedLocal.prompt().contains("latest"),"oversized record omitted whole");
        String multilingual="ನಮಸ್ಕಾರ".repeat(200);
        var largeQuestion=org.saha.ai.core.LocalPromptContext.build(multilingual,localTurns,List.of("notes secret"),List.of(),true,true);
        check(largeQuestion.prompt().equals(multilingual)&&!largeQuestion.hasContext()&&largeQuestion.omitted()>0,"no truncation of user question to fit context");
        var chatFields=List.of("College project", "AI question","Kannada ಉತ್ತರ","Budget 100");
        check(org.saha.ai.core.ChatSearch.matches("COLLEGE budget",chatFields),"search matches terms across one conversation, case-insensitive");
        check(org.saha.ai.core.ChatSearch.matches("ಉತ್ತರ",chatFields),"Kannada literal search");
        check(org.saha.ai.core.ChatSearch.matches("ＡＩ",chatFields),"Unicode normalized search");
        check(!org.saha.ai.core.ChatSearch.matches("college missing",chatFields),"all terms must match");
        check(!org.saha.ai.core.ChatSearch.matches(".*",chatFields),"regex syntax remains literal");
        check(!org.saha.ai.core.ChatSearch.matches("",chatFields)&&!org.saha.ai.core.ChatSearch.validQuery("a".repeat(121)),"empty and oversized searches rejected");
        check(org.saha.ai.core.ChatSearch.validateTitle("  New   title  ").equals("New title"),"title trims whitespace");
        for(String bad:new String[]{"","a".repeat(57),"bad\nname"}){
            try{org.saha.ai.core.ChatSearch.validateTitle(bad);throw new AssertionError("invalid title accepted");}
            catch(IllegalArgumentException expected){check(true,"invalid title rejected");}
        }
        var cancelBefore=new org.saha.ai.core.RequestCancellation();
        check(cancelBefore.cancel()==null&&cancelBefore.cancelled()&&!cancelBefore.attach(()->{}),"cancel before connection blocks later registration");
        var cancelDuring=new org.saha.ai.core.RequestCancellation();var abortCount=new java.util.concurrent.atomic.AtomicInteger();
        check(cancelDuring.attach(abortCount::incrementAndGet),"one abort attached");
        Runnable stop=cancelDuring.cancel();
        check(stop!=null&&cancelDuring.cancelled(),"active abort returned outside lock");
        stop.run();check(abortCount.get()==1&&cancelDuring.cancel()==null,"abort invoked at most once");
        var completeRequest=new org.saha.ai.core.RequestCancellation();
        check(completeRequest.attach(abortCount::incrementAndGet),"completion abort attached");
        completeRequest.detach();check(completeRequest.cancel()==null&&abortCount.get()==1,"completed connection not aborted again");
        Map<String,List<String>> listData=new HashMap<>();
        var savedReminders=new ArrayList<String>();
        CommandEngine shoppingReminders=new CommandEngine(new CommandEngine.Store(){
            public boolean save(String c,String v){listData.computeIfAbsent(c,k->new ArrayList<>()).add(v);return true;}
            public List<String> read(String c){return listData.getOrDefault(c,List.of());}
        },(m,t)->{savedReminders.add(m);return true;},clock);
        check(shoppingReminders.handle("remind me tomorrow at 18:00 to read shopping list").contains("empty")&&savedReminders.isEmpty(),"empty list reminder not scheduled");
        shoppingReminders.handle("shopping carrot 1 kg");shoppingReminders.handle("shopping tomato 2 kg");shoppingReminders.handle("note private unrelated note");
        check(shoppingReminders.handle("remind me tomorrow at 18:00 and 18:05 to read shopping list").contains("snapshot")&&savedReminders.size()==2,"explicit multi-time shopping-list snapshot");
        check(savedReminders.get(0).contains("carrot 1 kg")&&savedReminders.get(0).contains("tomato 2 kg")&&!savedReminders.get(0).contains("private unrelated note"),"exact quantities, no unrelated memory");
        check(savedReminders.get(0).equals(savedReminders.get(1)),"each reminder has same snapshot");
        shoppingReminders.handle("shopping potato 3 kg");
        check(!savedReminders.get(0).contains("potato"),"existing reminder unaffected by later edits");
        check(shoppingReminders.handle("ರಿಮೈಂಡರ್ ಹಾಕು ನಾಳೆ ೧೮:೨೦ಕ್ಕೆ ತರಕಾರಿ ಪಟ್ಟಿ").contains("snapshot")&&savedReminders.get(2).contains("potato 3 kg"),"Kannada list reminder takes new snapshot");
        int before=savedReminders.size();
        shoppingReminders.handle("shopping "+"x".repeat(1980));
        check(shoppingReminders.handle("remind me tomorrow at 19:00 to read shopping list").contains("too long")&&savedReminders.size()==before,"oversized list rejected without partial schedule");
        check(shoppingReminders.handle("remind me tomorrow at 19:00 to buy milk").contains("Reminder set")&&savedReminders.get(before).equals("buy milk"),"ordinary reminder unchanged");
        check(org.saha.ai.core.VoiceDraft.append("","  open Calendar  ").equals("open Calendar"),"dictation creates review-only draft");
        check(org.saha.ai.core.VoiceDraft.append("note ","milk").equals("note milk"),"preserve existing separator");
        check(org.saha.ai.core.VoiceDraft.append("buy","ಹಾಲು").equals("buy ಹಾಲು"),"append Kannada without changing original text");
        check(org.saha.ai.core.VoiceDraft.append("draft","question").equals("draft question"),"append never overwrites typed draft");
        for(String bad:new String[]{null," ","x".repeat(4097)}){
            try{org.saha.ai.core.VoiceDraft.append("existing",bad);throw new AssertionError("invalid dictation accepted");}
            catch(IllegalArgumentException expected){check(true,"empty/oversized dictation rejected");}
        }
        var memory=org.saha.ai.core.MemorySearch.search("CARROT 1",List.of("carrot","1 kg"),List.of("Carrot 1 kg","Carrot 1 packet"),List.of("tomorrow 18:00 carrot 1 kg"),2);
        check(memory.total()==3&&memory.hits().size()==2&&memory.hits().get(0).category().equals("Shopping"),"matching terms must be in same record; exact count and limit");
        check(memory.display().contains("Carrot 1 kg")&&memory.shortReadback().contains("remaining matches"),"exact saved quantity and explicit omitted count");
        check(org.saha.ai.core.MemorySearch.search("ಹಾಲು",List.of("ಹಾಲು 1 litre"),List.of("carrot"),List.of(),12).total()==1,"Kannada literal memory search");
        check(org.saha.ai.core.MemorySearch.search(".*",List.of("ordinary note"),List.of(),List.of(),12).total()==0,"regex is not executed");
        try{org.saha.ai.core.MemorySearch.search(" ",List.of(),List.of(),List.of(),12);throw new AssertionError("blank query accepted");}catch(IllegalArgumentException expected){check(true,"blank memory query rejected");}
        check(shoppingReminders.handle("find memory carrot").contains("carrot 1 kg"),"explicit memory command returns local saved quantity");
        check(shoppingReminders.handle("find memory missing").equals("No saved memory matches that query."),"no match reported honestly");
        check(shoppingReminders.handle("ನೆನಪು ಹುಡುಕು tomato").contains("tomato 2 kg"),"Kannada alias searches local memory");
        var diag=new org.saha.ai.core.SampledProcessMemory.Samples();
        check(diag.report().contains("unavailable"),"without samples memory unavailable");
        diag.before(1024);diag.add(2048,true);diag.add(1536,false);
        check(diag.report().contains("baseline 1.0 MiB")&&diag.report().contains("highest 2.0 MiB"),"PSS baseline and maximum measured");
        check(diag.report().contains("increase 1.0 MiB")&&diag.report().contains("3 samples, 1 during run"),"PSS observed difference and sample count");
        check(diag.report().contains("not model-only RAM or an exact peak"),"memory report distinguishes process PSS");
        var shortDiag=new org.saha.ai.core.SampledProcessMemory.Samples();shortDiag.before(4096);shortDiag.add(2048,false);
        check(shortDiag.report().contains("increase 0.0 MiB")&&shortDiag.report().contains("0 during run"),"end samples cannot invent in-flight peak or negative increase");
        var failedDiag=new org.saha.ai.core.SampledProcessMemory.Samples();failedDiag.before(-1);failedDiag.add(2048,true);
        check(failedDiag.report().contains("unavailable"),"missing baseline never produces a delta");
        try(var probe=new org.saha.ai.core.SampledProcessMemory(()->1024L)){
            String one=probe.finish();check(one.equals(probe.finish()),"probe close idempotent");
            check(one.contains("baseline 1.0 MiB")&&one.contains("0.0 MiB"),"bounded probe samples even a short explicit test");
        }
        System.out.println(testCount+" core checks passed.");
    }
}

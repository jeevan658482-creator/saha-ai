package org.saha.ai;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.AlarmManager;
import android.app.NotificationManager;
import android.service.notification.StatusBarNotification;
import java.time.Instant;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import java.util.UUID;

/** Minimal platform instrumentation for a clean, synthetic emulator; no personal account or AI. */
public class SahaSmokeRunner extends Instrumentation {
    private int checks;
    private String mode;
    @Override public void onCreate(Bundle args){
        super.onCreate(args);mode=args==null?"smoke":args.getString("mode","smoke");start();
    }
    private void check(boolean condition,String message){
        if(!condition)throw new AssertionError(message);checks++;
    }
    private View find(View root,java.util.function.Predicate<View> predicate){
        if(predicate.test(root))return root;
        if(root instanceof ViewGroup group)
            for(int i=0;i<group.getChildCount();i++){View result=find(group.getChildAt(i),predicate);if(result!=null)return result;}
        return null;
    }
    private boolean hasText(Activity a,String value){
        return find(a.getWindow().getDecorView(),v->v instanceof TextView t && t.getText().toString().contains(value))!=null;
    }
    private void command(Activity a,String value){
        View root=a.getWindow().getDecorView();
        EditText input=(EditText)find(root,v->v instanceof EditText);
        Button submit=(Button)find(root,v->v instanceof Button b && b.getText().toString().equals("Run typed command"));
        check(input!=null&&submit!=null,"typed command controls exist");
        input.setText(value);submit.performClick();
    }
    private boolean hasNotification(NotificationManager nm,String text){
        for(StatusBarNotification notification:nm.getActiveNotifications()){
            CharSequence content=notification.getNotification().extras.getCharSequence(android.app.Notification.EXTRA_TEXT);
            if(content!=null&&text.contentEquals(content))return true;
        }
        return false;
    }
    private void verifyAwakeReminder(Context target) throws Exception{
        NotificationManager nm=target.getSystemService(NotificationManager.class);
        AlarmManager alarms=target.getSystemService(AlarmManager.class);
        check(nm.areNotificationsEnabled(),"notification permission granted on disposable emulator");
        check(alarms.canScheduleExactAlarms(),"exact alarm permission granted on disposable emulator");
        String label="synthetic-reminder-"+UUID.randomUUID();
        Instant due=Instant.now().plusSeconds(8);
        check(ReminderReceiver.schedule(target,label,due),"valid alarm accepted");
        ReminderStore store=new ReminderStore(target);
        check(store.all().stream().anyMatch(r->r.message.equals(label)),"scheduled record persisted");
        check(!hasNotification(nm,label),"no premature notification");
        long deadline=android.os.SystemClock.elapsedRealtime()+45000;
        while(android.os.SystemClock.elapsedRealtime()<deadline&&!hasNotification(nm,label))
            Thread.sleep(300);
        check(hasNotification(nm,label),"valid alarm actually delivered notification on awake emulator");
        check(!Instant.now().isBefore(due),"notification observed at or after target");
        check(java.util.Arrays.stream(nm.getActiveNotifications()).anyMatch(n->label.contentEquals(String.valueOf(n.getNotification().extras.getCharSequence(android.app.Notification.EXTRA_BIG_TEXT)))),"expandable notification preserves full reminder text");

        // Receiver removes the record just after posting; wait for that atomic write.
        long cleanup=android.os.SystemClock.elapsedRealtime()+5000;
        while(android.os.SystemClock.elapsedRealtime()<cleanup&&store.all().stream().anyMatch(r->r.message.equals(label)))
            Thread.sleep(100);
        check(store.all().stream().noneMatch(r->r.message.equals(label)),"delivered record removed");
        // Exercise the real notification PendingIntent, not a direct receiver call.
        StatusBarNotification delivered=java.util.Arrays.stream(nm.getActiveNotifications()).filter(n->label.contentEquals(String.valueOf(n.getNotification().extras.getCharSequence(android.app.Notification.EXTRA_TEXT)))).findFirst().orElseThrow();
        android.app.PendingIntent snooze5=null,snooze10=null;
        for(android.app.Notification.Action action:delivered.getNotification().actions){
            if("Snooze 5 min".contentEquals(action.title))snooze5=action.actionIntent;
            if("Snooze 10 min".contentEquals(action.title))snooze10=action.actionIntent;
        }
        check(snooze5!=null&&snooze10!=null,"actual notification offers both snooze actions");
        long clickedAt=System.currentTimeMillis(); snooze5.send();
        long snoozeDeadline=android.os.SystemClock.elapsedRealtime()+10000;
        while(android.os.SystemClock.elapsedRealtime()<snoozeDeadline&&(hasNotification(nm,label)||store.all().stream().noneMatch(r->r.message.equals(label))))Thread.sleep(100);
        check(!hasNotification(nm,label),"original notification dismissed after saved snooze");
        var snoozed=store.all().stream().filter(r->r.message.equals(label)).findFirst().orElseThrow();
        check(snoozed.when.toEpochMilli()>=clickedAt+300000&&snoozed.when.toEpochMilli()<=System.currentTimeMillis()+300000,"snooze persisted five minutes after tap");
        snooze10.send();Thread.sleep(500);
        check(store.all().stream().filter(r->r.message.equals(label)).count()==1&&store.get(snoozed.id)!=null,"stale alternate action cannot duplicate or replace snooze");
        check(!hasNotification(nm,label),"no early snoozed notification");
        // Wait for real five-minute alarm delivery on the awake test emulator.
        long deliveryDeadline=android.os.SystemClock.elapsedRealtime()+360000;
        while(android.os.SystemClock.elapsedRealtime()<deliveryDeadline&&!hasNotification(nm,label))Thread.sleep(500);
        check(hasNotification(nm,label)&&!Instant.now().isBefore(snoozed.when),"snooze actually delivered after persisted target");
        snooze5.send();Thread.sleep(500);
        check(store.all().stream().noneMatch(r->r.message.equals(label)),"original action still stale after snoozed alarm delivered");
        for(StatusBarNotification n:nm.getActiveNotifications())if(label.contentEquals(String.valueOf(n.getNotification().extras.getCharSequence(android.app.Notification.EXTRA_TEXT))))nm.cancel(n.getTag(),n.getId());
        String cancelled="synthetic-cancel-"+UUID.randomUUID();
        Instant cancelAt=Instant.ofEpochMilli(System.currentTimeMillis()+30000);
        check(ReminderReceiver.schedule(target,cancelled,cancelAt),"cancellable alarm accepted");
        check(ReminderReceiver.actions(target).cancelAt(cancelAt).equals("Reminder cancelled."),"unique future alarm cancelled");
        check(store.all().stream().noneMatch(r->r.message.equals(cancelled)),"cancelled record removed");
        Instant shared=Instant.ofEpochMilli(System.currentTimeMillis()+60000);
        String first="synthetic-first-"+UUID.randomUUID(),second="synthetic-second-"+UUID.randomUUID();
        check(ReminderReceiver.schedule(target,first,shared)&&ReminderReceiver.schedule(target,second,shared),"same-time reminders both scheduled");
        check(ReminderReceiver.actions(target).cancelAt(shared).contains("Several"),"ambiguous voice cancellation rejected");
        var firstRecord=store.all().stream().filter(r->r.message.equals(first)).findFirst().orElseThrow();
        var secondRecord=store.all().stream().filter(r->r.message.equals(second)).findFirst().orElseThrow();
        check(ReminderReceiver.cancelSelected(target,firstRecord),"specific reminder cancelled by identity");
        check(store.get(firstRecord.id)==null&&store.get(secondRecord.id)!=null,"other same-time reminder preserved");
        check(!ReminderReceiver.cancelSelected(target,firstRecord),"already removed record not cancelled again");
        check(ReminderReceiver.cancelSelected(target,secondRecord),"cleanup second synthetic reminder");
        String oldText="synthetic-edit-old-"+UUID.randomUUID(),newText="synthetic-edit-new-"+UUID.randomUUID();
        Instant later=Instant.ofEpochMilli(System.currentTimeMillis()+180000);
        check(ReminderReceiver.schedule(target,oldText,later),"editable reminder scheduled");
        var oldRecord=store.all().stream().filter(r->r.message.equals(oldText)).findFirst().orElseThrow();
        String otherEditText="synthetic-same-time-"+UUID.randomUUID();
        check(ReminderReceiver.schedule(target,otherEditText,later),"second same-time reminder for edit");
        var untouched=store.all().stream().filter(r->r.message.equals(otherEditText)).findFirst().orElseThrow();
        check(ReminderReceiver.rescheduleSelected(target,oldRecord,oldText,later)==ReminderReceiver.EditResult.UNCHANGED,"no-op edit does not recreate alarm");
        check(ReminderReceiver.rescheduleSelected(target,oldRecord,newText,Instant.now().minusSeconds(1))==ReminderReceiver.EditResult.UNAVAILABLE&&store.get(oldRecord.id)!=null,"invalid edit retains original");
        Instant editedDue=Instant.ofEpochMilli(System.currentTimeMillis()+10000);
        check(ReminderReceiver.rescheduleSelected(target,oldRecord,newText,editedDue)==ReminderReceiver.EditResult.UPDATED,"selected reminder rescheduled");
        check(store.get(oldRecord.id)==null&&store.all().stream().filter(r->r.message.equals(newText)&&r.when.equals(editedDue)).count()==1,"replacement persisted exactly once");
        check(ReminderReceiver.rescheduleSelected(target,oldRecord,"stale edit",later)==ReminderReceiver.EditResult.STALE,"stale selection rejected");
        check(store.get(untouched.id)!=null&&store.get(untouched.id).when.equals(later),"other reminder with same original time unaffected");
        check(ReminderReceiver.cancelSelected(target,untouched),"cleanup untouched test alarm");
        new ReminderReceiver().onReceive(target,new Intent("org.saha.ai.REMINDER").setData(android.net.Uri.parse("saha-reminder://"+oldRecord.id)));
        check(!hasNotification(nm,oldText)&&!hasNotification(nm,newText),"no premature notification after edit");
        long editDeadline=android.os.SystemClock.elapsedRealtime()+45000;
        while(android.os.SystemClock.elapsedRealtime()<editDeadline&&!hasNotification(nm,newText))Thread.sleep(250);
        check(hasNotification(nm,newText)&&!hasNotification(nm,oldText),"actual updated notification delivered, old text not delivered");
        for(StatusBarNotification n:nm.getActiveNotifications())if(newText.contentEquals(String.valueOf(n.getNotification().extras.getCharSequence(android.app.Notification.EXTRA_TEXT))))nm.cancel(n.getTag(),n.getId());

        // Exercise real one-occasion alarm delivery; no 24-hour sleep, inspect next persisted target.
        String dailyLabel="synthetic-daily-"+UUID.randomUUID();
        java.time.ZoneId zone=java.time.ZoneId.of("Asia/Kolkata");
        Instant dailyDue=Instant.ofEpochMilli(System.currentTimeMillis()+9000);
        java.time.LocalTime dailyTime=dailyDue.atZone(zone).toLocalTime();
        check(ReminderReceiver.scheduleDaily(target,dailyLabel,dailyDue,dailyTime,zone),"actual daily alarm accepted");
        var firstDaily=store.all().stream().filter(r->r.message.equals(dailyLabel)).findFirst().orElseThrow();
        check(firstDaily.daily()&&firstDaily.dailyZone.equals(zone)&&firstDaily.dailyTime.equals(dailyTime),"daily recurrence persisted");
        long dailyDeadline=android.os.SystemClock.elapsedRealtime()+45000;
        while(android.os.SystemClock.elapsedRealtime()<dailyDeadline&&!hasNotification(nm,dailyLabel))Thread.sleep(250);
        check(hasNotification(nm,dailyLabel),"daily occurrence delivered");
        var nextDaily=store.all().stream().filter(r->r.message.equals(dailyLabel)).findFirst().orElseThrow();
        check(!nextDaily.id.equals(firstDaily.id)&&nextDaily.when.equals(dailyDue.plusSeconds(86400))&&nextDaily.daily(),"next daily alarm persisted with fresh identity");
        new ReminderReceiver().onReceive(target,new Intent("org.saha.ai.REMINDER").setData(android.net.Uri.parse("saha-reminder://"+firstDaily.id)));
        check(store.all().stream().filter(r->r.message.equals(dailyLabel)).count()==1,"old occurrence broadcast cannot duplicate recurrence");
        ReminderReceiver.restore(target);
        check(store.get(nextDaily.id)!=null,"restore retains exactly next occurrence");
        var dailyNotification=java.util.Arrays.stream(nm.getActiveNotifications()).filter(n->dailyLabel.contentEquals(String.valueOf(n.getNotification().extras.getCharSequence(android.app.Notification.EXTRA_TEXT)))).findFirst().orElseThrow();
        var dailySnooze=java.util.Arrays.stream(dailyNotification.getNotification().actions).filter(a->"Snooze 5 min".contentEquals(a.title)).findFirst().orElseThrow().actionIntent;
        dailySnooze.send();
        long dailySnoozeDeadline=android.os.SystemClock.elapsedRealtime()+10000;
        while(android.os.SystemClock.elapsedRealtime()<dailySnoozeDeadline&&store.all().stream().noneMatch(r->r.message.equals(dailyLabel)&&!r.daily()))Thread.sleep(100);
        var oneSnooze=store.all().stream().filter(r->r.message.equals(dailyLabel)&&!r.daily()).findFirst().orElseThrow();
        check(store.get(nextDaily.id)!=null&&store.all().stream().filter(r->r.message.equals(dailyLabel)).count()==2,"daily snooze independent from next recurrence");
        check(ReminderReceiver.cancelSelected(target,oneSnooze),"cancel independent snooze");
        check(ReminderReceiver.cancelSelected(target,nextDaily)&&store.all().stream().noneMatch(r->r.message.equals(dailyLabel)),"cancel daily series removes future occurrence");
        for(StatusBarNotification n:nm.getActiveNotifications())if(dailyLabel.contentEquals(String.valueOf(n.getNotification().extras.getCharSequence(android.app.Notification.EXTRA_TEXT))))nm.cancel(n.getTag(),n.getId());

        LocalStore memory=new LocalStore(target);
        String shoppingItem="synthetic carrot 1 kg "+UUID.randomUUID();
        check(memory.save("shopping",shoppingItem),"save synthetic shopping quantity");
        java.time.ZonedDateTime snapshotDue=java.time.ZonedDateTime.now().plusMinutes(5).withSecond(0).withNano(0);
        String date=snapshotDue.toLocalDate().toString(),time=snapshotDue.toLocalTime().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"));
        var engine=new org.saha.ai.core.CommandEngine(memory,ReminderReceiver.actions(target),java.time.Clock.systemDefaultZone());
        check(engine.handle("remind me "+date+" at "+time+" to read shopping list").contains("snapshot"),"shopping list snapshot reminder scheduled");
        var snapshotRecord=store.all().stream().filter(r->r.message.contains(shoppingItem)).findFirst().orElseThrow();
        check(snapshotRecord.message.startsWith("Shopping list (saved at scheduling time):")&&snapshotRecord.message.contains("1 kg"),"persistent reminder carries exact shopping quantity");
        check(ReminderReceiver.cancelSelected(target,snapshotRecord),"cleanup snapshot alarm");
        var rows=memory.read("shopping");check(memory.changeEntry("shopping",rows,rows.indexOf(shoppingItem),null),"cleanup synthetic shopping item");

    }
    private boolean overlayWindowPresent() throws Exception{
        try(android.os.ParcelFileDescriptor.AutoCloseInputStream in=
                new android.os.ParcelFileDescriptor.AutoCloseInputStream(getUiAutomation().executeShellCommand("dumpsys window windows"))){
            String dump=new String(in.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);
            return dump.lines().anyMatch(line->line.contains("Window{")&&line.contains("Saha AI floating assistant"));
        }
    }
    private void click(Activity a,String label){
        runOnMainSync(()->{
            Button b=(Button)find(a.getWindow().getDecorView(),v->v instanceof Button button&&button.getText().toString().equals(label));
            check(b!=null,label+" control exists");b.performClick();
        });
    }
    private android.view.accessibility.AccessibilityNodeInfo findActive(android.view.accessibility.AccessibilityNodeInfo node,java.util.function.Predicate<android.view.accessibility.AccessibilityNodeInfo> predicate){
        if(node==null)return null;if(predicate.test(node))return node;
        for(int i=0;i<node.getChildCount();i++){var found=findActive(node.getChild(i),predicate);if(found!=null)return found;}
        return null;
    }
    private android.view.accessibility.AccessibilityNodeInfo awaitActive(java.util.function.Predicate<android.view.accessibility.AccessibilityNodeInfo> predicate,String description)throws Exception{
        return awaitActive(predicate,description,10000);
    }
    private android.view.accessibility.AccessibilityNodeInfo awaitActive(java.util.function.Predicate<android.view.accessibility.AccessibilityNodeInfo> predicate,String description,long timeoutMillis)throws Exception{
        long end=android.os.SystemClock.elapsedRealtime()+timeoutMillis;
        while(android.os.SystemClock.elapsedRealtime()<end){
            var node=findActive(getUiAutomation().getRootInActiveWindow(),n->getTargetContext().getPackageName().contentEquals(String.valueOf(n.getPackageName()))&&predicate.test(n));
            if(node!=null)return node;Thread.sleep(200);
        }
        // Disposable synthetic emulator only; show visible labels to distinguish UI issues from matcher errors.
        java.util.List<String> visible=new java.util.ArrayList<>();
        findActive(getUiAutomation().getRootInActiveWindow(),n->{if(n.getText()!=null&&visible.size()<50)visible.add(String.valueOf(n.getPackageName())+":"+n.getText());return false;});
        throw new AssertionError("Missing synthetic chat UI: "+description+"; visible="+visible);
    }
    private void clickActive(String label,boolean prefix)throws Exception{
        var node=awaitActive(n->prefix?String.valueOf(n.getText()).toLowerCase(java.util.Locale.ROOT).startsWith(label.toLowerCase(java.util.Locale.ROOT)):label.equalsIgnoreCase(String.valueOf(n.getText())),label);
        while(node!=null&&!node.isClickable())node=node.getParent();
        check(node!=null&&node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK),label+" clicked");
    }
    private void enterActive(String value)throws Exception{
        var node=awaitActive(n->"android.widget.EditText".contentEquals(String.valueOf(n.getClassName())),"dialog field");
        Bundle args=new Bundle();args.putCharSequence(android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,value);
        check(node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SET_TEXT,args),"dialog text entered");
    }
    private void verifyChatSearchUi(Activity screen,ChatArchive archive,String chat)throws Exception{
        click(screen,"Recent chats");
        clickActive("Search chats",false);
        awaitActive(n->"Search local chat history".equals(String.valueOf(n.getText())),"search title");
        enterActive("Synthetic answer");
        clickActive("Search",false);
        awaitActive(n->"Chat search • 1 matches".equals(String.valueOf(n.getText())),"one matching chat");
        clickActive("College research •",true);
        waitForIdleSync();
        runOnMainSync(()->{check(hasText(screen,"College research"),"search result opened");check(hasText(screen,"Synthetic answer"),"saved reply visible");});
        click(screen,"Recent chats");
        clickActive("Manage history",false);
        clickActive("Rename current chat",false);
        awaitActive(n->"Rename saved conversation".equals(String.valueOf(n.getText())),"rename title");
        enterActive("Renamed UI chat");
        clickActive("Save title",false);
        waitForIdleSync();
        check(archive.session(chat).title().equals("Renamed UI chat"),"UI rename persisted");
        check(archive.session(chat).turns().get(0).answer().equals("Synthetic answer"),"UI rename preserves message");
    }
    private void verifyMemorySearchUi(Activity screen,Context target)throws Exception{
        LocalStore store=new LocalStore(target);
        check(store.save("notes","saha-memory-search-marker class")&&store.save("shopping","saha-memory-search-marker carrot 1 kg"),"seed two private memory matches");
        click(screen,"Memories");
        clickActive("Search private memory",false);
        awaitActive(n->"Search private memory".equals(String.valueOf(n.getText())),"memory search title");
        enterActive("SAHA-MEMORY-SEARCH-MARKER");
        clickActive("Search",false);
        awaitActive(n->String.valueOf(n.getText()).contains("2 local matches; showing 2"),"two matching memory records");
        var found=awaitActive(n->String.valueOf(n.getText()).contains("Note: saha-memory-search-marker class")&&String.valueOf(n.getText()).contains("Shopping: saha-memory-search-marker carrot 1 kg"),"read-only private memory results");
        check(found!=null,"memory search returned categorized exact matches");
        clickActive("Close",false);clickActive("Close",false);
        waitForIdleSync();
        runOnMainSync(()->{command(screen,"find memory saha-memory-search-marker");check(hasText(screen,"carrot 1 kg"),"typed memory search returns local quantity");});
    }
    private android.app.PendingIntent foregroundStopAction(NotificationManager nm){
        for(StatusBarNotification entry:nm.getActiveNotifications()){
            if(entry.getId()!=10||entry.getNotification().actions==null)continue;
            for(android.app.Notification.Action action:entry.getNotification().actions)
                if("Stop".contentEquals(action.title)&&action.actionIntent!=null)return action.actionIntent;
        }
        return null;
    }
    private void verifyOverlay(Context target,Activity activity) throws Exception{
        check(android.provider.Settings.canDrawOverlays(target),"overlay permission granted on disposable emulator");
        check(target.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)==android.content.pm.PackageManager.PERMISSION_GRANTED,
            "microphone permission granted; no speech recording requested");
        try{
            click(activity,"Start floating assistant");
            long deadline=android.os.SystemClock.elapsedRealtime()+15000;
            while(android.os.SystemClock.elapsedRealtime()<deadline&&!overlayWindowPresent())Thread.sleep(200);
            check(overlayWindowPresent(),"real floating overlay window attached");
            NotificationManager nm=target.getSystemService(NotificationManager.class);
            // Notification posting is asynchronous even when deferred visibility is disabled.
            long notificationDeadline=android.os.SystemClock.elapsedRealtime()+15000;
            android.app.PendingIntent stop=foregroundStopAction(nm);
            while(android.os.SystemClock.elapsedRealtime()<notificationDeadline&&stop==null){
                Thread.sleep(200);stop=foregroundStopAction(nm);
            }
            check(stop!=null,"foreground notification exposes actual Stop action");
            stop.send();
            long removal=android.os.SystemClock.elapsedRealtime()+15000;
            while(android.os.SystemClock.elapsedRealtime()<removal&&overlayWindowPresent())Thread.sleep(200);
            check(!overlayWindowPresent(),"notification Stop removed floating overlay");
            long notificationRemoval=android.os.SystemClock.elapsedRealtime()+5000;
            while(android.os.SystemClock.elapsedRealtime()<notificationRemoval&&foregroundStopAction(nm)!=null)Thread.sleep(200);
            check(foregroundStopAction(nm)==null,"foreground notification removed after Stop");
        }finally{
            // Always clean up the disposable emulator, including after assertion failure.
            click(activity,"Stop floating assistant");
        }
    }
    @Override public void onStart(){
        Bundle result=new Bundle();
        Activity first=null,second=null;
        try{
            Context target=getTargetContext();
            // Never execute the synthetic smoke suite on an ordinary user's physical device.
            if(!android.os.Build.FINGERPRINT.contains("generic")&&!android.os.Build.FINGERPRINT.contains("sdk_gphone"))
                throw new IllegalStateException("This smoke runner requires an Android emulator.");
            if("dated-notes".equals(mode)){
                var prefs=target.getSharedPreferences("saha_private",Context.MODE_PRIVATE);
                check(prefs.edit().putString("notes",new org.json.JSONArray(java.util.List.of("legacy synthetic note")).toString()).remove("notes_created_at_v1").commit(),"synthetic pre-metadata note seeded");
                LocalStore notes=new LocalStore(target);
                check(notes.datedNotes().get(0).createdAt()==0L,"legacy timestamp unknown");
                long before=System.currentTimeMillis();
                check(notes.save("notes","Vegetable list\nCarrot 1 kg\nPotato 1 kg"),"new multiline note saved");
                var row=notes.datedNotes().get(1);long created=row.createdAt();
                check(created>=before&&created<=System.currentTimeMillis(),"new note real recording time");
                check(row.text().contains("Carrot 1 kg")&&row.text().contains("Potato 1 kg"),"full list kept");
                check(notes.save("notes","duplicate sample")&&notes.save("notes","duplicate sample"),"duplicate texts keep separate records");
                var reviewed=notes.read("notes");
                check(notes.changeEntry("notes",reviewed,1,"Vegetable list\nCarrot 2 kg"),"selected note edited");
                check(notes.datedNotes().get(1).createdAt()==created,"edit preserves recorded time");
                check(!notes.changeEntry("notes",reviewed,1,null),"stale note snapshot rejected");
                check(notes.changeEntry("notes",notes.read("notes"),2,null),"one duplicate removed");
                check(notes.datedNotes().size()==3&&notes.datedNotes().get(1).createdAt()==created,"delete preserves adjacent metadata");
                check(notes.merge(new org.saha.ai.core.MemoryTransfer.Snapshot(java.util.List.of("imported sample"),java.util.List.of())),"import merged");
                check(notes.datedNotes().get(notes.datedNotes().size()-1).createdAt()==0L,"imported note records no invented date");
                check(notes.datedNotes().get(1).createdAt()==created,"merge preserves known recording time");
                target.getSharedPreferences("MainActivity",Context.MODE_PRIVATE).edit().putLong("lastUpdateCheck",System.currentTimeMillis()).commit();
                Intent launch=new Intent(Intent.ACTION_MAIN).setClassName(target.getPackageName(),"org.saha.ai.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                first=startActivitySync(launch);waitForIdleSync();final Activity a=first;
                click(a,"Memories");awaitActive(n->String.valueOf(n.getText()).contains("legacy synthetic note")&&String.valueOf(n.getText()).contains("Time not recorded"),"legacy unknown date shown");
                clickActive("Vegetable list",true);
                awaitActive(n->String.valueOf(n.getText()).contains("Carrot 2 kg"),"selected entire list visible");
                clickActive("Close",false);
                click(a,"Memories");clickActive("Add note",false);
                enterActive("Creative meeting\nDiscuss logo and website");
                clickActive("Save note",false);
                awaitActive(n->String.valueOf(n.getText()).startsWith("Creative meeting")&&!String.valueOf(n.getText()).contains("Time not recorded"),"new note title and date visible");
                clickActive("Creative meeting",true);
                awaitActive(n->String.valueOf(n.getText()).contains("Discuss logo and website"),"actual note detail full contents");
                clickActive("Close",false);
                var last=notes.datedNotes().get(notes.datedNotes().size()-1);check(last.text().contains("Discuss logo and website")&&last.createdAt()>0,"UI saved actual content and time");
                result.putString("stream","\nSAHA_DATED_NOTES_PASS "+checks+" checks\n");
                finish(Activity.RESULT_OK,result);return;
            }
            if("workspace-theme".equals(mode)){
                var prefs=target.getSharedPreferences("saha_ui",Context.MODE_PRIVATE);
                check(prefs.edit().putBoolean("dark",false).commit(),"synthetic light baseline");
                target.getSharedPreferences("MainActivity",Context.MODE_PRIVATE).edit().putLong("lastUpdateCheck",System.currentTimeMillis()).commit();
                Intent launch=new Intent(Intent.ACTION_MAIN).setClassName(target.getPackageName(),"org.saha.ai.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                first=startActivitySync(launch);waitForIdleSync();final Activity light=first;
                final String draft="synthetic unsent theme draft";
                runOnMainSync(()->{
                    check(hasText(light,"Switch to dark theme"),"light theme switch visible");
                    check(hasText(light,"Dashboard")&&hasText(light,"Chat")&&hasText(light,"Assistant controls"),"shared workspace navigation visible");
                    check(find(light.getWindow().getDecorView(),v->v.getBackground() instanceof android.graphics.drawable.ColorDrawable c&&c.getColor()==0xfff7faf8)!=null,"light surface matches web design");
                    EditText input=(EditText)find(light.getWindow().getDecorView(),v->v instanceof EditText);
                    check(input!=null,"editable composer exists");input.setText(draft);
                });
                var monitor=addMonitor("org.saha.ai.MainActivity",null,false);
                click(light,"Switch to dark theme");
                second=waitForMonitorWithTimeout(monitor,10000);check(second!=null&&second!=light,"theme change recreated actual Activity");
                waitForIdleSync();final Activity dark=second;
                check(prefs.getBoolean("dark",false),"dark preference persisted");
                runOnMainSync(()->{
                    check(hasText(dark,"Switch to light theme"),"dark theme switch visible");
                    check(find(dark.getWindow().getDecorView(),v->v.getBackground() instanceof android.graphics.drawable.ColorDrawable c&&c.getColor()==0xff0c1115)!=null,"dark surface matches web design");
                    EditText input=(EditText)find(dark.getWindow().getDecorView(),v->v instanceof EditText);
                    check(input!=null&&draft.contentEquals(input.getText()),"unsent draft survives actual theme recreation");
                    check(hasText(dark,"Memories")&&hasText(dark,"Connections")&&hasText(dark,"Check for updates"),"existing controls retained");
                });
                var lightMonitor=addMonitor("org.saha.ai.MainActivity",null,false);
                click(dark,"Switch to light theme");
                final Activity restored=waitForMonitorWithTimeout(lightMonitor,10000);
                check(restored!=null&&restored!=dark,"actual light theme restored");
                waitForIdleSync();
                check(!prefs.getBoolean("dark",true),"light preference persisted");
                runOnMainSync(()->{
                    check(hasText(restored,"Switch to dark theme"),"light switch restored");
                    EditText input=(EditText)find(restored.getWindow().getDecorView(),v->v instanceof EditText);
                    check(input!=null&&draft.contentEquals(input.getText()),"draft remains after both theme switches");
                    restored.finish();
                });
                result.putString("stream","\nSAHA_THEME_PASS "+checks+" checks\n");
                finish(Activity.RESULT_OK,result);return;
            }
            if("upgrade-seed".equals(mode)||"upgrade-verify".equals(mode)){
                LocalStore local=new LocalStore(target);
                if("upgrade-seed".equals(mode)){
                    ChatArchive chat=new ChatArchive(target);
                    String id=chat.newChat();
                    check(chat.append(id,"Synthetic upgrade question","Synthetic upgrade answer"),"synthetic chat seeded");
                    check(local.save("notes","saha-upgrade-note"),"synthetic note seeded");
                    check(local.save("shopping","saha-upgrade-shopping"),"synthetic shopping seeded");
                    // The disposable emulator's shell grants propagate asynchronously.
                    // Wait for actual platform readiness, then still require a real alarm.
                    ReminderReceiver.ensureChannel(target);
                    NotificationManager seedNotifications=target.getSystemService(NotificationManager.class);
                    AlarmManager seedAlarms=target.getSystemService(AlarmManager.class);
                    long readinessDeadline=android.os.SystemClock.elapsedRealtime()+10000;
                    while(android.os.SystemClock.elapsedRealtime()<readinessDeadline &&
                            (!seedNotifications.areNotificationsEnabled()||!seedAlarms.canScheduleExactAlarms()))Thread.sleep(200);
                    check(ReminderReceiver.schedule(target,"saha-upgrade-reminder",Instant.now().plusSeconds(3600)),
                            "synthetic reminder seeded: notifications="+seedNotifications.areNotificationsEnabled()
                            +", channel="+seedNotifications.getNotificationChannel(ReminderReceiver.CHANNEL).getImportance()
                            +", exact="+seedAlarms.canScheduleExactAlarms());
                    java.io.File candidate=new java.io.File(target.getCacheDir(),"saha-test-candidate.apk");
                    int installedVersion=target.getPackageManager().getPackageInfo(target.getPackageName(),0).versionCode;
                    int expectedVersion=installedVersion+1;
                    check(AppUpdater.verifyPackage(target,candidate,expectedVersion),"same signer and higher version accepted");
                    check(!AppUpdater.verifyPackage(target,candidate,expectedVersion+1),"wrong expected version rejected");
                    java.io.File bad=new java.io.File(target.getCacheDir(),"saha-test-bad.apk");
                    try(java.io.FileOutputStream out=new java.io.FileOutputStream(bad)){out.write(new byte[]{1,2,3});}
                    check(!AppUpdater.verifyPackage(target,bad,expectedVersion),"invalid APK rejected");
                }else{
                    ChatArchive chat=new ChatArchive(target);
                    check(chat.session(chat.current()).turns().stream().anyMatch(t->t.answer().equals("Synthetic upgrade answer")),"chat retained across APK upgrade");
                    check(local.read("notes").contains("saha-upgrade-note"),"notes retained across APK upgrade");
                    check(local.read("shopping").contains("saha-upgrade-shopping"),"shopping retained across APK upgrade");
                    check(new ReminderStore(target).all().stream().anyMatch(r->r.message.equals("saha-upgrade-reminder")),"reminder retained across APK upgrade");
                    Intent launch=new Intent(Intent.ACTION_MAIN).setClassName(target.getPackageName(),"org.saha.ai.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    first=startActivitySync(launch);waitForIdleSync();final Activity screen=first;
                    runOnMainSync(()->{check(hasText(screen,"Check for updates"),"update control exists");command(screen,"read notes");check(hasText(screen,"saha-upgrade-note"),"retained note readable in UI");});
                }
                result.putString("stream","\nSAHA_UPGRADE_PASS "+mode+" "+checks+" checks\n");
                finish(Activity.RESULT_OK,result);return;
            }
            if("llama-fixture".equals(mode)||"llama-standard-fixture".equals(mode)||"llama-local-fixture".equals(mode)){
                boolean selfHosted="llama-local-fixture".equals(mode);
                boolean standard="llama-standard-fixture".equals(mode)||selfHosted;
                check(selfHosted?target.getPackageName().equals("org.saha.ai.local"):standard?target.getPackageName().equals("org.saha.ai"):target.getPackageName().endsWith(".llamatrial"),"expected app identity");
                check(LlamaTrialNative.available(),"JNI native library loaded");
                java.io.File fixture=new java.io.File(target.getCacheDir(),"saha-smoke-fixture.gguf");
                java.io.File directory=new java.io.File(target.getNoBackupFilesDir(),"llama-model-trial");
                try(java.io.FileInputStream in=new java.io.FileInputStream(fixture)){
                    check(org.saha.ai.core.LocalModelImport.copyChecked(in,directory,false,fixture.length(),()->target.getNoBackupFilesDir().getUsableSpace())>4,"generated fixture imported with actual storage preflight");
                }
                String answer=LocalInference.run(target,false,directory,new java.io.File(directory,"chosen-model.gguf"),"Synthetic local test");
                check(answer.trim().matches("A+"),"JNI returned expected synthetic tokens");
                if(standard){
                    Intent launch=new Intent(Intent.ACTION_MAIN).setClassName(target.getPackageName(),"org.saha.ai.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    first=startActivitySync(launch);waitForIdleSync();final Activity screen=first;
                    if(selfHosted)runOnMainSync(()->check(!hasText(screen,"Check for updates"),"self-built app never offers official signed updater"));
                    runOnMainSync(()->{
                        EditText input=(EditText)find(screen.getWindow().getDecorView(),v->v instanceof EditText);
                        check(input!=null,"local chat input exists");input.setText("Synthetic local UI question");
                    });
                    click(screen,"Ask local");
                    long until=android.os.SystemClock.elapsedRealtime()+90000;
                    boolean saved=false;
                    while(android.os.SystemClock.elapsedRealtime()<until){
                        ChatArchive archive=new ChatArchive(target);
                        if(archive.session(archive.current()).turns().stream().anyMatch(t->t.question().equals("Synthetic local UI question")&&t.answer().trim().matches("A+"))){saved=true;break;}
                        Thread.sleep(300);
                    }
                    check(saved,"standard app local chat produced and saved synthetic inference");
                    check(!new ConnectionSettings(target).isEnabled(),"local chat did not activate a remote connection");
                    String fingerprint=org.saha.ai.core.EngineBenchmark.fingerprint(fixture,()->false);
                    click(screen,"Connections");
                    clickActive("Local engine",false);
                    clickActive("Manage llama.cpp model",false);
                    clickActive("Manage imported model",false);
                    clickActive("Inspect model fingerprint",false);
                    check(awaitActive(n->String.valueOf(n.getText()).contains("SHA-256: "+fingerprint)&&String.valueOf(n.getText()).contains("Unrecognized checksum"),"synthetic imported file fingerprint")!=null,"actual private bytes fingerprinted and unknown label honest");
                    clickActive("Close",false);
                    check(!new ConnectionSettings(target).isEnabled(),"inspection did not enable HTTPS");
                    click(screen,"Connections");
                    clickActive("Local engine",false);
                    clickActive("Manage llama.cpp model",false);
                    clickActive("Manage imported model",false);
                    clickActive("Run local question",false);
                    enterActive("Synthetic diagnostic question");
                    clickActive("Run",false);
                    var diagnostic=awaitActive(n->String.valueOf(n.getText()).contains("Total cold trial time:")&&String.valueOf(n.getText()).contains("Sampled app process PSS:"),"actual local diagnostic result",90000);
                    check(diagnostic!=null,"real JNI trial produced local timing and sampled process PSS");
                    System.out.println("SAHA_PHONE_DIAGNOSTICS_SYNTHETIC_PASS");
                    clickActive("Close",false);
                    check(!new ConnectionSettings(target).isEnabled(),"diagnostic did not enable HTTPS");

                }
                result.putString("stream","\nSAHA_LLAMA_FIXTURE_PASS "+checks+" checks; untrained fixture only\n");
                finish(Activity.RESULT_OK,result);return;
            }
            if("doze-pair".equals(mode)||"reboot".equals(mode)){
                check(target.getSystemService(NotificationManager.class).areNotificationsEnabled(),"notification permission");
                check(target.getSystemService(AlarmManager.class).canScheduleExactAlarms(),"exact alarm permission");
                long firstDue=System.currentTimeMillis()/1000+("reboot".equals(mode)?120:40);
                if("reboot".equals(mode)){
                    check(ReminderReceiver.schedule(target,"saha-reboot-check",Instant.ofEpochSecond(firstDue)),"reboot alarm scheduled");
                    result.putString("stream","\nSAHA_REBOOT_ARMED "+firstDue+"\n");
                }else{
                    check(ReminderReceiver.schedule(target,"saha-doze-first",Instant.ofEpochSecond(firstDue)),"Doze first alarm scheduled");
                    check(ReminderReceiver.schedule(target,"saha-doze-second",Instant.ofEpochSecond(firstDue+300)),"Doze second alarm scheduled");
                    result.putString("stream","\nSAHA_DOZE_ARMED "+firstDue+" "+(firstDue+300)+"\n");
                }
                finish(Activity.RESULT_OK,result);return;
            }
            String note="smoke-"+UUID.randomUUID();
            Intent launch=new Intent(Intent.ACTION_MAIN).setClassName(target.getPackageName(),"org.saha.ai.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            first=startActivitySync(launch);waitForIdleSync();final Activity a=first;
            runOnMainSync(()->{
                check(hasText(a,"Saha AI"),"app launched");
                check(hasText(a,"Recent chats"),"recent chats entry exists");
                check(hasText(a,"Memories"),"memories entry exists");
                check(hasText(a,"Plugins"),"plugins entry exists");
                check(hasText(a,"Installed apps"),"general installed apps entry exists");
                check(hasText(a,"Device actions"),"native action catalog exists");
                java.util.List<Intent> capturedTimers=new java.util.ArrayList<>();
                Context timerContext=new android.content.ContextWrapper(target){
                    @Override public void startActivity(Intent intent){capturedTimers.add(new Intent(intent));}
                };
                AndroidActions clockActions=new AndroidActions(timerContext);
                check(clockActions.timer("Synthetic tea",300),"timer handoff dispatched to captured Android context");
                Intent timerIntent=capturedTimers.get(0);
                check(android.provider.AlarmClock.ACTION_SET_TIMER.equals(timerIntent.getAction())&&timerIntent.getIntExtra(android.provider.AlarmClock.EXTRA_LENGTH,-1)==300,"native timer exact seconds");
                check("Synthetic tea".equals(timerIntent.getStringExtra(android.provider.AlarmClock.EXTRA_MESSAGE))&&!timerIntent.getBooleanExtra(android.provider.AlarmClock.EXTRA_SKIP_UI,true),"native timer label and no skip UI");
                check((timerIntent.getFlags()&Intent.FLAG_ACTIVITY_NEW_TASK)!=0,"non-activity timer handoff flag");
                check(!clockActions.timer("Invalid",0)&&capturedTimers.size()==1,"invalid native timer never dispatched");
                check(clockActions.showTimers()&&android.provider.AlarmClock.ACTION_SHOW_TIMERS.equals(capturedTimers.get(1).getAction()),"show timers native intent");
                
                check(hasText(a,"Connections"),"connections entry exists");
                check(hasText(a,"Ask AI"),"in-app text AI entry exists");
                check(hasText(a,"Ask local"),"local chat entry exists");
                check(hasText(a,"Stop online AI request"),"online request stop entry exists");
                Button onlineStop=(Button)find(a.getWindow().getDecorView(),v->v instanceof Button button&&button.getText().toString().equals("Stop online AI request"));
                check(onlineStop!=null,"online stop button");onlineStop.performClick();
                check(hasText(a,"No online AI request is running."),"inactive stop is harmless");
                check(hasText(a,"Dictate to draft"),"on-device draft dictation entry exists");
                EditText voiceDraft=(EditText)find(a.getWindow().getDecorView(),v->v instanceof EditText);
                check(voiceDraft!=null,"editable draft exists before dictation");voiceDraft.setText("synthetic unsent draft");
                Button cancelVoice=(Button)find(a.getWindow().getDecorView(),v->v instanceof Button b&&b.getText().toString().equals("Cancel dictation"));
                check(cancelVoice!=null,"dictation cancellation control exists");cancelVoice.performClick();
                check(hasText(a,"No voice input is listening.")&&voiceDraft.getText().toString().equals("synthetic unsent draft"),"idle cancellation preserves draft without executing it");

                android.widget.CheckBox consent=(android.widget.CheckBox)find(a.getWindow().getDecorView(),v->v instanceof android.widget.CheckBox box&&box.getText().toString().equals("Include recent AI turns in this request"));
                check(consent!=null&&!consent.isChecked(),"history consent unchecked by default");
                var localH=(android.widget.CheckBox)find(a.getWindow().getDecorView(),v->v instanceof android.widget.CheckBox box&&box.getText().toString().equals("Include recent local AI turns (local only)"));
                var localM=(android.widget.CheckBox)find(a.getWindow().getDecorView(),v->v instanceof android.widget.CheckBox box&&box.getText().toString().equals("Include recent notes and shopping (local only)"));
                check(localH!=null&&localM!=null&&!localH.isChecked()&&!localM.isChecked(),"two local context opt-ins default off");
                localH.setChecked(true);localM.setChecked(true);
                command(a,"ask local");check(!localH.isChecked()&&!localM.isChecked(),"invalid local request clears contextual consent");
                localH.setChecked(true);localM.setChecked(true);
                command(a,"help");check(!localH.isChecked()&&!localM.isChecked(),"non AI command clears contextual consent");

                check(hasText(a,"AI provider not connected"),"connection status is honest by default");
                check(hasText(a,"Local AI:"),"local runtime availability shown on dashboard");
                check(hasText(a,"Start floating assistant"),"overlay start present");
                check(hasText(a,"Permission status"),"diagnostic entry point present");
                check(hasText(a,"Workspace"),"workspace overview present");
                View settingsOption=find(a.getWindow().getDecorView(),v->v instanceof Button button&&button.getText().toString().contains("Local AI engine options"));
                Button settingsToggle=(Button)find(a.getWindow().getDecorView(),v->v instanceof Button button&&button.getText().toString().equals("Settings & permissions"));
                check(settingsOption!=null&&!settingsOption.isShown()&&settingsToggle!=null,"advanced settings collapsed");
                settingsToggle.performClick();
                check(settingsOption.isShown(),"settings expands on user action");
                settingsToggle.performClick();
                check(!settingsOption.isShown(),"settings collapses again");
                check(hasText(a,"Local AI engine options"),"local engine trial entry point");
                check(hasText(a,"Choose model profile (RAM)"),"separate RAM model profile entry");
                check(hasText(a,"llama.cpp model trial"),"local model trial screen entry point");
                check(hasText(a,"LiteRT-LM model trial"),"LiteRT trial screen entry point");
                check(hasText(a,"Compare local engine quality"),"benchmark entry point");
                command(a,"please take a note: "+note);check(hasText(a,"I noted: "+note),"natural note command saved and confirmed");
                command(a,"read notes");check(hasText(a,note),"note recalled");
                command(a,"calculate 15% off 240");check(hasText(a,"Result: 204"),"real typed offline calculator correct");
                command(a,"calculate 1/3");check(hasText(a,"Approximate result: 0.333333333333"),"rounded result disclosed");
                command(a,"calculate 1/0");check(hasText(a,"Cannot divide by zero"),"invalid calculation rejected without model");
                command(a,"ask ai synthetic question");check(hasText(a,"AI is not connected"),"AI disabled by default");
                command(a,"ask local");check(hasText(a,"Enter a question after ask local"),"explicit local question requires text");
                var worker=java.util.concurrent.Executors.newSingleThreadExecutor();
                Object other=new Object();var finishJob=new java.util.concurrent.CountDownLatch(1);
                try{
                    var started=org.saha.ai.core.LocalJobs.submit(worker,other,()->{try{finishJob.await();}catch(InterruptedException ignored){Thread.currentThread().interrupt();}},()->{});
                    check(started!=null,"synthetic independent model task acquired lease");
                    command(a,"ask local synthetic test");check(hasText(a,"local model task is already in progress"),"typed local request respects shared busy state");
                }finally{finishJob.countDown();worker.shutdown();}

                command(a,"read whatsapp");check(hasText(a,"not enabled"),"WhatsApp access disabled by default");
                command(a,"remind me 25:00 invalid");check(hasText(a,"invalid"),"bad reminder rejected");
                command(a,"draft Zoom link https://zoom.us/s/12345678901?zak=synthetic");check(hasText(a,"not accepted"),"host links refused");
                command(a,"create zoom meeting");check(hasText(a,"No meeting was created"),"missing Zoom app fails honestly");
            });
            runOnMainSync(a::finish);waitForIdleSync();first=null;
            second=startActivitySync(launch);waitForIdleSync();final Activity b=second;
            runOnMainSync(()->{command(b,"read notes");check(hasText(b,note),"note persists after activity restart");});
            ChatArchive archive=new ChatArchive(target);
            check(archive.clear(),"clear synthetic chat archive");
            String chat=archive.newChat();
            check(!chat.isBlank(),"create new chat");
            check(archive.append(chat,"Synthetic AI prompt","Synthetic answer","Local"),"save synthetic AI turn");
            ChatArchive reopened=new ChatArchive(target);
            check(reopened.session(chat).turns().size()==1,"chat persists across new archive");
            check(reopened.session(chat).turns().get(0).answer().equals("Synthetic answer"),"persisted answer exact");
            check(reopened.session(chat).turns().get(0).source().equals("Local"),"local source label persisted");
            check(reopened.search("SYNTHETIC answer").size()==1,"local search finds saved reply");
            check(reopened.search("not-in-archive").isEmpty(),"local search misses unavailable entry");
            check(reopened.rename(chat,"College research"),"saved chat renamed");
            check(new ChatArchive(target).session(chat).title().equals("College research"),"renamed title persisted");
            check(reopened.search("college research").size()==1,"title searchable");
            check(reopened.session(chat).turns().get(0).answer().equals("Synthetic answer"),"rename preserves content");
            check(!reopened.rename("unknown","unused")&&!reopened.rename(chat,""),"invalid or missing title rejected");
            String next=reopened.newChat();
            check(!next.equals(chat)&&reopened.session(next).turns().isEmpty(),"new conversation independent");
            check(reopened.select(chat)&&reopened.current().equals(chat),"select recent conversation");
            verifyChatSearchUi(b,reopened,chat);
            verifyMemorySearchUi(b,target);
            click(b,"Connections");
            clickActive("Local engine",false);
            clickActive("Choose model profile (RAM)",false);
            awaitActive(n->"Model profile and device capacity".equals(String.valueOf(n.getText())),"profile dialog title");
            check(awaitActive(n->String.valueOf(n.getText()).contains("English-first model evaluation")&&String.valueOf(n.getText()).contains("Suggested budget:"),"capacity and English-first guidance")!=null,"capacity guidance displayed");
            check(awaitActive(n->String.valueOf(n.getText()).contains("Primary default candidate: Qwen2.5")&&String.valueOf(n.getText()).contains("not activated"),"provisional primary candidate guidance")!=null,"candidate approval boundary shown");
            clickActive("Close",false);
            waitForIdleSync();
            click(b,"Local model setup");
            awaitActive(n->"Local model setup".equals(String.valueOf(n.getText())),"local model setup dialog");
            check(awaitActive(n->String.valueOf(n.getText()).contains("Selected engine:")&&String.valueOf(n.getText()).contains("Available RAM:")&&String.valueOf(n.getText()).contains("Private storage free:"),"local setup device status")!=null,"direct setup shows capacity and engine");
            clickActive("Get recommended model",false);
            awaitActive(n->"Download local model".equals(String.valueOf(n.getText())),"model download catalogue");
            check(awaitActive(n->String.valueOf(n.getText()).contains("Qwen2.5-1.5B-Instruct Q3_K_M (recommended)")&&n.isChecked(),"preselected Qwen model")!=null,"Qwen preselected");
            check(awaitActive(n->String.valueOf(n.getText()).contains("Allow metered/mobile data")&&!n.isChecked(),"metered opt-in off")!=null,"metered opt-in off");
            clickActive("Review download",false);
            awaitActive(n->"Confirm model download".equals(String.valueOf(n.getText())),"explicit confirmation");
            check(awaitActive(n->String.valueOf(n.getText()).contains("Unmetered only")&&String.valueOf(n.getText()).contains("0.92 GB"),"download size and network warning")!=null,"download review specifies size and network");
            clickActive("Cancel",false);
            waitForIdleSync();
            check(!new java.io.File(target.getNoBackupFilesDir(),"llama-model-trial/chosen-model.gguf").isFile(),"cancel does not import model");
            check(!new ConnectionSettings(target).isEnabled(),"download review leaves connection disabled");
            check(reopened.clear()&&reopened.sessions().isEmpty(),"explicit chat clear works");
            ModelProfilePreferences modelProfiles=new ModelProfilePreferences(target);
            check(modelProfiles.selected()==null,"model profile initially unselected");
            check(modelProfiles.save(org.saha.ai.core.LocalModelProfile.RECOMMENDED),"save separate budget profile");
            check(new ModelProfilePreferences(target).selected()==org.saha.ai.core.LocalModelProfile.RECOMMENDED,"profile preference persists");
            check(new LocalEnginePreferences(target).selected()==org.saha.ai.core.LocalEngineCandidate.LLAMA_CPP,"profile does not change engine");
            check(!new ConnectionSettings(target).isEnabled(),"profile never enables HTTPS");
            check(modelProfiles.clear()&&modelProfiles.selected()==null,"clear model profile");
            LocalEnginePreferences trial=new LocalEnginePreferences(target);
            check(trial.selected()==org.saha.ai.core.LocalEngineCandidate.LLAMA_CPP,"llama trial default");
            check(trial.save(org.saha.ai.core.LocalEngineCandidate.LITERT_LM),"save alternate candidate");
            check(new LocalEnginePreferences(target).selected()==org.saha.ai.core.LocalEngineCandidate.LITERT_LM,"trial preference persisted");
            ConnectionSettings status=new ConnectionSettings(target);
            check(!status.isEnabled(),"trial preference does not enable a remote connection");
            check(status.status().equals("Disconnected"),"unconfigured connection status");
            try{
                check(status.save("https://example.invalid/v1/chat/completions","synthetic","",false),"synthetic configuration saved without networking");
                check(status.status().equals("Configured; not yet tested"),"saved settings not a verified connection");
                String rev=status.revision();
                status.recordResult("old-revision",true);
                check(status.status().equals("Configured; not yet tested"),"stale result ignored");
                status.recordResult(rev,false);
                check(status.status().equals("Last AI request failed"),"failure not presented as successful connection");
                // Simulated status persistence only; this is NOT a live AI response test.
                status.recordResult(rev,true);
                check(new ConnectionSettings(target).status().equals("Last AI request succeeded"),"verified-result status persisted");
            }finally{status.clear();}
            runOnMainSync(()->{command(b,"ask ai synthetic test");check(hasText(b,"AI is not connected"),"trial choice does not activate AI");});
            var syntheticMemory=new org.saha.ai.core.MemoryTransfer.Snapshot(java.util.List.of("Synthetic note"),java.util.List.of("Carrots 1 kg"));
            var syntheticKey=new javax.crypto.spec.SecretKeySpec(new byte[32],"AES");
            byte[] memoryEnvelope=org.saha.ai.core.MemoryTransfer.seal(syntheticMemory,syntheticKey,"emulator-phone","emulator-peer",1);
            check(org.saha.ai.core.MemoryTransfer.open(memoryEnvelope,syntheticKey,"emulator-phone","emulator-peer",0).snapshot().equals(syntheticMemory),"Android AES-GCM synthetic memory round-trip");
            var appCatalog=new AndroidActions(target).launchableApps();
            check(!appCatalog.isEmpty(),"device app catalog populated");
            check(appCatalog.stream().noneMatch(entry->entry.packageName().equals(target.getPackageName())),"catalog excludes Saha itself");
            LocalStore memory=new LocalStore(target);
            var before=memory.snapshot();
            var backup=new org.saha.ai.core.MemoryTransfer.Snapshot(java.util.List.of(note,"synthetic-merge-note"),java.util.List.of("synthetic-merge-shopping"));
            char[] key="synthetic emulator passphrase".toCharArray();
            var unlocked=org.saha.ai.core.MemoryBackup.open(org.saha.ai.core.MemoryBackup.seal(backup,key),key);
            java.util.Arrays.fill(key,'\0');
            check(memory.merge(unlocked),"encrypted imported snapshot merged");
            check(memory.read("notes").containsAll(before.notes())&&memory.read("notes").contains("synthetic-merge-note"),"merge preserves existing notes");
            check(memory.read("shopping").contains("synthetic-merge-shopping"),"shopping merged");
            check(memory.merge(unlocked),"repeat import safe");
            check(java.util.Collections.frequency(memory.read("notes"),"synthetic-merge-note")==1,"repeated import does not duplicate");
            var reviewedNotes=memory.read("notes");
            int noteIndex=reviewedNotes.indexOf("synthetic-merge-note");
            check(memory.changeEntry("notes",reviewedNotes,noteIndex,"synthetic-edited-note"),"selected memory edit persisted");
            check(!memory.changeEntry("notes",reviewedNotes,noteIndex,null),"stale memory edit rejected");
            check(memory.read("notes").contains("synthetic-edited-note")&&memory.read("notes").containsAll(before.notes()),"edit preserves unrelated notes");
            var purchases=memory.read("shopping");
            check(memory.changeEntry("shopping",purchases,purchases.indexOf("synthetic-merge-shopping"),null),"purchase removes one selected entry");
            check(!memory.read("shopping").contains("synthetic-merge-shopping")&&memory.read("shopping").containsAll(before.shopping()),"purchase preserves other shopping");
            BenchmarkReports history=new BenchmarkReports(target);
            check(history.delete(false)&&history.delete(true),"synthetic report state clean");
            check(history.latest(false).isEmpty()&&history.latest(true).isEmpty(),"no invented benchmark reports");
            check(history.saveCompleted(false,"synthetic completed llama report",true),"completed report persists");
            check(!history.saveCompleted(false,"partial cancelled run",false),"cancelled report never replaces");
            check(new BenchmarkReports(target).latest(false).equals("synthetic completed llama report"),"previous completed report retained");
            check(history.saveCompleted(true,"synthetic completed LiteRT report",true),"other engine report stored independently");
            check(!history.saveCompleted(false,"x".repeat(64001),true),"oversized report rejected");
            check(history.delete(false)&&history.latest(false).isEmpty()&&history.latest(true).equals("synthetic completed LiteRT report"),"delete one report leaves other engine unchanged");
            check(history.delete(true),"synthetic report cleanup");
            DevicePairStore pairing=new DevicePairStore(target);
            check(pairing.disconnect(),"synthetic pair state clean");
            var phonePair=org.saha.ai.core.DevicePairing.begin();var peerPair=org.saha.ai.core.DevicePairing.begin();
            var localPair=phonePair.derive(peerPair.invitation());var remotePair=peerPair.derive(phonePair.invitation());
            check(localPair.verification().equals(remotePair.verification()),"Android paired verification codes agree");
            check(pairing.saveConfirmed(localPair),"confirmed key wrapped by Android Keystore");
            var storedPair=new DevicePairStore(target).current();
            check(storedPair!=null&&storedPair.peerId().equals(localPair.peerId())&&java.util.Arrays.equals(storedPair.key().getEncoded(),remotePair.memoryKey().getEncoded()),"pair unwrap and identity verified");
            check(pairing.nextSent(storedPair)==1&&pairing.nextSent(storedPair)==2,"outgoing sequences reserved persistently");
            var peerMemory=new org.saha.ai.core.MemoryTransfer.Snapshot(java.util.List.of("synthetic-peer-note"),java.util.List.of("synthetic-peer-shopping"));
            byte[] peerFile=org.saha.ai.core.MemoryTransfer.seal(peerMemory,remotePair.memoryKey(),remotePair.localId(),remotePair.peerId(),1);
            var incoming=org.saha.ai.core.MemoryTransfer.open(peerFile,storedPair.key(),storedPair.peerId(),storedPair.localId(),0);
            check(pairing.whileCurrent(storedPair,()->memory.mergePaired(incoming,storedPair.localId(),storedPair.peerId())),"authenticated peer memory merge committed");
            check(memory.received(storedPair.localId(),storedPair.peerId())==1&&memory.read("notes").contains("synthetic-peer-note"),"sequence and data committed together");
            check(!memory.mergePaired(incoming,storedPair.localId(),storedPair.peerId()),"paired replay blocked atomically");
            // Disposable duplex streams exercise the authenticated wire protocol, not external networks.
            byte[] lanEnvelope=org.saha.ai.core.MemoryTransfer.seal(peerMemory,remotePair.memoryKey(),remotePair.localId(),remotePair.peerId(),2);
            var inRx=new java.io.PipedInputStream(65536);var outTx=new java.io.PipedOutputStream(inRx);
            var inTx=new java.io.PipedInputStream(65536);var outRx=new java.io.PipedOutputStream(inTx);
            var lanExecutor=java.util.concurrent.Executors.newSingleThreadExecutor();
            try{
                var preview=lanExecutor.submit(()->{try(var in=inRx;var out=outRx){return org.saha.ai.core.PeerLanProtocol.receive(in,out,storedPair.key(),storedPair.peerId(),storedPair.localId(),1);}});
                try(var in=inTx;var out=outTx){org.saha.ai.core.PeerLanProtocol.send(in,out,remotePair.memoryKey(),remotePair.localId(),remotePair.peerId(),lanEnvelope);}
                var resultLan=preview.get(5,java.util.concurrent.TimeUnit.SECONDS);
                check(resultLan.sequence()==2&&resultLan.snapshot().equals(peerMemory),"Android authenticated stream preview");
                check(memory.received(storedPair.localId(),storedPair.peerId())==1,"preview does not merge or advance sequence");
            }finally{lanExecutor.shutdownNow();}
            check(pairing.disconnect()&&!pairing.configured()&&!pairing.matches(storedPair),"disconnect removes local pairing");
            check(!pairing.whileCurrent(storedPair,()->memory.mergePaired(incoming,storedPair.localId(),storedPair.peerId())),"revoked peer cannot merge");
            verifyAwakeReminder(target);
            verifyOverlay(target,b);
            runOnMainSync(()->{command(b,"Hi Saha, open app no-such-synthetic-app");check(hasText(b,"No installed launchable app"),"missing app reports failure");});
            runOnMainSync(()->{command(b,"Hi Saha, open Settings");check(hasText(b,"Settings open requested."),"explicit open Settings command accepted");});
            long settingsDeadline=android.os.SystemClock.elapsedRealtime()+12000;
            boolean settingsVisible=false;
            while(android.os.SystemClock.elapsedRealtime()<settingsDeadline&&!settingsVisible){
                try(android.os.ParcelFileDescriptor.AutoCloseInputStream in=new android.os.ParcelFileDescriptor.AutoCloseInputStream(getUiAutomation().executeShellCommand("dumpsys activity activities"))){
                    String dump=new String(in.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);
                    settingsVisible=dump.lines().anyMatch(line->line.contains("ResumedActivity")&&line.contains("com.android.settings"));
                }
                if(!settingsVisible)Thread.sleep(300);
            }
            check(settingsVisible,"Settings app truly became foreground");
            result.putString("stream","\nSAHA_SMOKE_PASS "+checks+" checks\n");
            finish(Activity.RESULT_OK,result);
        }catch(Throwable error){
            result.putString("stream","\nSAHA_SMOKE_FAIL "+error.getClass().getSimpleName()+": "+error.getMessage()+"\n");
            finish(Activity.RESULT_CANCELED,result);
        }finally{
            final Activity a=first,b=second;
            runOnMainSync(()->{if(a!=null)a.finish();if(b!=null)b.finish();});
        }
    }
}

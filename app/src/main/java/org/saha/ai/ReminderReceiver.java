package org.saha.ai;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.Build;
import java.time.*;
import org.saha.ai.core.DailyReminder;
import java.util.UUID;

public class ReminderReceiver extends BroadcastReceiver {
    static final String CHANNEL = "saha_reminders";
    private static final Object LOCK=new Object();
    private static final String ACTION = "org.saha.ai.REMINDER";
    private static final String SNOOZE = "org.saha.ai.SNOOZE_REMINDER";
    static void ensureChannel(Context c) {
        c.getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(CHANNEL, "Saha reminders", NotificationManager.IMPORTANCE_HIGH));
    }
    private static boolean canSchedule(Context context){
        AlarmManager alarms=context.getSystemService(AlarmManager.class);
        ensureChannel(context);
        NotificationManager nm=context.getSystemService(NotificationManager.class);
        return nm.areNotificationsEnabled() && nm.getNotificationChannel(CHANNEL).getImportance()!=NotificationManager.IMPORTANCE_NONE
            && (Build.VERSION.SDK_INT<31 || alarms.canScheduleExactAlarms());
    }
    static org.saha.ai.core.CommandEngine.Reminders actions(Context context) {
        return new org.saha.ai.core.CommandEngine.Reminders(){
            @Override public boolean schedule(String msg,Instant t){return ReminderReceiver.schedule(context,msg,t);}
            @Override public boolean scheduleDaily(String msg,Instant first,LocalTime time,ZoneId zone){return ReminderReceiver.scheduleDaily(context,msg,first,time,zone);}
            @Override public java.util.List<String> list(){
                java.util.List<ReminderStore.Record> rows=new ReminderStore(context).all();
                rows.sort(java.util.Comparator.comparing(r->r.when));
                java.util.List<String> out=new java.util.ArrayList<>();
                for(ReminderStore.Record r:rows)
                    out.add(r.when.atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))+" "+r.message+r.recurrence());
                return out;
            }
            @Override public String cancelAt(Instant instant){
                synchronized(LOCK){
                    java.util.List<ReminderStore.Record> found=new java.util.ArrayList<>();
                    for(ReminderStore.Record r:new ReminderStore(context).all())if(r.when.equals(instant))found.add(r);
                    if(found.isEmpty())return "No matching reminder.";
                    if(found.size()>1)return "Several reminders match that time. None cancelled.";
                    return cancelSelected(context,found.get(0))?"Reminder cancelled.":"Could not cancel reminder.";
                }
            }
        };
    }
    /** Cancel only the specific record the owner reviewed. No guessing if it was delivered or changed. */
    static boolean cancelSelected(Context context, ReminderStore.Record expected){
        if(expected==null)return false;
        synchronized(LOCK){
            ReminderStore store=new ReminderStore(context);ReminderStore.Record current=store.get(expected.id);
            if(current==null||!current.matches(expected))return false;
            if(!store.remove(current.id))return false;
            cancelAlarm(context,current.id);
            return true;
        }
    }
    enum EditResult { UPDATED, UNCHANGED, STALE, UNAVAILABLE, STORAGE_FAILURE }
    /** Schedule the replacement first with a fresh alarm identity. An old or orphan broadcast
     * cannot deliver if its ID is absent from the private store. Keep the old alarm until the
     * replacement is persisted; no cancellation or guessed matching by time.
     */
    static EditResult rescheduleSelected(Context context,ReminderStore.Record expected,String message,Instant when){
        return rescheduleSelected(context,expected,message,when,expected!=null&&expected.daily(),expected!=null&&expected.daily()?expected.dailyZone:ZoneId.systemDefault());
    }
    static EditResult rescheduleSelected(Context context,ReminderStore.Record expected,String message,Instant when,boolean daily,ZoneId zone){
        synchronized(LOCK){
            if(expected==null)return EditResult.STALE;
            ReminderStore store=new ReminderStore(context);ReminderStore.Record current=store.get(expected.id);
            Instant now=Instant.now();
            if(current==null||!current.matches(expected)||!current.when.isAfter(now))return EditResult.STALE;
            if(message==null||message.trim().isEmpty()||message.length()>2000||when==null||!when.isAfter(now))return EditResult.UNAVAILABLE;
            LocalTime time=daily?when.atZone(zone).toLocalTime():null;
            ZoneId dailyZone=daily?zone:null;
            if(current.when.equals(when)&&current.message.equals(message)&&java.util.Objects.equals(current.dailyTime,time)&&java.util.Objects.equals(current.dailyZone,dailyZone))return EditResult.UNCHANGED;
            if(daily&&zone.getRules().getValidOffsets(when.atZone(zone).toLocalDateTime()).size()!=1)return EditResult.UNAVAILABLE;
            ReminderStore.Record replacement=new ReminderStore.Record(UUID.randomUUID().toString(),message,when,time,dailyZone);
            if(!scheduleExisting(context,replacement))return EditResult.UNAVAILABLE;
            if(!store.replace(current,replacement)){
                // Restore old in-memory record if a SharedPreferences disk commit failed.
                store.restoreOriginal(current,replacement.id);
                cancelAlarm(context,replacement.id);
                return EditResult.STORAGE_FAILURE;
            }
            cancelAlarm(context,current.id);
            return EditResult.UPDATED;
        }
    }
    private static void cancelAlarm(Context context,String id){
        PendingIntent pi=PendingIntent.getBroadcast(context,0,alarmIntent(context,id),
                PendingIntent.FLAG_NO_CREATE|PendingIntent.FLAG_IMMUTABLE);
        if(pi!=null){context.getSystemService(AlarmManager.class).cancel(pi);pi.cancel();}
    }
    private static Intent alarmIntent(Context context,String id){
        return new Intent(context,ReminderReceiver.class).setAction(ACTION).setData(Uri.parse("saha-reminder://"+id));
    }
    static boolean schedule(Context context, String message, Instant when) {
        return scheduleDaily(context,message,when,null,null);
    }
    static boolean scheduleDaily(Context context,String message,Instant when,LocalTime dailyTime,ZoneId dailyZone){
        synchronized(LOCK){
        if (!canSchedule(context) || !when.isAfter(Instant.now())) return false;
        ReminderStore store=new ReminderStore(context);
        if((dailyTime==null)!=(dailyZone==null))return false;
        if(dailyTime!=null&&(!when.atZone(dailyZone).toLocalTime().equals(dailyTime)||dailyZone.getRules().getValidOffsets(when.atZone(dailyZone).toLocalDateTime()).size()!=1))return false;
        ReminderStore.Record record=new ReminderStore.Record(UUID.randomUUID().toString(),message,when,dailyTime,dailyZone);
        if(!store.put(record)) return false;
        if(!scheduleExisting(context,record)){store.remove(record.id);return false;}
        return true;
        }
    }
    private static boolean scheduleExisting(Context context,ReminderStore.Record record){
        if(!canSchedule(context))return false;
        AlarmManager alarms=context.getSystemService(AlarmManager.class);
        Intent intent=alarmIntent(context,record.id);
        PendingIntent pending=PendingIntent.getBroadcast(context,0,intent,
            PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        try {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,record.when.toEpochMilli(),pending);
            return true;
        } catch(SecurityException e){pending.cancel();return false;}
    }
    static void restore(Context context){
        synchronized(LOCK){
        ReminderStore store=new ReminderStore(context);
        for(ReminderStore.Record record:store.all()){
            if(record.when.isAfter(Instant.now())) scheduleExisting(context,record);
            else deliver(context,record,store,true);
        }
        }
    }
    private static void deliver(Context context,ReminderStore.Record record,ReminderStore store,boolean missed){
        NotificationManager nm=context.getSystemService(NotificationManager.class);
        ensureChannel(context);
        if(!nm.areNotificationsEnabled() || nm.getNotificationChannel(CHANNEL).getImportance()==NotificationManager.IMPORTANCE_NONE)return;
        Notification.Builder builder=new Notification.Builder(context,CHANNEL)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(missed?"Missed Saha reminder":"Saha reminder")
            .setContentText(record.message).setStyle(new Notification.BigTextStyle().bigText(record.message)).setVisibility(Notification.VISIBILITY_PRIVATE)
            .setAutoCancel(true);
        // On Android 12+ the notification action requires an unlocked device.
        if(Build.VERSION.SDK_INT>=31){
            for(int minutes:new int[]{5,10}){
                Intent action=new Intent(context,ReminderReceiver.class).setAction(SNOOZE)
                    .setData(Uri.parse("saha-snooze://"+record.id+"/"+minutes));
                PendingIntent pi=PendingIntent.getBroadcast(context,0,action,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
                builder.addAction(new Notification.Action.Builder(0,"Snooze "+minutes+" min",pi)
                    .setAuthenticationRequired(true).build());
            }
        }
        if(record.daily()){
            // Fresh alarm identity per occurrence makes old broadcasts and snooze actions non-repeating.
            Instant next=DailyReminder.nextAfter(Instant.now(),record.dailyTime,record.dailyZone);
            ReminderStore.Record replacement=new ReminderStore.Record(UUID.randomUUID().toString(),record.message,next,record.dailyTime,record.dailyZone);
            boolean armed=scheduleExisting(context,replacement);
            if(!store.replace(record,replacement)){
                store.restoreOriginal(record,replacement.id);
                if(armed)cancelAlarm(context,replacement.id);
                return;
            }
            cancelAlarm(context,record.id);
            // If permission vanished, pending next occurrence remains stored; restore re-arms it.
            nm.notify(record.id,1,builder.build());
        }else{
            nm.notify(record.id,1,builder.build());
            store.remove(record.id);
        }
    }
    /** Only a still-active, private Saha reminder notification can be snoozed.
     * No message is carried in the action intent; use the app's own notification.
     * Reusing an old action while a replacement is pending cannot create a second reminder.
     */
    private static void snooze(Context context,Uri data){
        if(Build.VERSION.SDK_INT<31 || data==null || !"saha-snooze".equals(data.getScheme()))return;
        if(context.getSystemService(KeyguardManager.class).isDeviceLocked())return;
        String id=data.getHost(),path=data.getPath();
        if(id==null || !("/5".equals(path)||"/10".equals(path)))return;
        try{if(!UUID.fromString(id).toString().equals(id))return;}catch(IllegalArgumentException e){return;}
        NotificationManager nm=context.getSystemService(NotificationManager.class);
        String message=null;
        for(android.service.notification.StatusBarNotification active:nm.getActiveNotifications()){
            if(!id.equals(active.getTag())||active.getId()!=1||!context.getPackageName().equals(active.getPackageName()))continue;
            Notification n=active.getNotification();
            if(!CHANNEL.equals(n.getChannelId()))continue;
            CharSequence full=n.extras.getCharSequence(Notification.EXTRA_BIG_TEXT);
            if(full!=null)message=full.toString();
            break;
        }
        if(message==null||message.trim().isEmpty()||message.length()>2000)return;
        ReminderStore store=new ReminderStore(context);
        if(store.get(id)!=null)return; // Delivery has not committed; never duplicate it.
        String nextId=UUID.nameUUIDFromBytes(("saha-snooze-v1:"+id).getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
        ReminderStore.Record existing=store.get(nextId);
        if(existing!=null){
            if(existing.message.equals(message))nm.cancel(id,1);
            return;
        }
        Instant due=Instant.ofEpochMilli(System.currentTimeMillis()+("/5".equals(path)?300_000L:600_000L));
        ReminderStore.Record replacement=new ReminderStore.Record(nextId,message,due);
        if(!scheduleExisting(context,replacement)){
            android.widget.Toast.makeText(context,"Could not snooze. Original reminder kept.",android.widget.Toast.LENGTH_LONG).show();return;
        }
        if(!store.put(replacement)){
            store.remove(nextId);cancelAlarm(context,nextId);
            android.widget.Toast.makeText(context,"Could not save snooze. Original reminder kept.",android.widget.Toast.LENGTH_LONG).show();return;
        }
        nm.cancel(id,1);
        android.widget.Toast.makeText(context,"Snoozed for "+("/5".equals(path)?"5":"10")+" minutes.",android.widget.Toast.LENGTH_SHORT).show();
    }
    @Override public void onReceive(Context context,Intent intent) {
        synchronized(LOCK){
        String action=intent.getAction();
        if(Intent.ACTION_BOOT_COMPLETED.equals(action)||Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
                ||AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED.equals(action)){
            restore(context);return;
        }
        if(SNOOZE.equals(action)){snooze(context,intent.getData());return;}
        if(!ACTION.equals(action)||intent.getData()==null)return;
        ReminderStore store=new ReminderStore(context);
        ReminderStore.Record record=store.get(intent.getData().getHost());
        if(record==null)return;
        // A replay/early broadcast cannot send a reminder before its recorded time.
        if(record.when.isAfter(Instant.now())){scheduleExisting(context,record);return;}
        deliver(context,record,store,false);
        }
    }
}

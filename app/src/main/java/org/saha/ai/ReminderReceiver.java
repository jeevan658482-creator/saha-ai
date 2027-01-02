package org.saha.ai;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.Build;
import java.time.Instant;
import java.util.UUID;

public class ReminderReceiver extends BroadcastReceiver {
    static final String CHANNEL = "saha_reminders";
    private static final Object LOCK=new Object();
    private static final String ACTION = "org.saha.ai.REMINDER";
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
            @Override public java.util.List<String> list(){
                java.util.List<ReminderStore.Record> rows=new ReminderStore(context).all();
                rows.sort(java.util.Comparator.comparing(r->r.when));
                java.util.List<String> out=new java.util.ArrayList<>();
                for(ReminderStore.Record r:rows)
                    out.add(r.when.atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))+" "+r.message);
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
            if(current==null||!current.when.equals(expected.when)||!current.message.equals(expected.message))return false;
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
        synchronized(LOCK){
            if(expected==null)return EditResult.STALE;
            ReminderStore store=new ReminderStore(context);ReminderStore.Record current=store.get(expected.id);
            Instant now=Instant.now();
            if(current==null||!current.when.equals(expected.when)||!current.message.equals(expected.message)||!current.when.isAfter(now))return EditResult.STALE;
            if(message==null||message.trim().isEmpty()||message.length()>2000||when==null||!when.isAfter(now))return EditResult.UNAVAILABLE;
            if(current.when.equals(when)&&current.message.equals(message))return EditResult.UNCHANGED;
            ReminderStore.Record replacement=new ReminderStore.Record(UUID.randomUUID().toString(),message,when);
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
        synchronized(LOCK){
        if (!canSchedule(context) || !when.isAfter(Instant.now())) return false;
        ReminderStore store=new ReminderStore(context);
        ReminderStore.Record record=new ReminderStore.Record(UUID.randomUUID().toString(),message,when);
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
        Notification n=new Notification.Builder(context,CHANNEL)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(missed?"Missed Saha reminder":"Saha reminder")
            .setContentText(record.message).setStyle(new Notification.BigTextStyle().bigText(record.message)).setVisibility(Notification.VISIBILITY_PRIVATE)
            .setAutoCancel(true).build();
        nm.notify(record.id,1,n);
        store.remove(record.id);
    }
    @Override public void onReceive(Context context,Intent intent) {
        synchronized(LOCK){
        String action=intent.getAction();
        if(Intent.ACTION_BOOT_COMPLETED.equals(action)||Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
                ||AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED.equals(action)){
            restore(context);return;
        }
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

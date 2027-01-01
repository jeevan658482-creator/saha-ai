package org.saha.ai;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.Build;
import java.time.Instant;
import java.util.UUID;

public class ReminderReceiver extends BroadcastReceiver {
    static final String CHANNEL = "saha_reminders";
    private static final String ACTION = "org.saha.ai.REMINDER";
    static void ensureChannel(Context c) {
        c.getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(CHANNEL, "Saha reminders", NotificationManager.IMPORTANCE_HIGH));
    }
    private static boolean canSchedule(Context context){
        AlarmManager alarms=context.getSystemService(AlarmManager.class);
        return context.getSystemService(NotificationManager.class).areNotificationsEnabled()
            && (Build.VERSION.SDK_INT<31 || alarms.canScheduleExactAlarms());
    }
    static boolean schedule(Context context, String message, Instant when) {
        if (!canSchedule(context) || !when.isAfter(Instant.now())) return false;
        ReminderStore store=new ReminderStore(context);
        ReminderStore.Record record=new ReminderStore.Record(UUID.randomUUID().toString(),message,when);
        if(!store.put(record)) return false;
        if(!scheduleExisting(context,record)){store.remove(record.id);return false;}
        return true;
    }
    private static boolean scheduleExisting(Context context,ReminderStore.Record record){
        if(!canSchedule(context))return false;
        AlarmManager alarms=context.getSystemService(AlarmManager.class);
        Intent intent=new Intent(context,ReminderReceiver.class).setAction(ACTION)
            .setData(Uri.parse("saha-reminder://"+record.id));
        PendingIntent pending=PendingIntent.getBroadcast(context,0,intent,
            PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        try {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,record.when.toEpochMilli(),pending);
            return true;
        } catch(SecurityException e){pending.cancel();return false;}
    }
    static void restore(Context context){
        ReminderStore store=new ReminderStore(context);
        for(ReminderStore.Record record:store.all()){
            if(record.when.isAfter(Instant.now())) scheduleExisting(context,record);
            else deliver(context,record,store,true);
        }
    }
    private static void deliver(Context context,ReminderStore.Record record,ReminderStore store,boolean missed){
        NotificationManager nm=context.getSystemService(NotificationManager.class);
        if(!nm.areNotificationsEnabled())return;
        ensureChannel(context);
        Notification n=new Notification.Builder(context,CHANNEL)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(missed?"Missed Saha reminder":"Saha reminder")
            .setContentText(record.message).setVisibility(Notification.VISIBILITY_PRIVATE)
            .setAutoCancel(true).build();
        nm.notify(record.id,1,n);
        store.remove(record.id);
    }
    @Override public void onReceive(Context context,Intent intent) {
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

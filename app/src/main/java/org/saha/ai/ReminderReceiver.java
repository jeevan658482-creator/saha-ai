package org.saha.ai;

import android.app.*;
import android.content.*;
import android.os.Build;
import java.time.Instant;
import java.util.UUID;

public class ReminderReceiver extends BroadcastReceiver {
    static final String CHANNEL = "saha_reminders";
    static void ensureChannel(Context c) {
        c.getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(CHANNEL, "Saha reminders", NotificationManager.IMPORTANCE_HIGH));
    }
    static boolean schedule(Context context, String message, Instant when) {
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        NotificationManager notifications = context.getSystemService(NotificationManager.class);
        if (!notifications.areNotificationsEnabled() ||
                (Build.VERSION.SDK_INT >= 31 && !alarms.canScheduleExactAlarms())) return false;
        String id = UUID.randomUUID().toString();
        Intent intent = new Intent(context, ReminderReceiver.class).setAction("org.saha.ai.REMINDER")
                .setData(android.net.Uri.parse("saha-reminder://" + id)).putExtra("message",message);
        PendingIntent pending = PendingIntent.getBroadcast(context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        try {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when.toEpochMilli(), pending);
            return true;
        } catch (SecurityException e) { pending.cancel(); return false; }
    }
    @Override public void onReceive(Context context, Intent intent) {
        if (!"org.saha.ai.REMINDER".equals(intent.getAction())) return;
        String message = intent.getStringExtra("message");
        if (message == null) return;
        ensureChannel(context);
        Notification n = new Notification.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_popup_reminder).setContentTitle("Saha reminder")
            .setContentText(message).setVisibility(Notification.VISIBILITY_PRIVATE)
            .setAutoCancel(true).build();
        context.getSystemService(NotificationManager.class).notify(intent.getDataString(), 1, n);
    }
}

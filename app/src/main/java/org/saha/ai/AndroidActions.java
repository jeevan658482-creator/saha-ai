package org.saha.ai;

import android.app.Activity;
import android.content.*;
import android.content.pm.*;
import android.provider.Settings;
import java.util.*;
import android.provider.CalendarContract;
import android.provider.AlarmClock;
import java.time.LocalTime;
import java.time.Instant;
import org.saha.ai.core.CommandEngine;

/** Native handoffs; no WhatsApp send or calendar save. Clock owns requested alarms. */
final class AndroidActions implements CommandEngine.DraftActions {
    private final Context context;
    AndroidActions(Context context){this.context=context;}
    private boolean open(Intent intent){
        if(!(context instanceof Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try{context.startActivity(intent);return true;}
        catch(ActivityNotFoundException|SecurityException e){return false;}
    }
    @Override public String readWhatsApp(){return WhatsAppNotifications.readCurrent();}
    @Override public boolean whatsapp(String message){
        Intent personal=new Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT,message).setPackage("com.whatsapp");
        if(open(personal))return true;
        return open(new Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT,message).setPackage("com.whatsapp.w4b"));
    }
    @Override public boolean alarm(String label,LocalTime time){
        return open(new Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR,time.getHour())
            .putExtra(AlarmClock.EXTRA_MINUTES,time.getMinute())
            .putExtra(AlarmClock.EXTRA_MESSAGE,label)
            .putExtra(AlarmClock.EXTRA_SKIP_UI,false));
    }
    @Override public String openApp(String name){
        String label=name.trim();
        if(label.equalsIgnoreCase("Settings"))return open(new Intent(Settings.ACTION_SETTINGS))?"Settings open requested.":"Settings could not be opened.";
        if(label.equalsIgnoreCase("Calendar")){
            Intent calendar=Intent.makeMainSelectorActivity(Intent.ACTION_MAIN,Intent.CATEGORY_APP_CALENDAR);
            if(open(calendar))return "Calendar open requested.";
        }
        PackageManager pm=context.getPackageManager();
        Intent launcher=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        Map<String,ResolveInfo> matches=new LinkedHashMap<>();
        for(ResolveInfo info:pm.queryIntentActivities(launcher,0)){
            if(info.activityInfo==null||info.activityInfo.packageName.equals(context.getPackageName()))continue;
            CharSequence item=info.loadLabel(pm);
            if(item!=null&&item.toString().trim().equalsIgnoreCase(label))
                matches.putIfAbsent(info.activityInfo.packageName,info);
        }
        if(matches.size()>1)return "More than one app has that name. No app opened.";
        if(matches.isEmpty())return "No installed launchable app named "+label+" was found.";
        ResolveInfo info=matches.values().iterator().next();
        Intent target=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(new ComponentName(info.activityInfo.packageName,info.activityInfo.name));
        return open(target)?label+" open requested.":label+" could not be opened.";
    }
    @Override public boolean openZoom(){
        Intent launch=context.getPackageManager().getLaunchIntentForPackage("us.zoom.videomeetings");
        return launch!=null&&open(launch);
    }
    @Override public boolean showAlarms(){return open(new Intent(AlarmClock.ACTION_SHOW_ALARMS));}
    @Override public boolean calendar(String title,Instant start,Instant end){
        return open(new Intent(Intent.ACTION_INSERT,CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE,title)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME,start.toEpochMilli())
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME,end.toEpochMilli()));
    }
}

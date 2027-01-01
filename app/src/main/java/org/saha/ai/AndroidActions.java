package org.saha.ai;

import android.app.Activity;
import android.content.*;
import android.provider.CalendarContract;
import java.time.Instant;
import org.saha.ai.core.CommandEngine;

/** These integrations only open native draft UI; never send or save on the user's behalf. */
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
    @Override public boolean calendar(String title,Instant start,Instant end){
        return open(new Intent(Intent.ACTION_INSERT,CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE,title)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME,start.toEpochMilli())
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME,end.toEpochMilli()));
    }
}

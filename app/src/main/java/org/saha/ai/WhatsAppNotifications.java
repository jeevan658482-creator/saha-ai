package org.saha.ai;

import android.app.Notification;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.*;

/** On-demand view of current WhatsApp notifications only. Nothing is retained or sent remotely. */
public class WhatsAppNotifications extends NotificationListenerService {
    private static volatile WhatsAppNotifications active;
    @Override public void onListenerConnected(){active=this;}
    @Override public void onListenerDisconnected(){if(active==this)active=null;super.onListenerDisconnected();}
    @Override public void onDestroy(){if(active==this)active=null;super.onDestroy();}
    static String readCurrent(){
        WhatsAppNotifications service=active;
        if(service==null)return "WhatsApp notification access is not enabled or the connection is not ready.";
        try{
            StatusBarNotification[] notifications=service.getActiveNotifications();
            if(notifications==null)return "No active WhatsApp notifications.";
            Arrays.sort(notifications,Comparator.comparingLong(StatusBarNotification::getPostTime).reversed());
            List<String> lines=new ArrayList<>();
            for(StatusBarNotification entry:notifications){
                String p=entry.getPackageName();
                if(!"com.whatsapp".equals(p)&&!"com.whatsapp.w4b".equals(p))continue;
                Notification notification=entry.getNotification();
                if(notification==null||notification.extras==null||(notification.flags&Notification.FLAG_GROUP_SUMMARY)!=0)continue;
                CharSequence title=notification.extras.getCharSequence(Notification.EXTRA_TITLE);
                CharSequence message=notification.extras.getCharSequence(Notification.EXTRA_BIG_TEXT);
                if(message==null)message=notification.extras.getCharSequence(Notification.EXTRA_TEXT);
                if(message==null||message.toString().trim().isEmpty())continue;
                String content=(title==null?"WhatsApp":title.toString())+": "+message;
                if(content.length()>500)content=content.substring(0,500)+"…";
                lines.add(content);
                if(lines.size()==5)break;
            }
            return lines.isEmpty()?"No active WhatsApp message notifications.":String.join("; ",lines);
        }catch(SecurityException e){return "Notification permission is unavailable.";}
    }
}

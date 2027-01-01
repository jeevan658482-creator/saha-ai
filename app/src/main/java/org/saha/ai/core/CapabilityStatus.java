package org.saha.ai.core;

/** Reports permission and platform observations, never promises physical-device delivery. */
public record CapabilityStatus(boolean overlay,boolean microphone,boolean notifications,boolean reminderChannel,
                               boolean exactAlarm,boolean offlineSpeech,boolean batteryExempt) {
    public boolean floatingReady(){return overlay&&microphone;}
    public boolean voiceReady(){return floatingReady()&&offlineSpeech;}
    public boolean remindersReady(){return notifications&&reminderChannel&&exactAlarm;}
    private static String yesNo(boolean value){return value?"Allowed":"Not allowed";}
    public String report(){
        return "Floating overlay: "+yesNo(overlay)+"\nMicrophone: "+yesNo(microphone)
            +"\nApp notifications: "+yesNo(notifications)+"\nReminder notification channel: "+yesNo(reminderChannel)
            +"\nExact alarms: "+yesNo(exactAlarm)+"\nOn-device speech engine: "+(offlineSpeech?"Available; language not verified":"Unavailable")
            +"\nBattery optimization exemption: "+(batteryExempt?"Present":"Not present")
            +"\n\nFloating button: "+(floatingReady()?"Permission ready":"Needs permission")
            +"\nOffline voice: "+(voiceReady()?"Prerequisites present":"Not ready; typed commands still work")
            +"\nReminder scheduling: "+(remindersReady()?"Permission ready":"Needs permission")
            +"\n\nThese are current Android status checks, not proof that speech or an alarm will work on this phone. Manufacturer battery policies may still delay reminders.";
    }
}

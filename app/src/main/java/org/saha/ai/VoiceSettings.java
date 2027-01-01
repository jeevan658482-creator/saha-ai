package org.saha.ai;

import android.content.Context;
import android.content.SharedPreferences;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import java.util.*;

final class VoiceSettings {
    private final SharedPreferences prefs;
    VoiceSettings(Context c){prefs=c.getSharedPreferences("saha_voice_private",Context.MODE_PRIVATE);}
    String tag(){return prefs.getString("language","");}
    Locale locale(){return tag().isEmpty()?Locale.getDefault():Locale.forLanguageTag(tag());}
    void set(String tag){prefs.edit().putString("language",tag).apply();}
    static boolean selectOfflineVoice(TextToSpeech tts,Locale locale){
        Set<Voice> voices;
        try{voices=tts.getVoices();}catch(RuntimeException e){return false;}
        if(voices==null)return false;
        Voice best=null;
        for(Voice v:voices){
            if(v.isNetworkConnectionRequired()||!v.getLocale().getLanguage().equals(locale.getLanguage())||
               (v.getFeatures()!=null&&v.getFeatures().contains("notInstalled")))continue;
            if(best==null || (v.getLocale().equals(locale)&&!best.getLocale().equals(locale))
                || (v.getLocale().equals(best.getLocale())&&v.getQuality()>best.getQuality())) best=v;
        }
        return best!=null && tts.setVoice(best)==TextToSpeech.SUCCESS;
    }
}

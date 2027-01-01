package org.saha.ai;

import android.app.*;
import android.content.*;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.provider.Settings;
import android.speech.*;
import android.speech.tts.TextToSpeech;
import android.view.*;
import android.widget.*;
import java.time.Clock;
import java.util.*;

public class FloatingService extends Service implements RecognitionListener {
    private WindowManager wm;
    private TextView bubble;
    private SpeechRecognizer recognizer;
    private TextToSpeech voice;
    private boolean listening, ttsReady;
    private org.saha.ai.core.CommandEngine engine;
    private AssistantDispatcher dispatcher;
    @Override public void onCreate() {
        super.onCreate();
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("saha_active","Saha assistant",NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop=PendingIntent.getService(this,99,new Intent(this,FloatingService.class).setAction("STOP"),
                PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        startForeground(10,new Notification.Builder(this,"saha_active")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentTitle("Saha AI")
                .setContentText("Tap the floating button to listen; microphone is not continuously listening.")
                .setOngoing(true).addAction(new Notification.Action.Builder(null,"Stop",stop).build()).build());
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return; }
        engine=new org.saha.ai.core.CommandEngine(new LocalStore(this),
            ReminderReceiver.actions(this),Clock.systemDefaultZone(),new AndroidActions(this));
        dispatcher=new AssistantDispatcher(this,engine);
        voice=new TextToSpeech(this,status->ttsReady=status==TextToSpeech.SUCCESS);
        if (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
            recognizer=SpeechRecognizer.createOnDeviceSpeechRecognizer(this);
            recognizer.setRecognitionListener(this);
        }
        wm=getSystemService(WindowManager.class);
        bubble=new TextView(this); bubble.setText("S"); bubble.setContentDescription("Saha AI: tap to speak, hold to stop");
        bubble.setGravity(Gravity.CENTER); bubble.setTextSize(24); bubble.setTextColor(0xffffffff);
        paint(false);
        int size=Math.round(56*getResources().getDisplayMetrics().density);
        WindowManager.LayoutParams params=new WindowManager.LayoutParams(size,size,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,PixelFormat.TRANSLUCENT);
        params.gravity=Gravity.TOP|Gravity.END; params.y=size*4;
        try { wm.addView(bubble,params); } catch (RuntimeException e) { bubble=null; stopSelf(); return; }
        bubble.setOnClickListener(v->toggle());
        bubble.setOnLongClickListener(v->{stopSelf(); return true;});
    }
    private void paint(boolean active){
        if(bubble==null)return;
        GradientDrawable bg=new GradientDrawable(); bg.setShape(GradientDrawable.OVAL);
        bg.setColor(active?0xff43bd87:0xff235b53);
        bubble.setBackground(bg);
        bubble.setText(active?"●":"S");
    }
    private void speak(String text) {
        if(ttsReady && voice!=null) voice.speak(text,TextToSpeech.QUEUE_FLUSH,null,"saha-"+System.nanoTime());
        else Toast.makeText(this,text,Toast.LENGTH_LONG).show();
    }
    private void finishListening(){listening=false;paint(false);}
    private void toggle(){
        if(recognizer==null){speak("On-device speech recognition is not available. Use the typed command screen.");return;}
        if(listening){recognizer.cancel();finishListening();return;}
        if(voice!=null)voice.stop();
        Intent intent=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true);
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1);
        listening=true;paint(true);
        try {recognizer.startListening(intent);} catch(RuntimeException e){finishListening();speak("Unable to listen.");}
    }
    @Override public int onStartCommand(Intent intent,int flags,int id){
        if(intent!=null && "STOP".equals(intent.getAction()))stopSelf();
        return START_NOT_STICKY;
    }
    @Override public void onResults(Bundle results){
        if(!listening)return;
        finishListening();
        ArrayList<String> phrases=results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if(dispatcher!=null)dispatcher.dispatch(phrases==null||phrases.isEmpty()?null:phrases.get(0),this::speak);
    }
    @Override public void onError(int error){if(listening){finishListening();speak("I didn't catch that. Try again.");}}
    @Override public void onReadyForSpeech(Bundle params){}
    @Override public void onBeginningOfSpeech(){}
    @Override public void onRmsChanged(float rmsdB){}
    @Override public void onBufferReceived(byte[] buffer){}
    @Override public void onEndOfSpeech(){}
    @Override public void onPartialResults(Bundle partialResults){}
    @Override public void onEvent(int eventType,Bundle params){}
    @Override public android.os.IBinder onBind(Intent intent){return null;}
    @Override public void onDestroy(){
        if(dispatcher!=null)dispatcher.close();
        if(recognizer!=null){recognizer.cancel();recognizer.destroy();}
        if(voice!=null){voice.stop();voice.shutdown();}
        if(wm!=null&&bubble!=null){try{wm.removeView(bubble);}catch(RuntimeException ignored){}}
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
}

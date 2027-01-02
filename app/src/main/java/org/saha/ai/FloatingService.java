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
import java.util.concurrent.*;
import org.saha.ai.core.LocalJobs;
import org.saha.ai.core.EndpointPolicy;
import org.saha.ai.core.LocalEngineCandidate;

public class FloatingService extends Service implements RecognitionListener {
    private WindowManager wm;
    private TextView bubble;
    private WindowManager.LayoutParams bubbleParams;
    private int bubbleSize;
    private SpeechRecognizer recognizer;
    private TextToSpeech voice;
    private boolean listening, ttsReady;
    private org.saha.ai.core.CommandEngine engine;
    private AssistantDispatcher dispatcher;
    private final ExecutorService localWorker=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private boolean generatingLocal,destroyed;
    private volatile boolean localCancelled;
    @Override public void onCreate() {
        super.onCreate();
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("saha_active","Saha assistant",NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop=PendingIntent.getService(this,99,new Intent(this,FloatingService.class).setAction("STOP"),
                PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder notification=new Notification.Builder(this,"saha_active")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentTitle("Saha AI")
                .setContentText("Tap the floating button to listen; microphone is not continuously listening.")
                .setOngoing(true).addAction(new Notification.Action.Builder(null,"Stop",stop).build());
        // Android 12+ otherwise may defer this important user-visible Stop control.
        if(Build.VERSION.SDK_INT>=31)notification.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        startForeground(10,notification.build());
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return; }
        engine=new org.saha.ai.core.CommandEngine(new LocalStore(this),
            ReminderReceiver.actions(this),Clock.systemDefaultZone(),new AndroidActions(this));
        dispatcher=new AssistantDispatcher(this,engine);
        voice=new TextToSpeech(this,status->new Handler(Looper.getMainLooper()).post(()->{
            if(status==TextToSpeech.SUCCESS&&voice!=null)
                ttsReady=VoiceSettings.selectOfflineVoice(voice,new VoiceSettings(this).locale());
        }));
        if (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
            recognizer=SpeechRecognizer.createOnDeviceSpeechRecognizer(this);
            recognizer.setRecognitionListener(this);
        }
        wm=getSystemService(WindowManager.class);
        bubble=new TextView(this); bubble.setText("S"); bubble.setContentDescription("Saha AI: tap to speak, hold to stop");
        bubble.setGravity(Gravity.CENTER); bubble.setTextSize(24); bubble.setTextColor(0xffffffff);
        paint(false);
        bubbleSize=Math.round(56*getResources().getDisplayMetrics().density);
        bubbleParams=new WindowManager.LayoutParams(bubbleSize,bubbleSize,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,PixelFormat.TRANSLUCENT);
        bubbleParams.setTitle("Saha AI floating assistant");
        bubbleParams.gravity=Gravity.TOP|Gravity.START;
        android.content.SharedPreferences placement=getSharedPreferences("saha_bubble",MODE_PRIVATE);
        bubbleParams.x=placement.getInt("x",windowWidth()-bubbleSize); bubbleParams.y=placement.getInt("y",bubbleSize*4);
        clampBubble();
        try { wm.addView(bubble,bubbleParams); } catch (RuntimeException e) { bubble=null; stopSelf(); return; }
        bubble.setOnClickListener(v->toggle());
        bubble.setOnLongClickListener(v->{stopSelf(); return true;});
        bubble.setContentDescription("Saha AI: tap to speak, drag to move, hold to stop");
        GestureDetector detector=new GestureDetector(this,new GestureDetector.SimpleOnGestureListener(){
            private int startX,startY;
            @Override public boolean onDown(android.view.MotionEvent e){startX=bubbleParams.x;startY=bubbleParams.y;return true;}
            @Override public boolean onSingleTapUp(android.view.MotionEvent e){return bubble.performClick();}
            @Override public void onLongPress(android.view.MotionEvent e){bubble.performLongClick();}
            @Override public boolean onScroll(android.view.MotionEvent first,android.view.MotionEvent current,float dx,float dy){
                if(first==null||bubble==null)return false;
                bubbleParams.x=startX+Math.round(current.getRawX()-first.getRawX());
                bubbleParams.y=startY+Math.round(current.getRawY()-first.getRawY());
                clampBubble();
                try{wm.updateViewLayout(bubble,bubbleParams);}catch(RuntimeException ignored){}
                return true;
            }
        });
        bubble.setOnTouchListener((v,e)->{
            boolean handled=detector.onTouchEvent(e);
            if(e.getActionMasked()==android.view.MotionEvent.ACTION_UP||e.getActionMasked()==android.view.MotionEvent.ACTION_CANCEL)
                placement.edit().putInt("x",bubbleParams.x).putInt("y",bubbleParams.y).apply();
            return handled||e.getActionMasked()==android.view.MotionEvent.ACTION_UP;
        });
    }
    private int windowWidth(){return getResources().getDisplayMetrics().widthPixels;}
    private int windowHeight(){return getResources().getDisplayMetrics().heightPixels;}
    private void clampBubble(){
        bubbleParams.x=Math.max(0,Math.min(bubbleParams.x,windowWidth()-bubbleSize));
        bubbleParams.y=Math.max(0,Math.min(bubbleParams.y,windowHeight()-bubbleSize));
    }
    @Override public void onConfigurationChanged(android.content.res.Configuration config){
        super.onConfigurationChanged(config);
        if(bubbleParams!=null&&bubble!=null){clampBubble();try{wm.updateViewLayout(bubble,bubbleParams);}catch(RuntimeException ignored){}}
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
        if(generatingLocal){localCancelled=true;LocalJobs.cancel(this);if(bubble!=null)bubble.setContentDescription("Stopping local AI");return;}
        if(recognizer==null){speak("On-device speech recognition is not available. Use the typed command screen.");return;}
        if(listening){recognizer.cancel();finishListening();return;}
        if(voice!=null)voice.stop();
        Intent intent=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE,new VoiceSettings(this).locale().toLanguageTag());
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
        String heard=phrases==null||phrases.isEmpty()?null:phrases.get(0);
        String command=heard==null?null:org.saha.ai.core.DirectCommand.normalize(org.saha.ai.core.CommandEngine.stripGreeting(heard));
        if(EndpointPolicy.requestsLocal(command)){
            String question=EndpointPolicy.explicitLocalQuestion(command);
            if(question==null){speak("Say ask local, followed by a question.");return;}
            askLocal(question);return;
        }
        if(dispatcher!=null)dispatcher.dispatch(heard,this::speak);
    }
    private void askLocal(String question){
        LocalEngineCandidate candidate=new LocalEnginePreferences(this).selected();
        if(candidate==LocalEngineCandidate.MLC_LLM){speak("MLC LLM is not connected. No online provider was contacted.");return;}
        boolean liteRt=candidate==LocalEngineCandidate.LITERT_LM;
        if(!(liteRt?LiteRtTrialRuntime.available():LlamaTrialNative.available())){
            speak("The selected local runtime is unavailable. No online provider was contacted.");return;
        }
        java.io.File directory=new java.io.File(getNoBackupFilesDir(),liteRt?"litert-model-trial":"llama-model-trial");
        java.io.File model=new java.io.File(directory,liteRt?"chosen-model.litertlm":"chosen-model.gguf");
        if(!model.isFile()){speak("Import a compatible model in Saha Connections. No model was downloaded.");return;}
        if(LocalJobs.busy()){speak("Another local task is in progress.");return;}
        localCancelled=false;generatingLocal=true;
        paint(true);bubble.setText("…");bubble.setContentDescription("Local AI generating. Tap to stop.");
        Future<?> job=LocalJobs.submit(localWorker,this,()->{
            String answer;try{
                if(localCancelled)throw new IllegalStateException("Cancelled");
                answer=LocalInference.run(this,liteRt,directory,model,question);
            }catch(LocalInference.MemoryRefusal refusal){answer=refusal.getMessage();}
            catch(Exception|LinkageError e){answer="Local AI could not answer. Check the imported model and available memory.";}
            final String result=answer;
            main.post(()->{
                if(destroyed)return;
                generatingLocal=false;paint(false);
                bubble.setContentDescription("Saha AI: tap to speak, drag to move, hold to stop");
                if(!localCancelled)speak(result);
            });
        },()->{localCancelled=true;if(liteRt)LiteRtTrialRuntime.cancel();else LlamaTrialNative.cancel();});
        if(job==null){generatingLocal=false;paint(false);bubble.setContentDescription("Saha AI: tap to speak, drag to move, hold to stop");speak("Another local task is in progress.");}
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
        destroyed=true;localCancelled=true;LocalJobs.cancel(this);localWorker.shutdown();
        if(dispatcher!=null)dispatcher.close();
        if(recognizer!=null){recognizer.cancel();recognizer.destroy();}
        if(voice!=null){voice.stop();voice.shutdown();}
        if(wm!=null&&bubble!=null){try{wm.removeView(bubble);}catch(RuntimeException ignored){}}
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
}

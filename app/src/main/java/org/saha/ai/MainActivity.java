package org.saha.ai;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.time.Clock;
import org.saha.ai.core.CommandEngine;
import org.saha.ai.core.LocalEngineCandidate;
import org.saha.ai.core.LocalModelImport;
import org.saha.ai.core.ModelDownload;
import org.saha.ai.core.LocalModelProfile;
import org.saha.ai.core.EngineBenchmark;
import org.saha.ai.core.LocalJobs;
import org.saha.ai.core.EndpointPolicy;
import org.saha.ai.core.ReminderInput;
import org.saha.ai.core.CapabilityStatus;
import java.util.concurrent.atomic.AtomicBoolean;
import java.io.File;
import java.io.InputStream;
import java.util.concurrent.*;

public class MainActivity extends Activity {
    private CommandEngine engine;
    private AppUpdater updater;
    private AssistantDispatcher dispatcher;
    private ChatArchive chats;
    private String currentChat;
    private TextView connectionStatus,chatTitle,workspaceSummary,composerResult;
    private LinearLayout chatMessages;
    private ScrollView historyScroll;
    private EditText composerInput;
    private TextView composerVoiceStatus;
    private android.speech.SpeechRecognizer composerRecognizer;
    private final Handler composerVoiceHandler=new Handler(Looper.getMainLooper());
    private CheckBox historyConsent,localHistoryConsent,localMemoryConsent;
    private boolean chatBusy;
    private volatile boolean localChatCancelled;
    private Boolean localChatLiteRt;
    private boolean darkTheme;
    private int INK,MUTED,ACCENT,BG,PANEL,SUBTLE,EDGE,USER_BUBBLE,PRIMARY_TEXT;
    private boolean themeSwitchPending;
    private record ThemeDraft(String input,String result){}
    private void configurePalette(){
        darkTheme=getSharedPreferences("saha_ui",MODE_PRIVATE).getBoolean("dark",false);
        INK=darkTheme?0xfff0f5f4:0xff182b24; MUTED=darkTheme?0xff9eafb5:0xff526a60;
        ACCENT=darkTheme?0xff9ce6c8:0xff176d52; BG=darkTheme?0xff0c1115:0xfff7faf8;
        PANEL=darkTheme?0xff131b21:0xffffffff; SUBTLE=darkTheme?0xff19232b:0xffedf3ef;
        EDGE=darkTheme?0xff2b3942:0xffdce6e1; USER_BUBBLE=darkTheme?0xff224136:0xffe0f0e5;
        PRIMARY_TEXT=darkTheme?0xff0c2f26:0xffffffff;
    }
    private void switchTheme(){
        if(chatBusy||composerRecognizer!=null||backupBusy||activeLan!=null||(localTask!=null&&!localTask.isDone())||dispatcher.isBusy()||updater.isBusy()){
            Toast.makeText(this,"Wait for the current operation before switching theme.",Toast.LENGTH_SHORT).show();return;
        }
        if(!getSharedPreferences("saha_ui",MODE_PRIVATE).edit().putBoolean("dark",!darkTheme).commit()){
            Toast.makeText(this,"Could not save theme preference.",Toast.LENGTH_SHORT).show();return;
        }
        themeSwitchPending=true;recreate();
    }
    @Override public Object onRetainNonConfigurationInstance(){
        if(!themeSwitchPending||composerInput==null||composerResult==null)return null;
        return new ThemeDraft(composerInput.getText().toString(),composerResult.getText().toString());
    }
    private final ExecutorService localTrialWorker=Executors.newSingleThreadExecutor();
    private Future<?> localTask;
    private static final int PICK_GGUF=402,PICK_LITERT=403,EXPORT_MEMORY=404,IMPORT_MEMORY=405,EXPORT_PAIRED=406,IMPORT_PAIRED=407;
    private final ExecutorService backupWorker=Executors.newSingleThreadExecutor();
    private boolean backupBusy;
    private PeerLanSession activeLan;
    private AtomicBoolean activeLanAbort;
    private File modelDirectory(boolean liteRt){return new File(getNoBackupFilesDir(),liteRt?"litert-model-trial":"llama-model-trial");}
    private File importedModel(boolean liteRt){return new File(modelDirectory(liteRt),liteRt?"chosen-model.litertlm":"chosen-model.gguf");}
    private boolean trialAvailable(boolean liteRt){return liteRt?LiteRtTrialRuntime.available():LlamaTrialNative.available();}
    private void cancelTrial(boolean liteRt){LocalJobs.cancel(this);}
    private void cancelNative(boolean liteRt){if(liteRt)LiteRtTrialRuntime.cancel();else LlamaTrialNative.cancel();}
    @Override public void onCreate(Bundle state) {
        configurePalette();setTheme(darkTheme?R.style.AppThemeDark:R.style.AppTheme);
        super.onCreate(state);
        ReminderReceiver.ensureChannel(this);
        engine = new CommandEngine(new LocalStore(this),
                ReminderReceiver.actions(this), Clock.systemDefaultZone(),new AndroidActions(this));
        dispatcher=new AssistantDispatcher(this,engine);
        chats=new ChatArchive(this);currentChat=chats.current();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(16);
        root.setPadding(padding,padding,padding,padding);
        root.setOnApplyWindowInsetsListener((v,insets)->{
            if(Build.VERSION.SDK_INT>=30){
                android.graphics.Insets sys=insets.getInsets(WindowInsets.Type.systemBars());
                v.setPadding(padding+sys.left,padding+sys.top,padding+sys.right,padding+sys.bottom);
            }
            return insets;
        });
        root.setBackgroundColor(BG);
        ScrollView scroll = new ScrollView(this);
        LinearLayout header=new LinearLayout(this);header.setOrientation(LinearLayout.HORIZONTAL);header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text("Saha AI",30,INK); title.setTypeface(null,android.graphics.Typeface.BOLD);
        header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        Button themeButton=new Button(this);themeButton.setText(darkTheme?"Switch to light theme":"Switch to dark theme");styleButton(themeButton,false);themeButton.setOnClickListener(v->switchTheme());header.addView(themeButton,new LinearLayout.LayoutParams(-2,-2));
        root.addView(header);
        root.addView(text("Your private assistant workspace",14,MUTED));
        LinearLayout workspace=card(root);
        connectionStatus=text("",14,MUTED);workspace.addView(connectionStatus);
        workspaceSummary=text("",14,INK);workspace.addView(workspaceSummary);
        refreshConnectionStatus();refreshSummary();
        Button modelQuick=new Button(this);modelQuick.setText("Local model setup");styleButton(modelQuick,false);
        modelQuick.setOnClickListener(v->localModelSetupDialog());workspace.addView(modelQuick);
        LinearLayout nav=new LinearLayout(this);nav.setOrientation(LinearLayout.HORIZONTAL);
        navButton(nav,"Recent chats",this::recentChats);navButton(nav,"New chat",this::newChat);workspace.addView(nav);
        LinearLayout tools=new LinearLayout(this);tools.setOrientation(LinearLayout.HORIZONTAL);
        navButton(tools,"Memories",this::memoriesDialog);navButton(tools,"Plugins",this::pluginsDialog);
        navButton(tools,"Connections",this::connectionsOverview);workspace.addView(tools);
        LinearLayout actionNav=new LinearLayout(this);actionNav.setOrientation(LinearLayout.HORIZONTAL);
        navButton(actionNav,"Installed apps",this::appsDialog);
        navButton(actionNav,"Device actions",this::actionsDialog);workspace.addView(actionNav);
        LinearLayout conversation=card(root);
        chatTitle=text("",20,INK);chatTitle.setTypeface(null,android.graphics.Typeface.BOLD);conversation.addView(chatTitle);
        chatMessages=new LinearLayout(this);chatMessages.setOrientation(LinearLayout.VERTICAL);
        historyScroll=new ScrollView(this);
        historyScroll.setBackground(shape(SUBTLE,EDGE,14));
        historyScroll.addView(chatMessages);
        conversation.addView(historyScroll,new LinearLayout.LayoutParams(-1,dp(210)));
        refreshChat();
        EditText command=new EditText(this);composerInput=command;command.setHint("Type a question or command…");
        command.setMaxLines(4);command.setTextColor(INK);command.setHintTextColor(MUTED);command.setPadding(dp(12),dp(10),dp(12),dp(10));
        command.setBackground(shape(PANEL,EDGE,12));
        LinearLayout.LayoutParams inputParams=new LinearLayout.LayoutParams(-1,-2);inputParams.topMargin=dp(10);conversation.addView(command,inputParams);
        LinearLayout microphone=new LinearLayout(this);microphone.setOrientation(LinearLayout.HORIZONTAL);
        navButton(microphone,"Dictate to draft",this::startComposerDictation);
        navButton(microphone,"Cancel dictation",()->cancelComposerDictation(true));
        conversation.addView(microphone);
        composerVoiceStatus=text("Voice input fills the editable draft only; review before running or asking AI.",12,MUTED);
        conversation.addView(composerVoiceStatus);
        TextView result=text("",15,INK);composerResult=result;result.setTextIsSelectable(true);result.setBackground(shape(SUBTLE,EDGE,10));
        CheckBox shareHistory=new CheckBox(this);historyConsent=shareHistory;shareHistory.setText("Include recent AI turns in this request");shareHistory.setChecked(false);
        conversation.addView(shareHistory);
        CheckBox localHistory=new CheckBox(this);localHistoryConsent=localHistory;localHistory.setText("Include recent local AI turns (local only)");localHistory.setChecked(false);conversation.addView(localHistory);
        CheckBox localMemory=new CheckBox(this);localMemoryConsent=localMemory;localMemory.setText("Include recent notes and shopping (local only)");localMemory.setChecked(false);conversation.addView(localMemory);
        LinearLayout composer=new LinearLayout(this);composer.setOrientation(LinearLayout.HORIZONTAL);
        navButton(composer,"Run typed command",()-> {
            cancelComposerDictation(false);
            String raw=command.getText().toString();
            String stripped=org.saha.ai.core.DirectCommand.normalize(CommandEngine.stripGreeting(raw));
            if(EndpointPolicy.requestsLocal(stripped)){
                String question=EndpointPolicy.explicitLocalQuestion(stripped);
                if(question==null){shareHistory.setChecked(false);clearLocalContextConsent();result.setText("Enter a question after ask local.");return;}
                command.setText(question);askLocalQuestion(command,result,shareHistory);return;
            }
            shareHistory.setChecked(false);clearLocalContextConsent();
            result.setText("Working…");
            dispatcher.dispatch(raw,answer->{result.setText(answer);refreshSummary();});
        });
        navButton(composer,"Ask AI",()->askQuestion(command,result,shareHistory));
        conversation.addView(composer);
        LinearLayout localControls=new LinearLayout(this);localControls.setOrientation(LinearLayout.HORIZONTAL);
        navButton(localControls,"Ask local",()->askLocalQuestion(command,result,shareHistory));
        navButton(localControls,"Stop local AI",()->{
            if(localChatLiteRt!=null){localChatCancelled=true;cancelTrial(localChatLiteRt);result.setText("Stopping local generation…");}
        });
        conversation.addView(localControls);
        button(conversation,"Stop online AI request",()->{
            if(dispatcher.cancelPending()){
                if(localChatLiteRt==null)chatBusy=false;
                result.setText("Online AI request stopped locally. An already transmitted request may still be processed by the provider. No late reply is saved.");
                if(historyConsent!=null)historyConsent.setChecked(false);clearLocalContextConsent();
            }else result.setText("No online AI request is running.");
        });
        conversation.addView(result);
        conversation.addView(text("Ask AI uses your configured provider; its history checkbox includes HTTPS turns only. Ask local stays on-device; the local-only boxes add a bounded set of recent local turns and saved notes/list for one question. No model output executes device actions.",12,MUTED));
        LinearLayout voiceCard=card(root);
        TextView deviceTitle=text("Floating assistant",20,INK);deviceTitle.setTypeface(null,android.graphics.Typeface.BOLD);voiceCard.addView(deviceTitle);
        voiceCard.addView(text("Tap the floating button to speak. Permissions stay under your control.",13,MUTED));
        LinearLayout advanced=card(root);
        advanced.setVisibility(View.GONE);
        button(voiceCard,"Permission status",this::permissionStatusDialog);
        button(voiceCard,"Settings & permissions",()->{
            boolean show=advanced.getVisibility()!=View.VISIBLE;
            advanced.setVisibility(show?View.VISIBLE:View.GONE);
            if(show)advanced.post(()->{if(root.getParent() instanceof ScrollView outer)outer.smoothScrollTo(0,advanced.getTop());});
        });
        button(advanced,"Hide settings",()->advanced.setVisibility(View.GONE));
        button(advanced,"1. Allow floating button",() -> startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:"+getPackageName()))));
        button(advanced,"2. Allow voice & notifications",() -> {
            if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS}, 10);
            else requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 10);
        });
        button(advanced,"3. Enable exact reminders",() -> {
            if (Build.VERSION.SDK_INT >= 31) startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:"+getPackageName())));
            else Toast.makeText(this,"Exact alarms supported",Toast.LENGTH_SHORT).show();
        });
        button(voiceCard,"Start floating assistant",() -> {
            if (!Settings.canDrawOverlays(this) || checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED) {
                Toast.makeText(this,"Allow floating button and microphone first",Toast.LENGTH_LONG).show(); return;
            }
            startForegroundService(new Intent(this,FloatingService.class));
        });
        button(voiceCard,"Stop floating assistant",() -> stopService(new Intent(this,FloatingService.class)));
        button(advanced,"View local notes and shopping list",()-> {
            LocalStore store=new LocalStore(this);
            String notes=String.join("\n",store.read("notes")), shopping=String.join("\n",store.read("shopping"));
            TextView details=new TextView(this);details.setText("Notes:\n"+notes+"\n\nShopping:\n"+shopping);
            ScrollView list=new ScrollView(this);list.addView(details);
            new AlertDialog.Builder(this).setTitle("Local data").setView(list).setPositiveButton("Close",null).show();
        });
        button(advanced,"Clear notes and shopping list",()->new AlertDialog.Builder(this)
            .setTitle("Clear local notes and shopping list?")
            .setMessage("This deletes saved notes and shopping items on this phone. Reminders are not changed.")
            .setPositiveButton("Clear",(d,w)->{
                boolean removed=new LocalStore(this).clearNotesAndShopping();
                Toast.makeText(this,removed?"Local notes and shopping list cleared.":"Could not clear saved data.",Toast.LENGTH_SHORT).show();refreshSummary();
            }).setNegativeButton("Cancel",null).show());
        button(advanced,"Command examples",()->{
            TextView help=new TextView(this);
            help.setText("Notes and lists\n• note buy milk 1 litre\n• shopping carrots 1 kg\n• read notes\n• shopping list\n\nReminders and Clock\n• remind me tomorrow at 16:20 and 16:25 to meeting\n• cancel reminder tomorrow at 16:20\n• read reminders\n• alarm at 7:30 am wake up\n• show alarms\n• timer 5 minutes for tea\n• show timers\n\nKannada examples\n• ನೋಟ್ ಮಾಡು ಹಾಲು\n• ರಿಮೈಂಡರ್ ಹಾಕು ನಾಳೆ ೧೬:೨೦ಕ್ಕೆ ಮೀಟಿಂಗ್\n\nNative app handoffs\n• calendar event tomorrow 09:00 to 09:30 lecture\n• draft WhatsApp hello\n• read WhatsApp (optional notification access only)\n• Hi Saha, open Calendar\n• open app Settings\n• open Zoom (create meeting in Zoom)\n• draft Zoom link <participant join link>\n\nAI\n• ask AI explain this (configured HTTPS provider)\n• ask local explain this (imported model; stays offline)\n\nAndroid battery saving may delay reminders. Clock, calendar and WhatsApp handoffs must be checked in the destination app.");
            help.setPadding(24,12,24,12);
            ScrollView list=new ScrollView(this);list.addView(help);
            new AlertDialog.Builder(this).setTitle("Saha command examples").setView(list).setPositiveButton("Close",null).show();
        });
        button(advanced,"Voice language",this::voiceDialog);
        button(advanced,"WhatsApp notification access",this::notificationAccessDialog);
        button(advanced,"Local AI engine options (evaluation)",this::localEngineDialog);
        button(advanced,"Choose model profile (RAM)",this::modelProfileDialog);
        button(advanced,"llama.cpp model trial",()->localTrialDialog(false));
        button(advanced,"LiteRT-LM model trial",()->localTrialDialog(true));
        button(advanced,"Compare local engine quality",this::benchmarkChoice);
        button(advanced,"AI connection settings (HTTPS)",this::connectionDialog);
        updater=new AppUpdater(this);
        if(updater.available())button(voiceCard,"Check for updates",()->updater.check(true));
        LinearLayout sectionNav=new LinearLayout(this);sectionNav.setOrientation(LinearLayout.HORIZONTAL);
        navButton(sectionNav,"Dashboard",()->scroll.smoothScrollTo(0,workspace.getTop()));
        navButton(sectionNav,"Chat",()->scroll.smoothScrollTo(0,conversation.getTop()));
        navButton(sectionNav,"Assistant controls",()->scroll.smoothScrollTo(0,voiceCard.getTop()));
        root.addView(sectionNav,2);
        scroll.setFillViewport(true);root.setFocusableInTouchMode(true);scroll.addView(root);setContentView(scroll);root.requestFocus();
        Object prior=getLastNonConfigurationInstance();
        if(prior instanceof ThemeDraft draft){command.setText(draft.input());result.setText(draft.result());}
        updater.check(false);
    }
    private void voiceDraftStatus(String value){if(composerVoiceStatus!=null)composerVoiceStatus.setText(value);}
    private void closeComposerRecognizer(){
        android.speech.SpeechRecognizer old=composerRecognizer;composerRecognizer=null;
        composerVoiceHandler.removeCallbacksAndMessages(null);
        if(old!=null){
            try{old.cancel();}catch(RuntimeException ignored){}
            try{old.destroy();}catch(RuntimeException ignored){}
        }
    }
    private void cancelComposerDictation(boolean show){
        boolean active=composerRecognizer!=null;closeComposerRecognizer();
        if(show)voiceDraftStatus(active?"Dictation cancelled. Your draft is unchanged.":"No voice input is listening.");
        else if(active)voiceDraftStatus("Dictation stopped when leaving this screen. Your draft is unchanged.");
    }
    private void startComposerDictation(){
        if(composerRecognizer!=null){voiceDraftStatus("Already listening. Tap Cancel dictation to stop.");return;}
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            voiceDraftStatus("Microphone permission is off. Allow voice in Settings & permissions if you want to dictate.");return;
        }
        if(Build.VERSION.SDK_INT<31){voiceDraftStatus("On-device speech recognition is unavailable. Type instead.");return;}
        try{
            if(!android.speech.SpeechRecognizer.isOnDeviceRecognitionAvailable(this)){
                voiceDraftStatus("On-device speech recognition is unavailable. Type instead.");return;
            }
            android.speech.SpeechRecognizer current=android.speech.SpeechRecognizer.createOnDeviceSpeechRecognizer(this);
            composerRecognizer=current;
            current.setRecognitionListener(new android.speech.RecognitionListener(){
                @Override public void onResults(Bundle results){
                    if(composerRecognizer!=current)return;
                    java.util.ArrayList<String> phrases=results==null?null:results.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                    closeComposerRecognizer();
                    try{
                        String heard=phrases==null||phrases.isEmpty()?null:phrases.get(0);
                        String merged=org.saha.ai.core.VoiceDraft.append(composerInput.getText().toString(),heard);
                        composerInput.setText(merged);composerInput.setSelection(merged.length());
                        voiceDraftStatus("Voice added to draft. Review it, then choose Run typed command, Ask AI or Ask local.");
                    }catch(IllegalArgumentException e){voiceDraftStatus("No usable speech or draft is too long. Your draft is unchanged.");}
                }
                @Override public void onError(int error){
                    if(composerRecognizer!=current)return;
                    closeComposerRecognizer();voiceDraftStatus("On-device dictation could not finish. Your draft is unchanged.");
                }
                @Override public void onReadyForSpeech(Bundle p){}
                @Override public void onBeginningOfSpeech(){}
                @Override public void onRmsChanged(float d){}
                @Override public void onBufferReceived(byte[] b){}
                @Override public void onEndOfSpeech(){}
                @Override public void onPartialResults(Bundle b){}
                @Override public void onEvent(int code,Bundle b){}
            });
            Intent speech=new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            speech.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            speech.putExtra(android.speech.RecognizerIntent.EXTRA_PREFER_OFFLINE,true);
            speech.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE,new VoiceSettings(this).locale().toLanguageTag());
            speech.putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS,1);
            voiceDraftStatus("Listening on-device. Tap Cancel dictation to stop.");
            current.startListening(speech);
            composerVoiceHandler.postDelayed(()->{
                if(composerRecognizer==current){closeComposerRecognizer();voiceDraftStatus("Dictation timed out. Your draft is unchanged.");}
            },30000);
        }catch(RuntimeException e){closeComposerRecognizer();voiceDraftStatus("On-device dictation unavailable. Your draft is unchanged.");}
    }
    private int dp(int size){return Math.round(size*getResources().getDisplayMetrics().density);}
    private TextView text(String label,int size,int color){
        TextView view=new TextView(this);view.setText(label);view.setTextSize(size);view.setTextColor(color);
        view.setPadding(dp(8),dp(6),dp(8),dp(6));return view;
    }
    private android.graphics.drawable.GradientDrawable shape(int fill,int stroke,int radius){
        android.graphics.drawable.GradientDrawable drawable=new android.graphics.drawable.GradientDrawable();
        drawable.setColor(fill);drawable.setCornerRadius(dp(radius));drawable.setStroke(dp(1),stroke);return drawable;
    }
    private LinearLayout card(LinearLayout parent){
        LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);card.setPadding(dp(10),dp(8),dp(10),dp(8));
        card.setBackground(shape(PANEL,EDGE,18));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(8);lp.bottomMargin=dp(4);parent.addView(card,lp);return card;
    }
    private void styleButton(Button b,boolean primary){
        b.setAllCaps(false);b.setMinHeight(dp(48));b.setTextSize(13);b.setTextColor(primary?PRIMARY_TEXT:INK);
        int fill=primary?ACCENT:SUBTLE;
        b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x22608475),
            shape(fill,primary?ACCENT:EDGE,12),null));
        b.setPadding(dp(6),dp(8),dp(6),dp(8));
    }
    private void navButton(LinearLayout row,String label,Runnable action){
        Button b=new Button(this);b.setText(label);styleButton(b,label.equals("Ask AI")||label.equals("Ask local"));
        b.setOnClickListener(v->action.run());LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(0,-2,1);
        params.setMargins(dp(3),dp(3),dp(3),dp(3));row.addView(b,params);
    }
    private void refreshSummary(){
        if(workspaceSummary==null)return;
        LocalStore memory=new LocalStore(this);
        int notes=memory.read("notes").size(),shopping=memory.read("shopping").size(),reminders=new ReminderStore(this).all().size();
        workspaceSummary.setText("Workspace  •  "+notes+" notes  ·  "+shopping+" shopping  ·  "+reminders+" reminders  ·  "+chats.sessions().size()+" chats");
    }
    private void clearComposer(){
        if(composerInput!=null)composerInput.setText("");if(composerResult!=null)composerResult.setText("");
        if(historyConsent!=null)historyConsent.setChecked(false);
        clearLocalContextConsent();
    }
    private void clearLocalContextConsent(){if(localHistoryConsent!=null)localHistoryConsent.setChecked(false);if(localMemoryConsent!=null)localMemoryConsent.setChecked(false);}
    private void bubble(String heading,String value,boolean fromUser){
        LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.VERTICAL);
        row.setBackground(shape(fromUser?USER_BUBBLE:PANEL,EDGE,14));
        row.setPadding(dp(10),dp(6),dp(10),dp(6));
        TextView name=text(heading,12,MUTED);name.setTypeface(null,android.graphics.Typeface.BOLD);row.addView(name);
        TextView content=text(value,15,INK);content.setTextIsSelectable(true);row.addView(content);
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);
        params.setMargins(dp(fromUser?32:8),dp(5),dp(fromUser?8:32),dp(5));chatMessages.addView(row,params);
    }
    private void refreshConnectionStatus(){
        if(connectionStatus==null)return;
        ConnectionSettings c=new ConnectionSettings(this);
        LocalEngineCandidate selected=new LocalEnginePreferences(this).selected();
        String local=selected==LocalEngineCandidate.MLC_LLM?"MLC evaluation only":selected.displayLabel()+" • "+localModelStatus(selected==LocalEngineCandidate.LITERT_LM);
        connectionStatus.setText((c.isEnabled()?"AI • "+c.model()+" • "+c.status():"Offline tools ready • AI provider not connected")+"\nLocal AI: "+local);
    }
    private void refreshChat(){
        if(chatMessages==null)return;
        ChatArchive.Session session=chats.session(currentChat);
        chatTitle.setText(session.title());chatMessages.removeAllViews();
        if(session.turns().isEmpty())bubble("Saha","Start a conversation, run a device command, or ask a configured AI.",false);
        else for(ChatArchive.Turn turn:session.turns()){
            bubble("You",turn.question(),true);bubble("Saha • "+turn.source(),turn.answer(),false);
        }
        historyScroll.post(()->historyScroll.scrollTo(0,chatMessages.getHeight()));
        refreshSummary();
    }
    private void newChat(){
        cancelComposerDictation(false);
        if(chatBusy){Toast.makeText(this,"Wait for the current AI question.",Toast.LENGTH_SHORT).show();return;}
        String id=chats.newChat();if(!id.isEmpty()){currentChat=id;clearComposer();refreshChat();}
    }
    private void askQuestion(EditText input,TextView result,CheckBox shareHistory){
        cancelComposerDictation(false);
        clearLocalContextConsent();
        if(chatBusy){result.setText("An AI question is already in progress.");return;}
        String question=input.getText().toString().trim();
        if(question.isEmpty()||question.length()>2000){result.setText("Enter a question of up to 2,000 characters.");return;}
        ConnectionSettings c=new ConnectionSettings(this);
        if(!c.isEnabled()){result.setText("AI is not connected. Use Connections to set a provider. Offline commands still work.");return;}
        String id=currentChat;chatBusy=true;result.setText("Waiting for AI…");
        boolean approved=shareHistory.isChecked();shareHistory.setChecked(false);
        var past=org.saha.ai.core.LocalPromptContext.httpsOnly(chats.session(id).turns().stream().map(t->new org.saha.ai.core.LocalPromptContext.Turn(t.question(),t.answer(),t.source())).toList());
        dispatcher.askQuestion(question,past,approved,response->{
            chatBusy=false;result.setText(response);refreshConnectionStatus();
            if(!chats.append(id,question,response,"HTTPS"))result.append("\nChat history could not be saved.");
            else if(id.equals(currentChat)){input.setText("");refreshChat();}
        });
    }
    private void askLocalQuestion(EditText input,TextView result,CheckBox shareHistory){
        cancelComposerDictation(false);
        shareHistory.setChecked(false);
        boolean useLocalHistory=localHistoryConsent!=null&&localHistoryConsent.isChecked(),useLocalMemory=localMemoryConsent!=null&&localMemoryConsent.isChecked();
        clearLocalContextConsent();
        if(chatBusy||LocalJobs.busy()){result.setText("An AI or local model task is already in progress.");return;}
        LocalEngineCandidate candidate=new LocalEnginePreferences(this).selected();
        if(candidate==LocalEngineCandidate.MLC_LLM){result.setText("MLC LLM is an evaluation option; no compatible runtime is connected.");return;}
        boolean liteRt=candidate==LocalEngineCandidate.LITERT_LM;
        if(!trialAvailable(liteRt)){result.setText(candidate.displayLabel()+" runtime is not available in this APK. No remote provider was contacted.");return;}
        if(!importedModel(liteRt).isFile()){
            result.setText("Choose a compatible local model before running local AI. No model was downloaded or sent.");
            if(liteRt)localTrialDialog(true);else localModelSetupDialog();return;
        }
        String question=input.getText().toString().trim();
        if(question.isEmpty()||question.length()>2000){result.setText("Enter a question of up to 2,000 characters.");return;}
        String id=currentChat;
        LocalStore memory=new LocalStore(this);
        var context=org.saha.ai.core.LocalPromptContext.build(question,useLocalHistory?chats.session(id).turns().stream().map(t->new org.saha.ai.core.LocalPromptContext.Turn(t.question(),t.answer(),t.source())).toList():java.util.List.of(),
            useLocalMemory?memory.read("notes"):java.util.List.of(),useLocalMemory?memory.read("shopping"):java.util.List.of(),useLocalHistory,useLocalMemory);
        String contextStatus=(useLocalHistory||useLocalMemory)?"\nLocal context: "+context.historyTurns()+" turns, "+context.notes()+" notes, "+context.shopping()+" shopping items; "+context.omitted()+" omitted by limits.":"";
        chatBusy=true;localChatCancelled=false;localChatLiteRt=liteRt;
        result.setText("Generating on this device with "+candidate.displayLabel()+"…"+contextStatus);
        localTask=LocalJobs.submit(localTrialWorker,this,()->{
            String output;boolean answered=false;
            try{
                if(localChatCancelled)throw new IllegalStateException("Cancelled");
                output=LocalInference.run(this,liteRt,modelDirectory(liteRt),importedModel(liteRt),context.prompt());
                answered=true;
            }catch(LocalInference.MemoryRefusal refusal){output=refusal.getMessage();}
            catch(Exception|LinkageError ex){output="Local AI failed. Check the model, available memory and runtime. No remote provider was contacted.";}
            String reply=output;boolean success=answered;
            runOnUiThread(()->{
                if(isDestroyed())return;
                chatBusy=false;localChatLiteRt=null;
                if(localChatCancelled){result.setText("Local generation stopped. No remote provider was contacted.");return;}
                result.setText(reply+contextStatus);
                if(success){
                    if(!chats.append(id,question,reply,"Local"))result.append("\nChat history could not be saved.");
                    else if(id.equals(currentChat)){input.setText("");refreshChat();}
                }
            });
        },()->{localChatCancelled=true;cancelNative(liteRt);});
        if(localTask==null){chatBusy=false;localChatLiteRt=null;result.setText("Another local task is in progress.");}
    }
    private String[] chatLabels(java.util.List<ChatArchive.Session> sessions){
        return sessions.stream().map(s->s.title()+" • "+s.turns().size()+" replies\n"+java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT,java.text.DateFormat.SHORT).format(new java.util.Date(s.updated()))).toArray(String[]::new);
    }
    private void openSavedChat(ChatArchive.Session session){
        if(chatBusy)return;
        if(chats.select(session.id())){currentChat=session.id();clearComposer();refreshChat();}
        else Toast.makeText(this,"This conversation is no longer available.",Toast.LENGTH_SHORT).show();
    }
    private void recentChats(){
        cancelComposerDictation(false);
        if(chatBusy){Toast.makeText(this,"Wait for the current AI question.",Toast.LENGTH_SHORT).show();return;}
        var sessions=chats.sessions();
        if(sessions.isEmpty()){new AlertDialog.Builder(this).setTitle("Recent chats").setMessage("No saved AI chats yet.").setPositiveButton("Close",null).show();return;}
        new AlertDialog.Builder(this).setTitle("Recent chats").setItems(chatLabels(sessions),(d,w)->openSavedChat(sessions.get(w)))
            .setPositiveButton("Search chats",(d,w)->searchChatDialog())
            .setNeutralButton("Manage history",(d,w)->manageChatHistory())
            .setNegativeButton("Close",null).show();
    }
    private void searchChatDialog(){
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(16),dp(8),dp(16),dp(8));
        panel.addView(text("Search titles and saved AI questions/answers on this device only. Nothing is sent to a provider.",14,INK));
        EditText query=new EditText(this);query.setSingleLine(true);query.setHint("Search private chats");panel.addView(query);
        AlertDialog form=new AlertDialog.Builder(this).setTitle("Search local chat history").setView(panel)
            .setPositiveButton("Search",null).setNegativeButton("Cancel",null).create();
        form.setOnShowListener(d->form.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String q=query.getText().toString();
            if(!org.saha.ai.core.ChatSearch.validQuery(q)){query.setError("Enter 1–120 characters");return;}
            var matches=chats.search(q);form.dismiss();
            AlertDialog.Builder results=new AlertDialog.Builder(this).setTitle("Chat search • "+matches.size()+" matches")
                .setPositiveButton("Search again",(a,b)->searchChatDialog()).setNegativeButton("Close",null);
            if(matches.isEmpty())results.setMessage("No saved conversation matched all search terms.");
            else results.setItems(chatLabels(matches),(a,b)->openSavedChat(matches.get(b)));
            results.show();
        }));form.show();
    }
    private void manageChatHistory(){
        new AlertDialog.Builder(this).setTitle("Manage local chat history")
            .setItems(new String[]{"Rename current chat","Delete current chat","Delete all chats"},(a,b)->{
                if(b==0){renameChatDialog();return;}
                new AlertDialog.Builder(this).setTitle(b==1?"Delete current chat?":"Delete all AI chats?")
                    .setMessage("This removes the selected local conversation data. Notes, lists and reminders are not affected.")
                    .setPositiveButton("Delete",(x,y)->{boolean ok=b==1?chats.delete(currentChat):chats.clear();if(ok)newChat();else Toast.makeText(this,"Could not delete chat history.",Toast.LENGTH_SHORT).show();})
                    .setNegativeButton("Cancel",null).show();
            }).setNegativeButton("Close",null).show();
    }
    private void renameChatDialog(){
        final String id=currentChat;
        var session=chats.session(id);
        if(session.turns().isEmpty()){Toast.makeText(this,"Save an AI reply before naming the chat.",Toast.LENGTH_SHORT).show();return;}
        EditText title=new EditText(this);title.setSingleLine(true);title.setText(session.title());
        AlertDialog form=new AlertDialog.Builder(this).setTitle("Rename saved conversation").setView(title)
            .setPositiveButton("Save title",null).setNegativeButton("Cancel",null).create();
        form.setOnShowListener(d->form.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String name;try{name=org.saha.ai.core.ChatSearch.validateTitle(title.getText().toString());}
            catch(IllegalArgumentException ex){title.setError(ex.getMessage());return;}
            if(chatBusy||!chats.rename(id,name)){title.setError("Could not rename this chat");return;}
            form.dismiss();refreshChat();
        }));form.show();
    }
    private String noteTitle(String value){
        int newline=value.indexOf('\n');String first=(newline<0?value:value.substring(0,newline)).trim();if(first.isEmpty())first="Note";
        return first.codePointCount(0,first.length())<=65?first:first.substring(0,first.offsetByCodePoints(0,65))+"…";
    }
    private String noteTime(long createdAt){
        if(createdAt<=0)return "Time not recorded";
        try{return java.time.Instant.ofEpochMilli(createdAt).atZone(java.time.ZoneId.systemDefault())
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));}
        catch(RuntimeException e){return "Time not recorded";}
    }
    private void showNoteDetail(LocalStore.DatedNote note){
        LinearLayout content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);
        content.addView(text(noteTime(note.createdAt()),13,MUTED));
        TextView full=text(note.text(),16,INK);full.setTextIsSelectable(true);content.addView(full);
        ScrollView scroll=new ScrollView(this);scroll.addView(content);
        new AlertDialog.Builder(this).setTitle(noteTitle(note.text())).setView(scroll).setPositiveButton("Close",null).show();
    }
    private void addNoteDialog(){
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);
        EditText input=new EditText(this);input.setHint("Title on the first line, then full note or list");
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);input.setMinLines(3);body.addView(input);
        TextView status=text("Saved privately with the phone's current date and time.",13,MUTED);body.addView(status);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Add a note").setView(body).setPositiveButton("Save note",null).setNegativeButton("Cancel",null).create();
        dialog.setOnShowListener(v->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(w->{
            String value=input.getText().toString().trim();
            if(value.isEmpty()||value.length()>2000){status.setText("Enter a note of up to 2,000 characters.");return;}
            if(!new LocalStore(this).save("notes",value)){status.setText("Could not save the note.");return;}
            dialog.dismiss();refreshSummary();memoriesDialog();
        }));dialog.show();
    }
    private void memoriesDialog(){
        LocalStore store=new LocalStore(this);
        var notes=store.datedNotes();String shopping=String.join("\n",store.read("shopping"));
        String reminders=engine.handle("read reminders");
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);
        button(body,"Search private memory",this::memorySearchDialog);
        button(body,"Add note",this::addNoteDialog);
        body.addView(text("Notes",18,INK));
        if(notes.isEmpty())body.addView(text("No notes",15,MUTED));
        else{
            for(int i=notes.size()-1;i>=Math.max(0,notes.size()-20);i--){
                var note=notes.get(i);
                button(body,noteTitle(note.text())+" • "+noteTime(note.createdAt()),()->showNoteDetail(note));
            }
            if(notes.size()>20)body.addView(text("Latest 20 notes shown. Manage items opens all saved notes.",13,MUTED));
        }
        TextView content=text("Shopping\n"+(shopping.isBlank()?"Empty list":shopping)+"\n\nReminders\n"+reminders,16,INK);
        body.addView(content);ScrollView scroll=new ScrollView(this);scroll.addView(body);
        new AlertDialog.Builder(this).setTitle("Memories on this device").setView(scroll)
            .setNeutralButton("Transfer / backup",(d,w)->backupMenu())
            .setNegativeButton("Manage items",(d,w)->manageMemoryCategory()).setPositiveButton("Close",null).show();
    }
    private void memorySearchDialog(){
        LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);
        EditText query=new EditText(this);query.setSingleLine(true);query.setHint("Search notes, shopping, reminders");form.addView(query);
        TextView status=text("Search stays on this device. Only saved local records are searched.",13,MUTED);form.addView(status);
        TextView results=text("",15,INK);results.setTextIsSelectable(true);
        ScrollView scroll=new ScrollView(this);scroll.addView(results);form.addView(scroll,new LinearLayout.LayoutParams(-1,dp(250)));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Search private memory").setView(form)
            .setPositiveButton("Search",null).setNegativeButton("Close",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{
                LocalStore store=new LocalStore(this);
                var found=org.saha.ai.core.MemorySearch.search(query.getText().toString(),store.read("notes"),store.read("shopping"),ReminderReceiver.actions(this).list(),12);
                status.setText(found.label()+" Refine your query if needed.");results.setText(found.display());
            }catch(IllegalArgumentException e){status.setText(e.getMessage());results.setText("");}
        }));dialog.show();
    }
    private void manageMemoryCategory(){
        new AlertDialog.Builder(this).setTitle("Manage private memory")
            .setItems(new String[]{"Notes","Shopping list","Reminders"},(d,w)->{if(w==2)manageReminders();else manageMemory(w==0?"notes":"shopping");})
            .setNegativeButton("Close",null).show();
    }
    private void manageReminders(){
        var rows=new ReminderStore(this).all();rows.sort(java.util.Comparator.comparing(r->r.when));
        String[] labels=new String[rows.size()];
        for(int i=0;i<labels.length;i++){
            var r=rows.get(i);labels[i]=r.when.atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))+" • "+r.message+r.recurrence();
        }
        AlertDialog.Builder builder=new AlertDialog.Builder(this).setTitle("Manage reminders")
            .setPositiveButton("Add reminder",(d,w)->newReminderDialog()).setNegativeButton("Close",null);
        if(labels.length==0)builder.setMessage("No pending reminders.");
        else builder.setItems(labels,(d,w)->new AlertDialog.Builder(this).setTitle("Selected reminder")
            .setMessage(labels[w]).setPositiveButton("Edit reminder",(x,y)->reminderForm(rows.get(w)))
            .setNeutralButton("Cancel reminder",(x,y)->new AlertDialog.Builder(this).setTitle("Cancel this reminder?")
                .setMessage(labels[w]).setPositiveButton("Cancel reminder",(a,b)->{
                    boolean removed=ReminderReceiver.cancelSelected(this,rows.get(w));refreshSummary();
                    Toast.makeText(this,removed?"Selected reminder cancelled.":"Reminder changed or already delivered. Nothing else cancelled.",Toast.LENGTH_LONG).show();manageReminders();
                }).setNegativeButton("Keep reminder",null).show())
            .setNegativeButton("Keep reminder",null).show());
        builder.show();
    }
    private void newReminderDialog(){reminderForm(null);}
    private void reminderForm(ReminderStore.Record selected){
        LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);
        EditText message=new EditText(this);message.setHint("What should I remind you about?");if(selected!=null)message.setText(selected.message);form.addView(message);
        java.time.ZoneId zone=selected!=null&&selected.daily()?selected.dailyZone:java.time.ZoneId.systemDefault();
        EditText dateTime=new EditText(this);dateTime.setSingleLine(true);dateTime.setHint("YYYY-MM-DD HH:mm");
        dateTime.setText((selected==null?java.time.LocalDateTime.now().plusMinutes(10):java.time.LocalDateTime.ofInstant(selected.when,zone)).format(java.time.format.DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm")));form.addView(dateTime);
        CheckBox daily=new CheckBox(this);daily.setText("Repeat daily at this time");daily.setChecked(selected!=null&&selected.daily());form.addView(daily);
        TextView status=text("Time zone: "+zone+". Daily reminders use this zone; ambiguous clock-change days are skipped. Phone battery and notification permissions can delay delivery.",13,MUTED);form.addView(status);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(selected==null?"Add a local reminder":"Edit local reminder").setView(form)
            .setPositiveButton(selected==null?"Set reminder":"Save changes",null).setNegativeButton("Cancel",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{
                var request=ReminderInput.parse(message.getText().toString(),dateTime.getText().toString(),Clock.system(zone));
                if(selected==null){
                    if(!(daily.isChecked()?ReminderReceiver.scheduleDaily(this,request.message(),request.when(),request.when().atZone(zone).toLocalTime(),zone):ReminderReceiver.schedule(this,request.message(),request.when()))){status.setText("Reminder not set. Check exact alarm and notification permissions.");return;}
                }else{
                    var result=ReminderReceiver.rescheduleSelected(this,selected,request.message(),request.when(),daily.isChecked(),zone);
                    if(result==ReminderReceiver.EditResult.STALE){status.setText("This reminder changed or was already due. Close and reopen the list.");return;}
                    if(result==ReminderReceiver.EditResult.UNAVAILABLE){status.setText("Update not scheduled. Original reminder kept. Check notification and exact alarm permissions.");return;}
                    if(result==ReminderReceiver.EditResult.STORAGE_FAILURE){status.setText("Storage error. Review your reminders before retrying.");return;}
                }
                dialog.dismiss();refreshSummary();Toast.makeText(this,selected==null?"Reminder scheduled.":"Reminder updated.",Toast.LENGTH_SHORT).show();manageReminders();
            }catch(IllegalArgumentException ex){status.setText(ex.getMessage());}
        }));dialog.show();
    }
    private void manageMemory(String category){
        LocalStore store=new LocalStore(this);
        java.util.List<String> snapshot=java.util.List.copyOf(store.read(category));
        boolean shopping=category.equals("shopping");
        if(snapshot.isEmpty()){
            new AlertDialog.Builder(this).setTitle(shopping?"Shopping list":"Notes")
                .setMessage("Nothing saved in this list. Use a note or shopping command to add an item.")
                .setPositiveButton("Close",null).show();return;
        }
        String[] labels=new String[snapshot.size()];
        java.util.List<LocalStore.DatedNote> dated=shopping?java.util.List.of():store.datedNotes();
        for(int i=0;i<labels.length;i++){
            String date=(!shopping&&dated.size()==snapshot.size()&&dated.get(i).text().equals(snapshot.get(i)))?noteTime(dated.get(i).createdAt()):"Time not recorded";
            labels[i]=(i+1)+". "+(shopping?snapshot.get(i):noteTitle(snapshot.get(i))+" • "+date);
        }
        new AlertDialog.Builder(this).setTitle(shopping?"Manage shopping list":"Manage notes")
            .setItems(labels,(d,w)->editMemoryItem(category,snapshot,w)).setNegativeButton("Close",null).show();
    }
    private void editMemoryItem(String category,java.util.List<String> snapshot,int index){
        boolean shopping=category.equals("shopping");
        new AlertDialog.Builder(this).setTitle(shopping?"Shopping item":"Note")
            .setMessage(snapshot.get(index))
            .setPositiveButton("Edit",(d,w)->{
                EditText edit=new EditText(this);edit.setText(snapshot.get(index));edit.setMaxLines(5);
                AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Edit saved item").setView(edit)
                    .setPositiveButton("Save",null).setNegativeButton("Cancel",null).create();
                dialog.setOnShowListener(x->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
                    String value=edit.getText().toString().trim();
                    if(value.isEmpty()||value.length()>2000){edit.setError("Enter 1–2,000 characters");return;}
                    dialog.dismiss();applyMemoryEdit(category,snapshot,index,value);
                }));dialog.show();
            })
            .setNeutralButton(shopping?"Mark bought":"Delete",(d,w)->new AlertDialog.Builder(this)
                .setTitle(shopping?"Mark item bought?":"Delete this note?")
                .setMessage(shopping?"Remove this purchased item from the shopping list?":"Remove only this saved note?")
                .setPositiveButton(shopping?"Mark bought":"Delete",(x,y)->applyMemoryEdit(category,snapshot,index,null))
                .setNegativeButton("Cancel",null).show())
            .setNegativeButton("Cancel",null).show();
    }
    private void applyMemoryEdit(String category,java.util.List<String> snapshot,int index,String replacement){
        boolean changed=new LocalStore(this).changeEntry(category,snapshot,index,replacement);
        Toast.makeText(this,changed?(replacement==null?"Item removed.":"Item updated."):"The list changed or could not be saved. Review the latest list.",Toast.LENGTH_LONG).show();
        refreshSummary();manageMemory(category);
    }
    private boolean installed(String pkg){
        try{getPackageManager().getPackageInfo(pkg,0);return true;}catch(PackageManager.NameNotFoundException e){return false;}
    }
    private void appsDialog(){
        AndroidActions actions=new AndroidActions(this);var apps=actions.launchableApps();
        LinearLayout content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);
        EditText query=new EditText(this);query.setHint("Search installed apps");content.addView(query);
        ListView list=new ListView(this);content.addView(list,new LinearLayout.LayoutParams(-1,dp(320)));
        java.util.List<AndroidActions.AppEntry> visible=new java.util.ArrayList<>();
        ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_list_item_1,new java.util.ArrayList<>());
        list.setAdapter(adapter);
        Runnable filter=()->{
            String text=query.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);visible.clear();adapter.clear();
            for(var app:apps)if(app.label().toLowerCase(java.util.Locale.ROOT).contains(text)||app.packageName().toLowerCase(java.util.Locale.ROOT).contains(text)){
                visible.add(app);adapter.add(app.label()+"\n"+app.packageName());
            }
            adapter.notifyDataSetChanged();
        };
        query.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){filter.run();}
            public void afterTextChanged(android.text.Editable e){}
        });
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Installed apps").setView(content).setNegativeButton("Close",null).create();
        list.setOnItemClickListener((a,v,position,id)->{
            if(position<visible.size()&&actions.openSelectedApp(visible.get(position)))dialog.dismiss();
            else Toast.makeText(this,"That app could not be opened.",Toast.LENGTH_LONG).show();
        });
        filter.run();dialog.show();
    }
    private void actionsDialog(){
        String[] labels={"Open Calendar","Show alarms","Open Settings","Search web","Search maps","Dial a number","Draft email","Draft SMS","Set timer","Show timers"};
        String[] commands={"open Calendar","show alarms","open Settings","search web ","search maps ","dial ","draft email ","draft SMS ","timer ","show timers"};
        new AlertDialog.Builder(this).setTitle("Device actions").setItems(labels,(d,pos)->{
            if(pos<3||pos==9){dispatcher.dispatch(commands[pos],r->Toast.makeText(this,r,Toast.LENGTH_LONG).show());return;}
            EditText input=new EditText(this);input.setHint(pos==6?"subject | message":pos==5?"Phone number":pos==8?"5 minutes for tea":"Enter text");
            new AlertDialog.Builder(this).setTitle(labels[pos]).setView(input)
                .setMessage(pos==8?"Requests the countdown in Clock. Check the destination app to confirm.":"Opens the relevant app. Saha does not send messages or place calls.")
                .setPositiveButton(pos==8?"Open Clock":"Open draft / search",(a,b)->dispatcher.dispatch(commands[pos]+input.getText().toString(),r->Toast.makeText(this,r,Toast.LENGTH_LONG).show()))
                .setNegativeButton("Cancel",null).show();
        }).setNegativeButton("Close",null).show();
    }
    private void pluginsDialog(){
        String access=android.provider.Settings.Secure.getString(getContentResolver(),"enabled_notification_listeners");
        boolean notification=access!=null&&java.util.Arrays.stream(access.split(":")).anyMatch(x->x.startsWith(getPackageName()+"/"));
        String availability="Device tools • Available offline\nNotes, shopping lists, reminders and app launches.\n\nCalendar, Clock, maps, web search, dialer, SMS and email • Native handoffs; review in destination.\n\nWhatsApp • "+(installed("com.whatsapp")||installed("com.whatsapp.w4b")?"Installed":"Not detected")+"; notification permission "+(notification?"granted":"not granted")+". Drafts require you to send.\n\nZoom • "+(installed("us.zoom.videomeetings")?"Installed":"Not detected")+"; app handoff only, no authenticated API.\n\nOrbit • Not connected.\nDevice pairing • "+(new DevicePairStore(this).configured()?"Locally confirmed peer":"Not connected")+"; manual encrypted transfer.\nCodex / LM Studio • No native account connection.";
        TextView content=text(availability,15,INK);ScrollView scroll=new ScrollView(this);scroll.addView(content);
        new AlertDialog.Builder(this).setTitle("Plugins & integrations").setView(scroll)
            .setNeutralButton("WhatsApp permission",(d,w)->notificationAccessDialog()).setPositiveButton("Close",null).show();
    }
    private void backupMenu(){
        if(backupBusy){Toast.makeText(this,"Memory transfer already running.",Toast.LENGTH_SHORT).show();return;}
        new AlertDialog.Builder(this).setTitle("Encrypted memory transfer")
            .setMessage("Export only notes and shopping lists to an encrypted file, then import it on another Saha device. No reminders, chats, credentials or notification data. You choose where the file goes; there is no automatic cloud sync. Keep the passphrase safe.")
            .setPositiveButton("Export",(d,w)->chooseBackup(true))
            .setNeutralButton("Import",(d,w)->chooseBackup(false)).setNegativeButton("Close",null).show();
    }
    private void chooseBackup(boolean export){
        Intent intent=new Intent(export?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE).setType("application/octet-stream");
        if(export)intent.putExtra(Intent.EXTRA_TITLE,"Saha-memory.sahabackup");
        else intent.setType("*/*");
        try{startActivityForResult(intent,export?EXPORT_MEMORY:IMPORT_MEMORY);}
        catch(ActivityNotFoundException e){Toast.makeText(this,"File picker is unavailable.",Toast.LENGTH_LONG).show();}
    }
    private void backupPassword(Uri uri,boolean export){
        if(backupBusy)return;
        LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);form.setPadding(dp(18),dp(8),dp(18),dp(8));
        TextView warning=text(export?"Choose a strong passphrase (12–128 characters). Confirm it; the file cannot be recovered without it.":"Enter the passphrase used to encrypt this file. You'll preview the notes and confirm before merging.",14,INK);
        form.addView(warning);EditText password=new EditText(this);password.setHint("Passphrase");
        password.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);form.addView(password);
        EditText confirm=new EditText(this);confirm.setHint("Confirm passphrase");
        confirm.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        if(export)form.addView(confirm);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(export?"Protect exported memory":"Unlock imported memory").setView(form)
            .setPositiveButton(export?"Encrypt and save":"Decrypt",null).setNegativeButton("Cancel",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(backupBusy)return;
            int n=password.length();
            if(n<12||n>128){warning.setText("Use a passphrase of 12–128 characters.");return;}
            char[] secret=new char[n];password.getText().getChars(0,n,secret,0);
            if(export){
                int length=confirm.length();char[] repeated=new char[length];confirm.getText().getChars(0,length,repeated,0);
                boolean equal=java.util.Arrays.equals(secret,repeated);java.util.Arrays.fill(repeated,'\0');
                if(!equal){java.util.Arrays.fill(secret,'\0');warning.setText("Passphrases must match.");return;}
            }
            password.setText("");confirm.setText("");dialog.dismiss();backupBusy=true;
            backupWorker.submit(()->{
                try{
                    if(export){
                        byte[] data=org.saha.ai.core.MemoryBackup.seal(new LocalStore(this).snapshot(),secret);
                        try(java.io.OutputStream out=getContentResolver().openOutputStream(uri,"wt")){
                            if(out==null)throw new java.io.IOException("File unavailable");
                            out.write(data);
                        }
                        runOnUiThread(()->finishBackup("Encrypted memory file saved."));
                    }else{
                        byte[] data;
                        try(InputStream in=getContentResolver().openInputStream(uri);java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream()){
                            if(in==null)throw new java.io.IOException("File unavailable");
                            byte[] chunk=new byte[4096];int read;
                            while((read=in.read(chunk))!=-1){
                                if(out.size()+read>org.saha.ai.core.MemoryBackup.MAX_FILE_BYTES)throw new java.io.IOException("File too large");
                                out.write(chunk,0,read);
                            }
                            data=out.toByteArray();
                        }
                        var snapshot=org.saha.ai.core.MemoryBackup.open(data,secret);
                        runOnUiThread(()->{backupBusy=false;if(!isDestroyed()&&!isFinishing())previewBackup(snapshot);});
                    }
                }catch(Exception e){runOnUiThread(()->finishBackup(export?"Export failed. Check the file location and memory size.":"Import failed. Wrong passphrase or invalid backup. No memory changed."));}
                finally{java.util.Arrays.fill(secret,'\0');}
            });
        }));
        dialog.setOnDismissListener(d->{password.setText("");confirm.setText("");});
        dialog.show();
    }
    private void finishBackup(String message){backupBusy=false;if(!isDestroyed()&&!isFinishing()){Toast.makeText(this,message,Toast.LENGTH_LONG).show();refreshSummary();}}
    private void previewBackup(org.saha.ai.core.MemoryTransfer.Snapshot snapshot){
        String summary="Notes ("+snapshot.notes().size()+")\n"+String.join("\n",snapshot.notes())+
            "\n\nShopping ("+snapshot.shopping().size()+")\n"+String.join("\n",snapshot.shopping());
        TextView details=text(summary,14,INK);ScrollView scroll=new ScrollView(this);scroll.addView(details);
        new AlertDialog.Builder(this).setTitle("Review memory before merging").setView(scroll)
            .setPositiveButton("Merge without overwriting",(d,w)->{
                backupBusy=true;
                backupWorker.submit(()->{
                    boolean ok=new LocalStore(this).merge(snapshot);
                    runOnUiThread(()->finishBackup(ok?"Memory merged. Existing notes and lists kept; reminders unchanged.":"Could not merge. Existing memory unchanged."));
                });
            }).setNegativeButton("Cancel",null).show();
    }
    private String localModelStatus(boolean liteRt){
        File model=importedModel(liteRt);
        return !trialAvailable(liteRt)?"Runtime not available":model.isFile()?"Imported "+modelSize(model.length())+"; quality not verified":"Runtime present; choose a model file";
    }
    private static String modelSize(long bytes){return String.format(java.util.Locale.ROOT,"%.1f MB",bytes/1_000_000.0);}
    private void pairMenu(){
        if(backupBusy){Toast.makeText(this,"A memory transfer is running.",Toast.LENGTH_SHORT).show();return;}
        DevicePairStore store=new DevicePairStore(this);
        if(!store.configured()){
            new AlertDialog.Builder(this).setTitle("Pair another Saha device")
                .setMessage("Open Device pairing on both devices. Exchange public invitations, then compare the identical verification code in person or over a trusted channel. No server, account or background sync is used.")
                .setPositiveButton("Begin pairing",(d,w)->beginPairing()).setNegativeButton("Close",null).show();return;
        }
        new AlertDialog.Builder(this).setTitle("Locally confirmed peer")
            .setItems(new String[]{"Export to peer (encrypted file)","Import from peer (encrypted file)","Send notes and lists over Wi-Fi","Receive notes and lists over Wi-Fi","Manage pairing"},
                (d,w)->{if(w==0)choosePaired(true);else if(w==1)choosePaired(false);else if(w==2)lanSendForm();else if(w==3)lanReceiveConfirm();else managePairing(store);})
            .setNegativeButton("Close",null).show();
    }
    private void managePairing(DevicePairStore store){
        new AlertDialog.Builder(this).setTitle("Device pairing")
            .setItems(new String[]{"Disconnect peer"},(x,y)->new AlertDialog.Builder(this).setTitle("Disconnect paired device?")
                .setMessage("This removes the local pairing key. Existing notes and lists stay on this phone. The other device must disconnect separately.")
                .setPositiveButton("Disconnect",(a,b)->Toast.makeText(this,store.disconnect()?"Local peer disconnected.":"Could not disconnect peer.",Toast.LENGTH_LONG).show())
                .setNegativeButton("Keep pairing",null).show()).setNegativeButton("Close",null).show();
    }
    private void lanSendForm(){
        if(backupBusy)return;
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(12),dp(8),dp(12),dp(8));
        panel.addView(text("On the paired device, choose Receive over Wi-Fi. Enter its displayed private address and port. Only notes and shopping lists will be encrypted and sent. No contacts, reminders, chats or credentials. The receiver must review before merging.",14,INK));
        EditText address=new EditText(this);address.setHint("Peer private IPv4 address");address.setSingleLine(true);panel.addView(address);
        EditText port=new EditText(this);port.setHint("Peer port");port.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);panel.addView(port);
        AlertDialog form=new AlertDialog.Builder(this).setTitle("Send to verified Wi-Fi peer").setView(panel).setPositiveButton("Send encrypted memory",null).setNegativeButton("Cancel",null).create();
        form.setOnShowListener(d->form.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String host=address.getText().toString().trim(),number=port.getText().toString().trim();
            try{org.saha.ai.core.PeerLanProtocol.privateAddress(host);org.saha.ai.core.PeerLanProtocol.port(number);}
            catch(Exception e){Toast.makeText(this,"Enter the receiver's private address and port.",Toast.LENGTH_SHORT).show();return;}
            form.dismiss();startLan(true,host,number);
        }));form.show();
    }
    private void lanReceiveConfirm(){
        if(backupBusy)return;
        new AlertDialog.Builder(this).setTitle("Receive from verified Wi-Fi peer")
            .setMessage("Both devices must be on trusted Wi-Fi and paired. Saha listens only on your private Wi-Fi address for up to 90 seconds while this screen is open. Nothing is merged without your review.")
            .setPositiveButton("Start receiving",(d,w)->startLan(false,null,null)).setNegativeButton("Cancel",null).show();
    }
    private void cancelLan(){
        if(activeLanAbort!=null)activeLanAbort.set(true);
        if(activeLan!=null)activeLan.close();
    }
    private void startLan(boolean send,String address,String port){
        if(backupBusy)return;
        final PeerLanSession session;
        try{session=PeerLanSession.open(this);}
        catch(Exception e){Toast.makeText(this,"Connect to trusted private Wi-Fi first.",Toast.LENGTH_LONG).show();return;}
        AtomicBoolean aborted=new AtomicBoolean(false);
        activeLan=session;activeLanAbort=aborted;backupBusy=true;
        TextView status=text(send?"Authenticating the receiving device…":"Opening a temporary private Wi-Fi receiver…",15,INK);
        status.setTextIsSelectable(true);
        ScrollView scroll=new ScrollView(this);scroll.addView(status);
        AlertDialog progress=new AlertDialog.Builder(this).setTitle(send?"Wi-Fi memory transfer":"Waiting for paired peer").setView(scroll)
            .setNegativeButton("Stop",(d,w)->cancelLan()).setCancelable(false).create();progress.show();
        backupWorker.submit(()->{
            DevicePairStore pairing=new DevicePairStore(this);LocalStore memory=new LocalStore(this);
            try{
                var peer=pairing.current();if(peer==null||aborted.get())throw new java.io.IOException("No confirmed peer");
                if(send){
                    long seq=pairing.nextSent(peer);
                    byte[] envelope=org.saha.ai.core.MemoryTransfer.seal(memory.snapshot(),peer.key(),peer.localId(),peer.peerId(),seq);
                    if(aborted.get()||!pairing.matches(peer))throw new java.io.IOException("Pair changed");
                    session.send(address,port,peer,envelope);
                    runOnUiThread(()->finishLan(session,progress,aborted,null,null,"Verified receiver received encrypted memory for preview. It has not necessarily merged it."));
                }else{
                    String destination=session.listen();
                    runOnUiThread(()->{if(!aborted.get()&&progress.isShowing())status.setText("On your paired device, enter this address and port:\n"+destination+"\n\nWaiting for one verified peer; closes within 90 seconds. Tap Stop to cancel.");});
                    var received=session.receive(peer,memory.received(peer.localId(),peer.peerId()));
                    runOnUiThread(()->finishLan(session,progress,aborted,peer,received,null));
                }
            }catch(Exception failure){
                runOnUiThread(()->finishLan(session,progress,aborted,null,null,"Transfer stopped or failed to authenticate. Nothing merged."));
            }finally{session.close();}
        });
    }
    private void finishLan(PeerLanSession session,AlertDialog dialog,AtomicBoolean aborted,DevicePairStore.Peer peer,org.saha.ai.core.MemoryTransfer.Received received,String message){
        if(activeLan!=session)return;activeLan=null;activeLanAbort=null;backupBusy=false;
        if(dialog.isShowing())dialog.dismiss();
        if(isDestroyed()||isFinishing())return;
        if(aborted.get()){Toast.makeText(this,"Wi-Fi transfer stopped; nothing merged.",Toast.LENGTH_SHORT).show();return;}
        if(received!=null&&peer!=null)previewPaired(peer,received);
        else finishBackup(message==null?"Transfer ended.":message);
    }
    @Override protected void onStop(){cancelComposerDictation(false);cancelLan();super.onStop();}
    private void beginPairing(){
        final org.saha.ai.core.DevicePairing pairing;
        try{pairing=org.saha.ai.core.DevicePairing.begin();}
        catch(Exception e){Toast.makeText(this,"Secure pairing is not available.",Toast.LENGTH_LONG).show();return;}
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(12),dp(8),dp(12),dp(8));
        panel.addView(text("1. Give this public invitation to the other device:",14,INK));
        TextView invite=text(pairing.invitation(),13,INK);invite.setTextIsSelectable(true);panel.addView(invite);
        panel.addView(text("2. Enter the other device's public invitation:",14,INK));
        EditText peer=new EditText(this);peer.setHint("SAHA1.…");peer.setMaxLines(4);panel.addView(peer);
        TextView warning=text("Do not confirm unless both devices display the same verification code.",13,MUTED);panel.addView(warning);
        ScrollView scroll=new ScrollView(this);scroll.addView(panel);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Exchange public invitations").setView(scroll)
            .setPositiveButton("Compare code",null).setNegativeButton("Cancel",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            final org.saha.ai.core.DevicePairing.Pair pair;
            try{pair=pairing.derive(peer.getText().toString().trim());}
            catch(Exception ex){warning.setText("Invalid invitation. Use the other Saha device's current public invitation.");return;}
            dialog.dismiss();
            new AlertDialog.Builder(this).setTitle("Verify both device codes")
                .setMessage(pair.verification()+"\n\nCompare this code on the other device over a trusted channel. Confirm only if both codes match exactly.")
                .setPositiveButton("Codes match",(x,y)->{
                    boolean saved=new DevicePairStore(this).saveConfirmed(pair);
                    Toast.makeText(this,saved?"Local pairing confirmed. Confirm separately on the other device.":"Pairing could not be saved.",Toast.LENGTH_LONG).show();
                }).setNegativeButton("Do not pair",null).show();
        }));dialog.show();
    }
    private void choosePaired(boolean export){
        Intent intent=new Intent(export?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType(export?"application/octet-stream":"*/*");
        if(export)intent.putExtra(Intent.EXTRA_TITLE,"Saha-peer-memory.sahapeer");
        try{startActivityForResult(intent,export?EXPORT_PAIRED:IMPORT_PAIRED);}
        catch(ActivityNotFoundException e){Toast.makeText(this,"File picker unavailable.",Toast.LENGTH_LONG).show();}
    }
    private void pairedTransfer(Uri uri,boolean export){
        if(backupBusy)return;backupBusy=true;
        backupWorker.submit(()->{
            DevicePairStore pairing=new DevicePairStore(this);LocalStore memory=new LocalStore(this);
            try{
                DevicePairStore.Peer peer=pairing.current();if(peer==null)throw new java.security.GeneralSecurityException("No confirmed peer");
                if(export){
                    long sequence=pairing.nextSent(peer);
                    byte[] encrypted=org.saha.ai.core.MemoryTransfer.seal(memory.snapshot(),peer.key(),peer.localId(),peer.peerId(),sequence);
                    if(!pairing.matches(peer))throw new java.security.GeneralSecurityException("Pair changed");
                    try(java.io.OutputStream out=getContentResolver().openOutputStream(uri,"wt")){if(out==null)throw new java.io.IOException();out.write(encrypted);}
                    runOnUiThread(()->finishBackup("Encrypted peer file saved. Transfer it to the paired device yourself."));
                }else{
                    byte[] data;try(InputStream in=getContentResolver().openInputStream(uri);java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream()){
                        if(in==null)throw new java.io.IOException();byte[] chunk=new byte[4096];int n;
                        while((n=in.read(chunk))!=-1){if(out.size()+n>600*1024)throw new java.io.IOException("File too large");out.write(chunk,0,n);}data=out.toByteArray();
                    }
                    var received=org.saha.ai.core.MemoryTransfer.open(data,peer.key(),peer.peerId(),peer.localId(),memory.received(peer.localId(),peer.peerId()));
                    runOnUiThread(()->{backupBusy=false;if(!isDestroyed()&&!isFinishing())previewPaired(peer,received);});
                }
            }catch(Exception e){runOnUiThread(()->finishBackup(export?"Peer export failed. Check pairing and file location.":"Peer import rejected: wrong peer, old/replayed file or invalid data. Nothing changed."));}
        });
    }
    private void previewPaired(DevicePairStore.Peer peer,org.saha.ai.core.MemoryTransfer.Received received){
        var snapshot=received.snapshot();
        TextView details=text("Notes ("+snapshot.notes().size()+")\n"+String.join("\n",snapshot.notes())+"\n\nShopping ("+snapshot.shopping().size()+")\n"+String.join("\n",snapshot.shopping()),14,INK);
        ScrollView scroll=new ScrollView(this);scroll.addView(details);
        new AlertDialog.Builder(this).setTitle("Review verified peer memory").setView(scroll)
            .setPositiveButton("Merge without overwriting",(d,w)->{
                if(backupBusy)return;backupBusy=true;
                backupWorker.submit(()->{
                    boolean ok=new DevicePairStore(this).whileCurrent(peer,()->new LocalStore(this).mergePaired(received,peer.localId(),peer.peerId()));
                    runOnUiThread(()->finishBackup(ok?"Peer notes and shopping merged; replay blocked.":"Pair or sequence changed. Nothing merged."));
                });
            }).setNegativeButton("Cancel",null).show();
    }
    private void connectionsOverview(){
        ConnectionSettings c=new ConnectionSettings(this);
        LocalEnginePreferences prefs=new LocalEnginePreferences(this);
        String detail="HTTPS AI • "+(c.isEnabled()?c.model()+" • "+c.status():"Disconnected")+
            "\n\nLocal engine candidate • "+prefs.selected().displayLabel()+
            "\nModel profile • "+(new ModelProfilePreferences(this).selected()==null?"Not selected":new ModelProfilePreferences(this).selected().label()+" (planning only)") +
            "\nllama.cpp: "+localModelStatus(false)+"\nLiteRT-LM: "+localModelStatus(true)+"\nMLC LLM: evaluation only (not connected)"+
            "\n\nDevice pairing • "+(new DevicePairStore(this).configured()?"Locally confirmed peer":"Not connected")+"\nUser-initiated encrypted file or private Wi-Fi transfer. Live account sync is not connected.";
        LinearLayout content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);content.addView(text(detail,15,INK));Button pairButton=new Button(this);pairButton.setText("Device pairing");content.addView(pairButton);ScrollView scroll=new ScrollView(this);scroll.addView(content);
        AlertDialog connections=new AlertDialog.Builder(this).setTitle("Connections").setView(scroll)
            .setPositiveButton("Configure HTTPS AI",(d,w)->connectionDialog()).setNeutralButton("Local engine",(d,w)->localEngineMenu()).setNegativeButton("Close",null).create();
        pairButton.setOnClickListener(v->{connections.dismiss();pairMenu();});connections.show();
    }
    private void voiceDialog(){
        VoiceSettings prefs=new VoiceSettings(this);
        String[] labels={"Device language","English (India)","Kannada (India)"};
        String[] tags={"","en-IN","kn-IN"};
        int selected=0;
        for(int i=0;i<tags.length;i++)if(tags[i].equals(prefs.tag()))selected=i;
        new AlertDialog.Builder(this).setTitle("Voice language")
            .setSingleChoiceItems(labels,selected,(d,w)->{
                prefs.set(tags[w]);d.dismiss();
                Toast.makeText(this,"Language saved. Restart floating assistant to apply.",Toast.LENGTH_LONG).show();
            }).setNegativeButton("Cancel",null).show();
    }
    private CapabilityStatus permissionStatus(){
        ReminderReceiver.ensureChannel(this);
        android.app.NotificationManager notifications=getSystemService(android.app.NotificationManager.class);
        android.app.AlarmManager alarm=getSystemService(android.app.AlarmManager.class);
        android.os.PowerManager power=getSystemService(android.os.PowerManager.class);
        boolean speech=false;
        if(Build.VERSION.SDK_INT>=31)try{speech=android.speech.SpeechRecognizer.isOnDeviceRecognitionAvailable(this);}catch(RuntimeException ignored){}
        boolean channel=notifications.getNotificationChannel(ReminderReceiver.CHANNEL)!=null&&notifications.getNotificationChannel(ReminderReceiver.CHANNEL).getImportance()!=android.app.NotificationManager.IMPORTANCE_NONE;
        return new CapabilityStatus(Settings.canDrawOverlays(this),checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED,
            notifications.areNotificationsEnabled(),channel,Build.VERSION.SDK_INT<31||alarm.canScheduleExactAlarms(),speech,power.isIgnoringBatteryOptimizations(getPackageName()));
    }
    private void permissionStatusDialog(){
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(12),dp(8),dp(12),dp(8));
        panel.addView(text(permissionStatus().report(),14,INK));
        button(panel,"Open app permissions",()->openSystemSettings(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName()))));
        button(panel,"Open floating overlay settings",()->openSystemSettings(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName()))));
        button(panel,"Open notification settings",()->openSystemSettings(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName())));
        if(Build.VERSION.SDK_INT>=31)button(panel,"Open exact alarm settings",()->openSystemSettings(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+getPackageName()))));
        button(panel,"Open battery settings",()->openSystemSettings(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)));
        ScrollView scroll=new ScrollView(this);scroll.addView(panel);
        new AlertDialog.Builder(this).setTitle("Permission and reliability status").setView(scroll)
            .setNeutralButton("Refresh",(d,w)->permissionStatusDialog()).setPositiveButton("Close",null).show();
    }
    private void openSystemSettings(Intent intent){
        try{startActivity(intent);}catch(ActivityNotFoundException|SecurityException ex){Toast.makeText(this,"This settings screen is not available on your device.",Toast.LENGTH_LONG).show();}
    }
    private void notificationAccessDialog(){
        new AlertDialog.Builder(this).setTitle("Optional WhatsApp notification access")
            .setMessage("Android's notification-access permission is broad. Saha only reads active WhatsApp notifications when you explicitly ask; it does not store or send them. It cannot read chat history. You can revoke access here at any time.")
            .setPositiveButton("Open Android settings",(d,w)->startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)))
            .setNegativeButton("Cancel",null).show();
    }
    private void localEngineMenu(){
        new AlertDialog.Builder(this).setTitle("Local AI")
            .setItems(new String[]{"Choose engine","Choose model profile (RAM)","Manage llama.cpp model","Manage LiteRT-LM model","Compare quality","Download model (recommended)"},(d,w)->{
                if(w==0)localEngineDialog();else if(w==1)modelProfileDialog();else if(w==2)localTrialDialog(false);else if(w==3)localTrialDialog(true);else if(w==4)benchmarkChoice();else modelDownloadDialog();
            }).setNegativeButton("Close",null).show();
    }
    private boolean modelNetworkAllowed(android.net.Network network,boolean metered){
        try{
            android.net.ConnectivityManager cm=getSystemService(android.net.ConnectivityManager.class);
            android.net.NetworkCapabilities caps=cm==null||network==null?null:cm.getNetworkCapabilities(network);
            return caps!=null&&caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                &&(metered||caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED));
        }catch(RuntimeException ex){return false;}
    }
    private void localModelSetupDialog(){
        File model=importedModel(false);
        var capacity=modelCapacity();
        var saved=new LocalEnginePreferences(this).selected();
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(12),dp(8),dp(12),dp(8));
        body.addView(text("Local AI runs on your device after you choose a compatible model and explicitly Ask local.",15,INK));
        body.addView(text("Selected engine: "+saved.displayLabel()+"\nllama.cpp: "+localModelStatus(false)+
            "\nAvailable RAM: "+capacityGb(capacity.availableRam())+"\nPrivate storage free: "+capacityGb(capacity.freeStorage())+
            "\n"+LocalModelProfile.primaryDefaultCandidate()+"\nDesktop screening does not establish phone speed or accuracy.",14,INK));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Local model setup").setView(body).setPositiveButton("Close",null).create();
        button(body,model.isFile()?"Download a different GGUF model":"Get recommended model",()->{dialog.dismiss();modelDownloadDialog();});
        button(body,"Import or manage GGUF model",()->{dialog.dismiss();localTrialDialog(false);});
        button(body,"Model profile and device capacity",()->{dialog.dismiss();modelProfileDialog();});
        button(body,"Choose local engine",()->{dialog.dismiss();localEngineDialog();});
        dialog.show();
    }
    private void modelDownloadDialog(){
        ModelDownload.Model[] models=ModelDownload.Model.values();
        int[] selected={0};
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(12),dp(8),dp(12),dp(8));
        var capacity=modelCapacity();
        body.addView(text("Choose a model from Hugging Face. Qwen2.5 is preselected based on desktop tests; phone performance is not yet verified. No download starts until you confirm.\nAvailable RAM: "+capacityGb(capacity.availableRam())+" • Free storage: "+capacityGb(capacity.freeStorage()),14,INK));
        RadioGroup choices=new RadioGroup(this);
        for(int i=0;i<models.length;i++){
            RadioButton option=new RadioButton(this);option.setId(i+1);option.setText(models[i].description()+"\n"+models[i].guidance());choices.addView(option);
        }
        choices.check(1);choices.setOnCheckedChangeListener((g,id)->{if(id>0&&id<=models.length)selected[0]=id-1;});
        body.addView(choices);
        CheckBox metered=new CheckBox(this);metered.setText("Allow metered/mobile data for this download");body.addView(metered);
        ScrollView scroll=new ScrollView(this);scroll.addView(body);
        new AlertDialog.Builder(this).setTitle("Download local model").setView(scroll)
            .setPositiveButton("Review download",(d,w)->confirmModelDownload(models[selected[0]],metered.isChecked()))
            .setNegativeButton("Cancel",null).show();
    }
    private void confirmModelDownload(ModelDownload.Model model,boolean metered){
        boolean replacing=importedModel(false).isFile();
        new AlertDialog.Builder(this).setTitle("Confirm model download")
            .setMessage(model.description()+"\nSource: Hugging Face (pinned version).\nNetwork: "+(metered?"Metered data allowed":"Unmetered only")+
                "\nStorage: "+modelSize(model.bytes+LocalModelImport.RESERVE_BYTES)+" free required. Current free: "+modelSize(getNoBackupFilesDir().getUsableSpace())+"."+ 
                (replacing?"\nYour current private model will be replaced only after the entire new file is verified.":"")+
                "\nNo engine or provider setting changes. You can remove the private copy later.")
            .setPositiveButton("Download",(d,w)->startModelDownload(model,metered))
            .setNegativeButton("Cancel",null).show();
    }
    private void startModelDownload(ModelDownload.Model model,boolean metered){
        if(LocalJobs.busy()){Toast.makeText(this,"Another local task is in progress.",Toast.LENGTH_SHORT).show();return;}
        android.net.ConnectivityManager cm=getSystemService(android.net.ConnectivityManager.class);
        final android.net.Network network=cm==null?null:cm.getActiveNetwork();
        if(!modelNetworkAllowed(network,metered)){Toast.makeText(this,"Connect to an allowed, working network first.",Toast.LENGTH_LONG).show();return;}
        java.util.function.LongSupplier free=()->getNoBackupFilesDir().getUsableSpace();
        try{LocalModelImport.allowedCopyBytes(model.bytes,free.getAsLong());}
        catch(Exception ex){Toast.makeText(this,"Not enough free storage for this model.",Toast.LENGTH_LONG).show();return;}
        AtomicBoolean stopped=new AtomicBoolean(false);
        TextView detail=text("Starting verified model download…",15,INK);detail.setPadding(dp(12),dp(8),dp(12),dp(8));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Downloading "+model.label).setView(detail)
            .setNegativeButton("Cancel",(d,w)->stopped.set(true)).create();
        dialog.setOnDismissListener(d->stopped.set(true));dialog.show();
        java.util.concurrent.atomic.AtomicLong next=new java.util.concurrent.atomic.AtomicLong(0);
        java.util.concurrent.atomic.AtomicLong networkCheck=new java.util.concurrent.atomic.AtomicLong(0);
        AtomicBoolean networkLost=new AtomicBoolean(false);
        localTask=LocalJobs.submit(localTrialWorker,this,()->{
            String result;
            try{
                long bytes=ModelDownload.download(model,modelDirectory(false),free,()->{
                    if(stopped.get()||networkLost.get())return true;
                    long now=android.os.SystemClock.elapsedRealtime();
                    if(now>=networkCheck.get()){networkCheck.set(now+500);if(!modelNetworkAllowed(network,metered))networkLost.set(true);}
                    return networkLost.get();
                },count->{
                    if(count>=next.get()){next.set(count+8L*1024*1024);runOnUiThread(()->{
                        if(!isDestroyed()&&dialog.isShowing())detail.setText(modelSize(count)+" of "+modelSize(model.bytes)+" downloaded");
                    });}
                },uri->(java.net.HttpURLConnection)network.openConnection(uri.toURL()));
                result="Verified model downloaded ("+modelSize(bytes)+"). No engine setting changed.";
            }catch(Exception ex){result=stopped.get()?"Download cancelled. Previous model kept.":networkLost.get()?"Allowed network lost. Previous model kept.":"Download failed or verification failed. Previous model kept.";}
            final String ready=result;runOnUiThread(()->{if(!isDestroyed()&&!isFinishing()){if(dialog.isShowing())dialog.dismiss();refreshConnectionStatus();Toast.makeText(this,ready,Toast.LENGTH_LONG).show();}});
        },()->stopped.set(true));
        if(localTask==null){dialog.dismiss();Toast.makeText(this,"Another local task is in progress.",Toast.LENGTH_SHORT).show();}
    }
    private LocalModelProfile.Capacity modelCapacity(){
        try{
            ActivityManager manager=getSystemService(ActivityManager.class);
            if(manager==null)return new LocalModelProfile.Capacity(-1,-1,-1,-1,true,false);
            ActivityManager.MemoryInfo memory=new ActivityManager.MemoryInfo();manager.getMemoryInfo(memory);
            return new LocalModelProfile.Capacity(memory.totalMem,memory.availMem,memory.threshold,getNoBackupFilesDir().getUsableSpace(),memory.lowMemory,android.os.Process.is64Bit());
        }catch(RuntimeException ex){return new LocalModelProfile.Capacity(-1,-1,-1,-1,true,false);}
    }
    private static String capacityGb(long bytes){return bytes<0?"Unknown":String.format(java.util.Locale.ROOT,"%.1f GB",bytes/(double)LocalModelProfile.GB);}
    private void modelProfileDialog(){
        ModelProfilePreferences prefs=new ModelProfilePreferences(this);
        var cap=modelCapacity();var suggested=cap.suggest();
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(12),dp(8),dp(12),dp(8));
        body.addView(text("English-first model evaluation. Estimated additional app RAM targets, not measured usage or hard limits.\n"+
            "Total RAM: "+capacityGb(cap.totalRam())+"\nAvailable now: "+capacityGb(cap.availableRam())+"\nPrivate storage free: "+capacityGb(cap.freeStorage())+
            "\nSystem RAM reserve: "+capacityGb(cap.reserve())+"\nSuggested budget: "+(suggested==null?"None fits current capacity":suggested.label())+
            "\n"+LocalModelProfile.primaryDefaultCandidate()+
            "\nCurrent import limit: 2 GiB per model. No model is bundled; download requires confirmation. Engine and imported file do not change when you save a profile.",14,INK));
        TextView selectedLabel=text("Saved profile: "+(prefs.selected()==null?"Not selected":prefs.selected().label()),14,INK);body.addView(selectedLabel);
        for(LocalModelProfile profile:LocalModelProfile.values()){
            body.addView(text(profile.budgetLabel()+"\n"+profile.candidate()+"\nCopy storage target: "+capacityGb(profile.storageNeeded())+"\n"+cap.assessment(profile),14,INK));
            Button select=new Button(this);select.setText("Save "+profile.label()+" profile");select.setEnabled(cap.fits(profile));
            body.addView(select);
            // A profile is a planning preference, not a file selection or engine activation.
            select.setOnClickListener(v->{
                if(!modelCapacity().fits(profile)){Toast.makeText(this,"Capacity changed. Refresh the estimate before saving.",Toast.LENGTH_LONG).show();return;}
                boolean ok=prefs.save(profile);if(ok)selectedLabel.setText("Saved profile: "+profile.label());Toast.makeText(this,ok?"Model profile saved. No model or engine changed.":"Could not save model profile.",Toast.LENGTH_LONG).show();
            });
        }
        ScrollView list=new ScrollView(this);list.addView(body);
        new AlertDialog.Builder(this).setTitle("Model profile and device capacity").setView(list)
            .setNeutralButton("Refresh",(d,w)->modelProfileDialog())
            .setPositiveButton("Close",null).setNegativeButton("Clear profile",(d,w)->{prefs.clear();}).show();
    }
    private void localEngineDialog(){
        LocalEnginePreferences prefs=new LocalEnginePreferences(this);
        LocalEngineCandidate[] candidates=LocalEngineCandidate.values();
        int[] selected={prefs.selected().ordinal()};
        LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);
        TextView info=new TextView(this);info.setText("Choose a local candidate for Ask local. Selecting does not change the HTTPS provider or download a model. Runtime availability depends on the APK; MLC LLM needs a compatible package.");
        form.addView(info);
        RadioGroup group=new RadioGroup(this);group.setOrientation(RadioGroup.VERTICAL);
        for(LocalEngineCandidate candidate:candidates){
            RadioButton item=new RadioButton(this);item.setId(candidate.ordinal()+1);
            item.setText(candidate.displayLabel()+"\nModel format: "+candidate.modelFormat());
            group.addView(item);
        }
        group.check(selected[0]+1);
        group.setOnCheckedChangeListener((g,id)->{if(id>0&&id<=candidates.length)selected[0]=id-1;});
        form.addView(group);
        new AlertDialog.Builder(this).setTitle("Local AI engine evaluation").setView(form)
            .setPositiveButton("Save trial choice",(d,w)->{
                boolean saved=prefs.save(candidates[selected[0]]);refreshConnectionStatus();
                Toast.makeText(this,saved?"Local candidate saved. Check runtime and model in Connections.":"Could not save trial choice.",Toast.LENGTH_LONG).show();
            }).setNegativeButton("Cancel",null).show();
    }
    private void localTrialDialog(boolean liteRt){
        String engineName=liteRt?"LiteRT-LM":"llama.cpp",format=liteRt?"LiteRT-LM (.litertlm)":"GGUF";
        if(!trialAvailable(liteRt)){
            new AlertDialog.Builder(this).setTitle("Optional "+engineName+" trial")
                .setMessage("This APK does not contain the "+engineName+" adapter. Use its separate trial APK when available. No model has been downloaded.")
                .setPositiveButton("Close",null).show();return;
        }
        File imported=importedModel(liteRt);boolean hasModel=imported.isFile();
        new AlertDialog.Builder(this).setTitle("Local "+engineName+" trial")
            .setMessage((hasModel?"A private model is imported ("+modelSize(imported.length())+").":"No model imported yet.")+
                "\nChoose a compatible, licensed "+format+" file you already have. Up to 2 GB; loading can still exceed phone memory. All inference in this trial is local; nothing is sent to HTTPS.")
            .setPositiveButton(hasModel?"Replace model":"Choose model",(d,w)->{
                if(LocalJobs.busy()){Toast.makeText(this,"A local task is still running.",Toast.LENGTH_SHORT).show();return;}
                // The button explicitly names replacement; the file picker is a second deliberate step.
                Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
                try{startActivityForResult(i,liteRt?PICK_LITERT:PICK_GGUF);}catch(ActivityNotFoundException e){Toast.makeText(this,"File picker unavailable.",Toast.LENGTH_LONG).show();}
            })
            .setNeutralButton(hasModel?"Manage imported model":"Close",(d,w)->{if(hasModel)manageImportedModel(liteRt);})
            .setNegativeButton("Cancel",null).show();
    }
    private void manageImportedModel(boolean liteRt){
        File model=importedModel(liteRt);long bytes=model.length(),modified=model.lastModified();
        if(!model.isFile()){Toast.makeText(this,"No model imported.",Toast.LENGTH_SHORT).show();return;}
        new AlertDialog.Builder(this).setTitle("Imported model • "+modelSize(bytes))
            .setItems(new String[]{"Run local question","Inspect model fingerprint","Remove private model copy"},(d,w)->{
                if(w==0){localQuestionDialog(liteRt);return;}
                if(w==1){modelIdentityDialog(liteRt);return;}
                new AlertDialog.Builder(this).setTitle("Remove imported model?")
                    .setMessage("This removes only Saha's private copy. Your original file, notes and chats stay unchanged. No download will start.")
                    .setPositiveButton("Remove",(x,y)->{
                        if(LocalJobs.busy()){Toast.makeText(this,"A local task is still running.",Toast.LENGTH_SHORT).show();return;}
                        localTask=LocalJobs.submit(localTrialWorker,this,()->{
                            boolean removed;try{removed=LocalModelImport.remove(modelDirectory(liteRt),liteRt,bytes,modified);}catch(Exception e){removed=false;}
                            final boolean ok=removed;
                            runOnUiThread(()->{if(!isDestroyed()&&!isFinishing()){refreshConnectionStatus();Toast.makeText(this,ok?"Imported copy removed.":"Model changed or could not be removed.",Toast.LENGTH_LONG).show();}});
                        },()->{});
                        if(localTask==null)Toast.makeText(this,"Another local task is in progress.",Toast.LENGTH_SHORT).show();
                    }).setNegativeButton("Cancel",null).show();
            }).setNegativeButton("Close",null).show();
    }
    private void modelIdentityDialog(boolean liteRt){
        if(LocalJobs.busy()){Toast.makeText(this,"A local task is still running.",Toast.LENGTH_SHORT).show();return;}
        File model=importedModel(liteRt);
        if(!model.isFile()){Toast.makeText(this,"Choose a model file first.",Toast.LENGTH_SHORT).show();return;}
        TextView detail=text("Fingerprinting the actual imported copy locally…",15,INK);detail.setTextIsSelectable(true);detail.setPadding(dp(12),dp(8),dp(12),dp(8));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Imported model identity").setView(detail).setPositiveButton("Close",null).create();
        java.util.concurrent.atomic.AtomicBoolean stopped=new java.util.concurrent.atomic.AtomicBoolean(false);
        dialog.setOnDismissListener(d->{stopped.set(true);});
        dialog.show();
        localTask=LocalJobs.submit(localTrialWorker,this,()->{
            String result;
            try{String sha=EngineBenchmark.fingerprint(model,()->stopped.get()||Thread.currentThread().isInterrupted());
                result="Imported private file: "+modelSize(model.length())+"\nSHA-256: "+sha+"\n"+org.saha.ai.core.ModelIdentity.label(sha)+"\nNo model was loaded, changed or sent.";
            }catch(Exception ex){result="Model fingerprint could not be read.";}
            final String ready=result;runOnUiThread(()->{if(!isDestroyed()&&dialog.isShowing()&&!stopped.get())detail.setText(ready);});
        },()->stopped.set(true));
        if(localTask==null)detail.setText("Another local task is in progress.");
    }
    /** A file provider may omit or misreport size; the copy still checks stream and storage. */
    private long selectedDocumentSize(Uri uri){
        try(android.database.Cursor row=getContentResolver().query(uri,new String[]{android.provider.OpenableColumns.SIZE},null,null,null)){
            if(row!=null&&row.moveToFirst()&&!row.isNull(0)){long bytes=row.getLong(0);return bytes<0?-1:bytes;}
        }catch(RuntimeException ignored){}
        return -1;
    }
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode==EXPORT_PAIRED||requestCode==IMPORT_PAIRED){
            if(resultCode==RESULT_OK&&data!=null&&data.getData()!=null)pairedTransfer(data.getData(),requestCode==EXPORT_PAIRED);return;
        }
        if(requestCode==EXPORT_MEMORY||requestCode==IMPORT_MEMORY){
            if(resultCode==RESULT_OK&&data!=null&&data.getData()!=null)backupPassword(data.getData(),requestCode==EXPORT_MEMORY);
            return;
        }
        boolean liteRt=requestCode==PICK_LITERT;
        if((requestCode!=PICK_GGUF&&!liteRt)||resultCode!=RESULT_OK||data==null||data.getData()==null||!trialAvailable(liteRt))return;
        if(LocalJobs.busy()){Toast.makeText(this,"A local task is still running.",Toast.LENGTH_SHORT).show();return;}
        final Uri uri=data.getData();
        Toast.makeText(this,"Importing the selected file privately; no network download requested by Saha.",Toast.LENGTH_LONG).show();
        localTask=LocalJobs.submit(localTrialWorker,this,()->{
            String message;
            long declared=selectedDocumentSize(uri);
            java.util.function.LongSupplier free=()->getNoBackupFilesDir().getUsableSpace();
            try{
                // Validate available space and known size before opening the document stream.
                LocalModelImport.allowedCopyBytes(declared,free.getAsLong());
                try(InputStream stream=getContentResolver().openInputStream(uri)){
                    long size=LocalModelImport.copyChecked(stream,modelDirectory(liteRt),liteRt,declared,free);
                    message="Model imported ("+modelSize(size)+"). Open Inspect model fingerprint to identify the exact copy.";
                }
            }catch(Exception e){message="Could not import model. Check document size (2 GiB limit), free storage and format. Existing model was not replaced.";}
            final String result=message;runOnUiThread(()->{if(!isFinishing()&&!isDestroyed()){refreshConnectionStatus();Toast.makeText(this,result,Toast.LENGTH_LONG).show();}});
        },()->{});
        if(localTask==null)Toast.makeText(this,"Another local task is in progress.",Toast.LENGTH_SHORT).show();
    }
    private static long processPssKiB(){
        android.os.Debug.MemoryInfo info=new android.os.Debug.MemoryInfo();
        android.os.Debug.getMemoryInfo(info);
        return info.getTotalPss();
    }
    private void localQuestionDialog(boolean liteRt){
        LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);
        EditText prompt=new EditText(this);prompt.setHint("Synthetic question, e.g. 17 + 26?");form.addView(prompt);
        TextView response=new TextView(this);response.setText("Local trial only. No tools or automatic actions. Measures app-process memory and cold trial time locally.");form.addView(response);
        ScrollView scroll=new ScrollView(this);scroll.addView(form);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Run local "+(liteRt?"LiteRT-LM":"llama.cpp"))
            .setView(scroll).setPositiveButton("Run",null)
            .setNeutralButton("Cancel generation",(d,w)->cancelTrial(liteRt))
            .setNegativeButton("Close",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(LocalJobs.busy()){response.setText("A local task is still running.");return;}
            String input=prompt.getText().toString().trim();if(input.isEmpty()){response.setText("Enter a question.");return;}
            response.setText("Loading local model and generating…");
            localTask=LocalJobs.submit(localTrialWorker,this,()->{
                String result;
                long started=SystemClock.elapsedRealtime();
                try(org.saha.ai.core.SampledProcessMemory memory=new org.saha.ai.core.SampledProcessMemory(MainActivity::processPssKiB)){
                    started=SystemClock.elapsedRealtime();
                    result=LocalInference.run(this,liteRt,modelDirectory(liteRt),importedModel(liteRt),input);
                    result+="\n\nTotal cold trial time: "+String.format(java.util.Locale.ROOT,"%.1f",(SystemClock.elapsedRealtime()-started)/1000.0)+" s\n"+memory.finish();
                }
                catch(LocalInference.MemoryRefusal refusal){result=refusal.getMessage();}
                catch(Exception|LinkageError e){result="Local trial failed or was cancelled. No remote provider was contacted.";}
                final String output=result;runOnUiThread(()->{if(!isDestroyed()&&dialog.isShowing())response.setText(output);});
            },()->cancelNative(liteRt));
            if(localTask==null)response.setText("Another local task is in progress.");
        }));
        dialog.setOnDismissListener(d->{cancelTrial(liteRt);});
        dialog.show();
    }
    private void benchmarkChoice(){
        String[] labels={"llama.cpp","LiteRT-LM","MLC LLM (compatible package required)","Saved benchmark reports"};
        new AlertDialog.Builder(this).setTitle("Synthetic local quality benchmark")
            .setItems(labels,(d,w)->{
                if(w==3){savedBenchmarkReports();return;}
                if(w==2){Toast.makeText(this,"MLC package not connected. No results yet.",Toast.LENGTH_LONG).show();return;}
                boolean liteRt=w==1;
                if(!trialAvailable(liteRt)||!importedModel(liteRt).isFile()){
                    Toast.makeText(this,"A local trial APK and explicitly imported compatible model are required.",Toast.LENGTH_LONG).show();return;
                }
                benchmarkDialog(liteRt);
            }).setNegativeButton("Cancel",null).show();
    }
    private BenchmarkReports benchmarkReports(){return new BenchmarkReports(this);}
    private void savedBenchmarkReports(){
        var prefs=benchmarkReports();
        String[] names={"llama.cpp","LiteRT-LM"};
        String[] labels=new String[2];
        for(int i=0;i<2;i++)labels[i]=names[i]+(!prefs.latest(i==1).isBlank()?" • report saved":" • no completed report");
        new AlertDialog.Builder(this).setTitle("Saved synthetic comparison reports")
            .setItems(labels,(d,w)->{
                String report=prefs.latest(w==1);if(report.isBlank())report="No completed report yet. Run the benchmark with your explicitly imported model.";
                TextView view=text(report,14,INK);view.setTextIsSelectable(true);ScrollView scroll=new ScrollView(this);scroll.addView(view);
                var builder=new AlertDialog.Builder(this).setTitle(names[w]+" • latest saved report").setView(scroll).setPositiveButton("Close",null);
                if(!prefs.latest(w==1).isBlank())builder.setNeutralButton("Delete report",(x,y)->new AlertDialog.Builder(this).setTitle("Delete this benchmark report?").setMessage("Only this synthetic report is removed. Your model and memories are unchanged.").setPositiveButton("Delete",(z,a)->Toast.makeText(this,prefs.delete(w==1)?"Report deleted.":"Could not delete report.",Toast.LENGTH_SHORT).show()).setNegativeButton("Cancel",null).show());
                builder.show();
            }).setNegativeButton("Close",null).show();
    }
    private void benchmarkDialog(boolean liteRt){
        TextView output=new TextView(this);
        output.setText("Runs 10 synthetic questions only, in separate cold sessions. No personal data, no network, no actions. May take several minutes and use battery. English quality comes first; timing is end-to-end, not tokens per second.");
        output.setPadding(24,12,24,12);
        ScrollView scroll=new ScrollView(this);scroll.addView(output);
        AtomicBoolean stop=new AtomicBoolean(false);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Quality benchmark: "+(liteRt?"LiteRT-LM":"llama.cpp"))
            .setView(scroll).setPositiveButton("Run",null)
            .setNeutralButton("Stop",null).setNegativeButton("Close",null).create();
        dialog.setOnShowListener(d->{
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
                if(LocalJobs.busy()){output.setText("Another local task is running.");return;}
                stop.set(false);
                output.setText("Running synthetic questions locally. Stop at any time.");
                localTask=LocalJobs.submit(localTrialWorker,this,()->{
                    try{
                        File model=importedModel(liteRt);long bytes=model.length();
                        LocalInference.requireCapacity(this,model);
                        String fingerprint=EngineBenchmark.fingerprint(model,stop::get);
                        java.util.concurrent.atomic.AtomicReference<String> memoryRefusal=new java.util.concurrent.atomic.AtomicReference<>();
                        java.util.List<org.saha.ai.core.EngineBenchmark.Result> results;
                        String memoryReport;
                        try(org.saha.ai.core.SampledProcessMemory memory=new org.saha.ai.core.SampledProcessMemory(MainActivity::processPssKiB)){
                        results=EngineBenchmark.run(q->{
                            try{return LocalInference.run(this,liteRt,modelDirectory(liteRt),model,q);}
                            catch(LocalInference.MemoryRefusal refusal){memoryRefusal.set(refusal.getMessage());throw refusal;}
                        },SystemClock::elapsedRealtime,()->stop.get()||memoryRefusal.get()!=null);
                        memoryReport=memory.finish();
                        }
                        if(memoryRefusal.get()!=null){
                            String message=memoryRefusal.get()+" Benchmark stopped; previous report unchanged.";
                            runOnUiThread(()->{if(!isDestroyed()&&dialog.isShowing())output.setText(message);});return;
                        }
                        String report="Timestamp: "+java.time.Instant.now()+"; "+(liteRt?"LiteRT-LM":"llama.cpp")+"\nDevice: "+Build.MANUFACTURER+" "+Build.MODEL+"; Android "+Build.VERSION.RELEASE+"; model file: "+bytes+" bytes.\nModel SHA-256: "+fingerprint+"\n"+EngineBenchmark.report(results)+"\n"+memoryReport;
                        boolean completed=!stop.get()&&results.size()==EngineBenchmark.prompts().size();
                        boolean saved=benchmarkReports().saveCompleted(liteRt,report,completed);
                        String result=(completed?(saved?"Report saved locally.\n":"Report could not be saved.\n"):"Partial run not saved.\n")+report;
                        runOnUiThread(()->{if(!isDestroyed()&&dialog.isShowing())output.setText(result);});
                    }catch(LocalInference.MemoryRefusal refusal){runOnUiThread(()->{if(!isDestroyed()&&dialog.isShowing())output.setText(refusal.getMessage()+" Previous report unchanged.");});}
                    catch(Exception failure){runOnUiThread(()->{if(!isDestroyed()&&dialog.isShowing())output.setText(stop.get()?"Benchmark stopped; previous report unchanged.":"Could not identify the model or save the benchmark; previous report unchanged.");});}
                },()->{stop.set(true);cancelNative(liteRt);});
                if(localTask==null)output.setText("Another local task is in progress.");
            });
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{stop.set(true);cancelTrial(liteRt);output.setText("Stop requested; waiting for the current inference to exit.");});
        });
        dialog.setOnDismissListener(d->{stop.set(true);cancelTrial(liteRt);});
        dialog.show();
    }
    private void connectionDialog(){
        ConnectionSettings settings=new ConnectionSettings(this);
        LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);
        TextView warning=new TextView(this);
        warning.setText("Only explicit AI requests are sent to this HTTPS provider. You can optionally include recent AI turns for one request. No notes, device actions or audio history are attached. No provider is configured by default.");
        form.addView(warning);
        EditText endpoint=new EditText(this);endpoint.setHint("https://…/v1/chat/completions");endpoint.setText(settings.endpoint());form.addView(endpoint);
        EditText model=new EditText(this);model.setHint("Model identifier");model.setText(settings.model());form.addView(model);
        EditText token=new EditText(this);token.setHint("Bearer token (if required; re-enter to save)");token.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);form.addView(token);
        CheckBox managed=new CheckBox(this);managed.setText("Managed Saha endpoint (authentication required)");managed.setChecked(settings.managed());form.addView(managed);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Optional AI connection").setView(form)
            .setPositiveButton("Save",null).setNeutralButton("Disconnect",(d,w)->{settings.clear();refreshConnectionStatus();})
            .setNegativeButton("Cancel",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{
                if(!settings.save(endpoint.getText().toString(),model.getText().toString(),token.getText().toString(),managed.isChecked()))
                    throw new IllegalStateException();
                dialog.dismiss();refreshConnectionStatus();Toast.makeText(this,"Connection saved; not yet tested.",Toast.LENGTH_SHORT).show();
            }catch(Exception e){Toast.makeText(this,"Use a valid HTTPS endpoint, model and required token.",Toast.LENGTH_LONG).show();}
        }));dialog.show();
    }
    @Override public void onDestroy(){cancelComposerDictation(false);cancelLan();if(updater!=null)updater.close();if(dispatcher!=null)dispatcher.close();localChatCancelled=true;LocalJobs.cancel(this);localTrialWorker.shutdown();backupWorker.shutdown();super.onDestroy();}
    @Override public void onResume(){ super.onResume(); ReminderReceiver.restore(this);refreshConnectionStatus();refreshSummary(); }
    private void button(LinearLayout root,String label,Runnable action){
        Button b=new Button(this); b.setText(label);styleButton(b,false);
        b.setOnClickListener(v->action.run()); LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(dp(3),dp(3),dp(3),dp(3));root.addView(b,lp);
    }
}

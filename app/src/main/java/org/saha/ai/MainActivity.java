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

public class MainActivity extends Activity {
    private CommandEngine engine;
    private AssistantDispatcher dispatcher;
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        ReminderReceiver.ensureChannel(this);
        engine = new CommandEngine(new LocalStore(this),
                ReminderReceiver.actions(this), Clock.systemDefaultZone(),new AndroidActions(this));
        dispatcher=new AssistantDispatcher(this,engine);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int padding = (int)(24 * getResources().getDisplayMetrics().density);
        root.setPadding(padding,padding,padding,padding);
        root.setOnApplyWindowInsetsListener((v,insets)->{
            if(Build.VERSION.SDK_INT>=30){
                android.graphics.Insets sys=insets.getInsets(WindowInsets.Type.systemBars());
                v.setPadding(padding+sys.left,padding+sys.top,padding+sys.right,padding+sys.bottom);
            }
            return insets;
        });
        root.setBackgroundColor(0xfff2f8f6);
        TextView title = new TextView(this); title.setText("Saha AI"); title.setTextSize(32);
        root.addView(title);
        TextView info = new TextView(this);
        info.setText("Your personal assistant • development build\nTap the floating button to speak. Notes stay on this device. Android battery saving may delay reminders. Optional AI sends only commands explicitly starting with ask AI.");
        root.addView(info);
        button(root,"1. Allow floating button",() -> startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:"+getPackageName()))));
        button(root,"2. Allow voice & notifications",() -> {
            if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS}, 10);
            else requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 10);
        });
        button(root,"3. Enable exact reminders",() -> {
            if (Build.VERSION.SDK_INT >= 31) startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:"+getPackageName())));
            else Toast.makeText(this,"Exact alarms supported",Toast.LENGTH_SHORT).show();
        });
        button(root,"Start floating assistant",() -> {
            if (!Settings.canDrawOverlays(this) || checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED) {
                Toast.makeText(this,"Allow floating button and microphone first",Toast.LENGTH_LONG).show(); return;
            }
            startForegroundService(new Intent(this,FloatingService.class));
        });
        button(root,"Stop floating assistant",() -> stopService(new Intent(this,FloatingService.class)));
        EditText command = new EditText(this); command.setHint("note buy carrots 1 kg"); root.addView(command);
        TextView result = new TextView(this);
        button(root,"Run typed command",() -> {
            result.setText("Working…");
            dispatcher.dispatch(command.getText().toString(),result::setText);
        });
        root.addView(result);
        button(root,"View local notes and shopping list",()-> {
            LocalStore store=new LocalStore(this);
            String notes=String.join("\n",store.read("notes")), shopping=String.join("\n",store.read("shopping"));
            TextView details=new TextView(this);details.setText("Notes:\n"+notes+"\n\nShopping:\n"+shopping);
            ScrollView list=new ScrollView(this);list.addView(details);
            new AlertDialog.Builder(this).setTitle("Local data").setView(list).setPositiveButton("Close",null).show();
        });
        button(root,"Clear notes and shopping list",()->new AlertDialog.Builder(this)
            .setTitle("Clear local notes and shopping list?")
            .setMessage("This deletes saved notes and shopping items on this phone. Reminders are not changed.")
            .setPositiveButton("Clear",(d,w)->{
                boolean removed=new LocalStore(this).clearNotesAndShopping();
                Toast.makeText(this,removed?"Local notes and shopping list cleared.":"Could not clear saved data.",Toast.LENGTH_SHORT).show();
            }).setNegativeButton("Cancel",null).show());
        button(root,"Command examples",()->{
            TextView help=new TextView(this);
            help.setText("Notes and lists\n• note buy milk 1 litre\n• shopping carrots 1 kg\n• read notes\n• shopping list\n\nReminders and Clock\n• remind me tomorrow at 16:20 and 16:25 to meeting\n• cancel reminder tomorrow at 16:20\n• read reminders\n• alarm at 7:30 am wake up\n• show alarms\n\nKannada examples\n• ನೋಟ್ ಮಾಡು ಹಾಲು\n• ರಿಮೈಂಡರ್ ಹಾಕು ನಾಳೆ ೧೬:೨೦ಕ್ಕೆ ಮೀಟಿಂಗ್\n\nNative app handoffs\n• calendar event tomorrow 09:00 to 09:30 lecture\n• draft WhatsApp hello\n• read WhatsApp (optional notification access only)\n\nAI\n• ask AI explain this (only with a configured provider)\n\nAndroid battery saving may delay reminders. Clock, calendar and WhatsApp handoffs must be checked in the destination app.");
            help.setPadding(24,12,24,12);
            ScrollView list=new ScrollView(this);list.addView(help);
            new AlertDialog.Builder(this).setTitle("Saha command examples").setView(list).setPositiveButton("Close",null).show();
        });
        button(root,"Voice language",this::voiceDialog);
        button(root,"WhatsApp notification access",this::notificationAccessDialog);
        button(root,"Local AI engine options (evaluation)",this::localEngineDialog);
        button(root,"AI connection settings (HTTPS)",this::connectionDialog);
        ScrollView scroll = new ScrollView(this); scroll.addView(root); setContentView(scroll);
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
    private void notificationAccessDialog(){
        new AlertDialog.Builder(this).setTitle("Optional WhatsApp notification access")
            .setMessage("Android's notification-access permission is broad. Saha only reads active WhatsApp notifications when you explicitly ask; it does not store or send them. It cannot read chat history. You can revoke access here at any time.")
            .setPositiveButton("Open Android settings",(d,w)->startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)))
            .setNegativeButton("Cancel",null).show();
    }
    private void localEngineDialog(){
        LocalEnginePreferences prefs=new LocalEnginePreferences(this);
        LocalEngineCandidate[] candidates=LocalEngineCandidate.values();
        int[] selected={prefs.selected().ordinal()};
        LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);
        TextView info=new TextView(this);info.setText("Choose a candidate to evaluate. The three runtimes are not integrated yet, and this choice does not change any active HTTPS connection or download a model.");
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
                boolean saved=prefs.save(candidates[selected[0]]);
                Toast.makeText(this,saved?"Trial choice saved. Runtime not connected.":"Could not save trial choice.",Toast.LENGTH_LONG).show();
            }).setNegativeButton("Cancel",null).show();
    }
    private void connectionDialog(){
        ConnectionSettings settings=new ConnectionSettings(this);
        LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);
        TextView warning=new TextView(this);
        warning.setText("Only explicit ‘ask AI’ questions are sent to this HTTPS provider. No notes or audio history are attached. No provider configured by default.");
        form.addView(warning);
        EditText endpoint=new EditText(this);endpoint.setHint("https://…/v1/chat/completions");endpoint.setText(settings.endpoint());form.addView(endpoint);
        EditText model=new EditText(this);model.setHint("Model identifier");model.setText(settings.model());form.addView(model);
        EditText token=new EditText(this);token.setHint("Bearer token (if required; re-enter to save)");token.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);form.addView(token);
        CheckBox managed=new CheckBox(this);managed.setText("Managed Saha endpoint (authentication required)");managed.setChecked(settings.managed());form.addView(managed);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Optional AI connection").setView(form)
            .setPositiveButton("Save",null).setNeutralButton("Disconnect",(d,w)->settings.clear())
            .setNegativeButton("Cancel",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{
                if(!settings.save(endpoint.getText().toString(),model.getText().toString(),token.getText().toString(),managed.isChecked()))
                    throw new IllegalStateException();
                dialog.dismiss();Toast.makeText(this,"Connection saved; not yet tested.",Toast.LENGTH_SHORT).show();
            }catch(Exception e){Toast.makeText(this,"Use a valid HTTPS endpoint, model and required token.",Toast.LENGTH_LONG).show();}
        }));dialog.show();
    }
    @Override public void onDestroy(){if(dispatcher!=null)dispatcher.close();super.onDestroy();}
    @Override public void onResume(){ super.onResume(); ReminderReceiver.restore(this); }
    private void button(LinearLayout root,String label,Runnable action){
        Button b=new Button(this); b.setText(label); b.setAllCaps(false);
        b.setOnClickListener(v->action.run()); root.addView(b);
    }
}

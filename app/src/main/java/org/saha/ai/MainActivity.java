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
        root.setBackgroundColor(0xfff2f8f6);
        TextView title = new TextView(this); title.setText("Saha AI"); title.setTextSize(32);
        root.addView(title);
        TextView info = new TextView(this);
        info.setText("Your personal assistant • development build\nTap the floating button to speak. Notes stay on this device. Optional AI sends only commands explicitly starting with ask AI.");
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
        button(root,"AI connection settings",this::connectionDialog);
        ScrollView scroll = new ScrollView(this); scroll.addView(root); setContentView(scroll);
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

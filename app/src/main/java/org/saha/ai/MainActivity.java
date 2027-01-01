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
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        ReminderReceiver.ensureChannel(this);
        engine = new CommandEngine(new LocalStore(this),
                (message,when) -> ReminderReceiver.schedule(this,message,when), Clock.systemDefaultZone());
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int padding = (int)(24 * getResources().getDisplayMetrics().density);
        root.setPadding(padding,padding,padding,padding);
        root.setBackgroundColor(0xfff2f8f6);
        TextView title = new TextView(this); title.setText("Saha AI"); title.setTextSize(32);
        root.addView(title);
        TextView info = new TextView(this);
        info.setText("Your personal assistant • development build\nTap the floating button to speak. Notes stay on this device. No cloud AI connected yet.");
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
        button(root,"Run typed command",() -> result.setText(engine.handle(command.getText().toString())));
        root.addView(result);
        ScrollView scroll = new ScrollView(this); scroll.addView(root); setContentView(scroll);
    }
    @Override public void onResume(){ super.onResume(); ReminderReceiver.restore(this); }
    private void button(LinearLayout root,String label,Runnable action){
        Button b=new Button(this); b.setText(label); b.setAllCaps(false);
        b.setOnClickListener(v->action.run()); root.addView(b);
    }
}

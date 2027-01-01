package org.saha.ai;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import java.util.UUID;

/** Minimal platform instrumentation for a clean, synthetic emulator; no personal account or AI. */
public class SahaSmokeRunner extends Instrumentation {
    private int checks;
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    private void check(boolean condition,String message){
        if(!condition)throw new AssertionError(message);checks++;
    }
    private View find(View root,java.util.function.Predicate<View> predicate){
        if(predicate.test(root))return root;
        if(root instanceof ViewGroup group)
            for(int i=0;i<group.getChildCount();i++){View result=find(group.getChildAt(i),predicate);if(result!=null)return result;}
        return null;
    }
    private boolean hasText(Activity a,String value){
        return find(a.getWindow().getDecorView(),v->v instanceof TextView t && t.getText().toString().contains(value))!=null;
    }
    private void command(Activity a,String value){
        View root=a.getWindow().getDecorView();
        EditText input=(EditText)find(root,v->v instanceof EditText);
        Button submit=(Button)find(root,v->v instanceof Button b && b.getText().toString().equals("Run typed command"));
        check(input!=null&&submit!=null,"typed command controls exist");
        input.setText(value);submit.performClick();
    }
    @Override public void onStart(){
        Bundle result=new Bundle();
        Activity first=null,second=null;
        try{
            Context target=getTargetContext();
            // Never execute the synthetic smoke suite on an ordinary user's physical device.
            if(!android.os.Build.FINGERPRINT.contains("generic")&&!android.os.Build.FINGERPRINT.contains("sdk_gphone"))
                throw new IllegalStateException("This smoke runner requires an Android emulator.");
            String note="smoke-"+UUID.randomUUID();
            Intent launch=new Intent(Intent.ACTION_MAIN).setClassName(target.getPackageName(),"org.saha.ai.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            first=startActivitySync(launch);waitForIdleSync();final Activity a=first;
            runOnMainSync(()->{
                check(hasText(a,"Saha AI"),"app launched");
                check(hasText(a,"Start floating assistant"),"overlay start present");
                command(a,"note "+note);check(hasText(a,"I noted: "+note),"note saved and confirmed");
                command(a,"read notes");check(hasText(a,note),"note recalled");
                command(a,"ask ai synthetic question");check(hasText(a,"AI is not connected"),"AI disabled by default");
                command(a,"read whatsapp");check(hasText(a,"not enabled"),"WhatsApp access disabled by default");
                command(a,"remind me 25:00 invalid");check(hasText(a,"invalid"),"bad reminder rejected");
            });
            runOnMainSync(a::finish);waitForIdleSync();first=null;
            second=startActivitySync(launch);waitForIdleSync();final Activity b=second;
            runOnMainSync(()->{command(b,"read notes");check(hasText(b,note),"note persists after activity restart");});
            result.putString("stream","\nSAHA_SMOKE_PASS "+checks+" checks\n");
            finish(Activity.RESULT_OK,result);
        }catch(Throwable error){
            result.putString("stream","\nSAHA_SMOKE_FAIL "+error.getClass().getSimpleName()+": "+error.getMessage()+"\n");
            finish(Activity.RESULT_CANCELED,result);
        }finally{
            final Activity a=first,b=second;
            runOnMainSync(()->{if(a!=null)a.finish();if(b!=null)b.finish();});
        }
    }
}

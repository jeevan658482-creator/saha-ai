package org.saha.ai;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import java.util.concurrent.*;
import java.util.function.Consumer;
import org.saha.ai.core.*;

final class AssistantDispatcher implements AutoCloseable {
    private final CommandEngine commands;
    private final ConnectionSettings connection;
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private Future<?> pending;
    private volatile boolean closed;
    AssistantDispatcher(Context context,CommandEngine commands){this.commands=commands;connection=new ConnectionSettings(context);}
    void dispatch(String command,Consumer<String> result){
        if(closed)return;
        String question=EndpointPolicy.explicitQuestion(command==null||command.length()>2000?command:CommandEngine.stripGreeting(command));
        if(question==null){result.accept(commands.handle(command));return;}
        askQuestion(question,result);
    }
    void askQuestion(String question,Consumer<String> result){
        if(closed)return;
        if(question==null||question.isBlank()||question.length()>2000){result.accept("Enter a question of up to 2,000 characters.");return;}
        if(!connection.isEnabled()){result.accept("AI is not connected. Set a connection first. Notes and reminders still work.");return;}
        if(pending!=null&&!pending.isDone()){result.accept("An AI question is already in progress.");return;}
        pending=io.submit(()->{
            String answer;
            try{
                EngineProvider provider=connection.provider();
                answer=provider==null?"AI is disconnected.":provider.respond(question);
            }catch(Exception e){answer="AI connection failed. No other provider was contacted.";}
            final String response=answer;
            main.post(()->{if(!closed)result.accept(response);});
        });
    }
    @Override public void close(){closed=true;if(pending!=null)pending.cancel(true);io.shutdownNow();}
}

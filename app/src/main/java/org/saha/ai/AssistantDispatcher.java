package org.saha.ai;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.util.List;
import org.saha.ai.core.*;

final class AssistantDispatcher implements AutoCloseable {
    private final CommandEngine commands;
    private final ConnectionSettings connection;
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private Future<?> pending;
    private RequestCancellation active;
    private volatile boolean closed;
    AssistantDispatcher(Context context,CommandEngine commands){this.commands=commands;connection=new ConnectionSettings(context);}
    void dispatch(String command,Consumer<String> result){
        if(closed)return;
        String question=EndpointPolicy.explicitQuestion(command==null||command.length()>2000?command:DirectCommand.normalize(CommandEngine.stripGreeting(command)));
        if(question==null){result.accept(commands.handle(command));return;}
        askQuestion(question,result);
    }
    void askQuestion(String question,Consumer<String> result){
        askQuestion(question,List.of(),false,result);
    }
    void askQuestion(String question,List<ConversationContext.Turn> past,boolean approved,Consumer<String> result){
        if(closed)return;
        if(question==null||question.isBlank()||question.length()>2000){result.accept("Enter a question of up to 2,000 characters.");return;}
        if(!connection.isEnabled()){result.accept("AI is not connected. Set a connection first. Notes and reminders still work.");return;}
        if(active!=null){result.accept("An AI question is already in progress.");return;}
        final String revision=connection.revision();
        final var messages=ConversationContext.build(question,past,approved);
        RequestCancellation request=new RequestCancellation();active=request;
        pending=io.submit(()->{
            String answer;
            boolean verified=false;
            try{
                if(request.cancelled())return;
                EngineProvider provider=connection.provider();
                if(provider instanceof HttpsEngineProvider https && revision.equals(connection.revision())){
                    var reply=https.respondWithContext(messages,request);answer=reply.text();verified=reply.verified();
                }else answer="AI connection changed. Submit the question again.";
            }catch(Exception e){answer="AI connection failed. No other provider was contacted.";}
            final String response=answer;final boolean success=verified;
            main.post(()->{
                if(closed||active!=request||request.cancelled())return;
                active=null;pending=null;
                connection.recordResult(revision,success);
                result.accept(response);
            });
        });
    }
    /** Called on the UI thread; suppress any late result even if the provider has already received the request. */
    boolean isBusy(){return active!=null;}
    boolean cancelPending(){
        if(active==null)return false;
        RequestCancellation request=active;active=null;
        Runnable abort=request.cancel();
        if(pending!=null){pending.cancel(true);pending=null;}
        if(abort!=null){
            Thread closer=new Thread(()->{try{abort.run();}catch(RuntimeException ignored){}},"saha-https-stop");
            closer.setDaemon(true);closer.start();
        }
        return true;
    }
    @Override public void close(){closed=true;cancelPending();io.shutdownNow();}
}

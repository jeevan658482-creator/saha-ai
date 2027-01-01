package org.saha.ai.trial;

import ai.mlc.mlcllm.JSONFFIEngine;
import android.os.Looper;
import org.json.*;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Experimental direct JSON FFI adapter for a separately generated, owner-approved
 * MLC package. No model URLs, tools, history or raw response logging. Not wired into Saha.
 */
public final class MlcTrial {
    private MlcTrial(){}
    private static final AtomicBoolean busy=new AtomicBoolean(false);
    public static String infer(File privateModelRoot,File selectedDirectory,String packedModelLib,String question) throws Exception{
        if(Looper.myLooper()==Looper.getMainLooper())throw new IllegalStateException("Use a background worker.");
        if(question==null||question.trim().isEmpty()||question.getBytes(StandardCharsets.UTF_8).length>8192)
            throw new IllegalArgumentException("Invalid trial question.");
        File model=selectedDirectory.getCanonicalFile();
        if(!privateModelRoot.getCanonicalFile().equals(model.getParentFile())||!model.isDirectory()||
            !new File(model,"mlc-chat-config.json").isFile()||!new File(model,"tensor-cache.json").isFile())
            throw new IllegalArgumentException("Select an imported local MLC model directory.");
        if(packedModelLib==null||!packedModelLib.matches("[A-Za-z0-9_]{1,128}"))
            throw new IllegalArgumentException("Supply the compiled model library identifier.");
        if(!busy.compareAndSet(false,true))throw new IllegalStateException("A local trial is already running.");
        JSONFFIEngine engine=null;
        Thread worker=null,streamer=null;
        AtomicBoolean overflow=new AtomicBoolean(false);
        ArrayBlockingQueue<String> events=new ArrayBlockingQueue<>(128);
        try {
            engine=new JSONFFIEngine();
            final JSONFFIEngine runtime=engine;
            runtime.initBackgroundEngine(json->{if(json!=null&&!events.offer(json))overflow.set(true);});
            worker=new Thread(runtime::runBackgroundLoop,"saha-mlc-engine");
            streamer=new Thread(runtime::runBackgroundStreamBackLoop,"saha-mlc-stream");
            worker.start();streamer.start();
            JSONObject config=new JSONObject().put("model",model.getAbsolutePath())
                .put("model_lib","system://"+packedModelLib).put("mode","interactive");
            runtime.reload(config.toString());
            String requestId=UUID.randomUUID().toString();
            JSONObject request=new JSONObject().put("messages",new JSONArray().put(new JSONObject()
                .put("role","user").put("content",question))).put("max_tokens",96).put("n",1)
                .put("temperature",0.0).put("stream",true)
                .put("stream_options",new JSONObject().put("include_usage",true));
            runtime.chatCompletion(request.toString(),requestId);
            StringBuilder answer=new StringBuilder();
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(60);
            boolean finished=false;
            while(!finished&&System.nanoTime()<deadline){
                if(overflow.get()||Thread.currentThread().isInterrupted())throw new IllegalStateException("Trial interrupted.");
                String payload=events.poll(250,TimeUnit.MILLISECONDS);
                if(payload==null)continue;
                JSONArray responses=new JSONArray(payload);
                for(int i=0;i<responses.length();i++){
                    JSONObject event=responses.getJSONObject(i);
                    if(!requestId.equals(event.optString("id")))continue;
                    JSONArray choices=event.optJSONArray("choices");
                    if(choices!=null)for(int n=0;n<choices.length();n++){
                        JSONObject choice=choices.getJSONObject(n),delta=choice.optJSONObject("delta");
                        if(delta!=null){
                            Object content=delta.opt("content");
                            if(content instanceof String)answer.append((String)content);
                        }
                        if(choice.has("finish_reason")&&!choice.isNull("finish_reason"))finished=true;
                    }
                    if(event.has("usage")&&!event.isNull("usage"))finished=true;
                }
                if(answer.length()>32768)throw new IllegalStateException("Trial output exceeded limit.");
            }
            if(!finished||answer.toString().trim().isEmpty())throw new IllegalStateException("Local trial did not complete.");
            return answer.toString();
        }finally{
            // Native lifecycle behavior must be confirmed on a real supported device before enablement.
            if(engine!=null){
                try{engine.unload();}catch(Exception ignored){}
                try{engine.exitBackgroundLoop();}catch(Exception ignored){}
            }
            try{if(worker!=null)worker.join(2000);if(streamer!=null)streamer.join(2000);}
            finally{if((worker==null||!worker.isAlive())&&(streamer==null||!streamer.isAlive()))busy.set(false);}
        }
    }
}

package org.saha.ai;

import java.net.URI;
import javax.net.ssl.HttpsURLConnection;
import java.io.*;
import java.nio.charset.StandardCharsets;
import org.json.*;
import org.saha.ai.core.EngineProvider;
import org.saha.ai.core.EndpointPolicy;
import org.saha.ai.core.ConversationContext;
import java.util.List;

final class HttpsEngineProvider implements EngineProvider {
    private final URI endpoint;
    private final String model,token;
    private final Edition edition;
    HttpsEngineProvider(String endpoint,String model,String token,Edition edition){
        this.endpoint=EndpointPolicy.validate(endpoint);this.model=model;this.token=token;this.edition=edition;
    }
    public Edition edition(){return edition;}
    public String modelName(){return model;}
    record Reply(String text,boolean verified){}
    public String respond(String question) throws Exception{
        return respondWithContext(ConversationContext.build(question,List.of(),false)).text();
    }
    Reply respondWithContext(List<ConversationContext.Message> messages) throws Exception{
        return respondWithContext(messages,new org.saha.ai.core.RequestCancellation());
    }
    Reply respondWithContext(List<ConversationContext.Message> messages,org.saha.ai.core.RequestCancellation request) throws Exception{
        if(messages==null||messages.isEmpty()||messages.size()>9)throw new IllegalArgumentException("Invalid messages.");
        if(request.cancelled())throw new java.io.InterruptedIOException("Request stopped");
        HttpsURLConnection conn=(HttpsURLConnection)endpoint.toURL().openConnection();
        if(!request.attach(conn::disconnect)){conn.disconnect();throw new java.io.InterruptedIOException("Request stopped");}
        try{
        conn.setInstanceFollowRedirects(false);
        conn.setConnectTimeout(10000);conn.setReadTimeout(30000);
        conn.setRequestMethod("POST");conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type","application/json");
        if(!token.isEmpty())conn.setRequestProperty("Authorization","Bearer "+token);
            JSONArray turns=new JSONArray();
            for(ConversationContext.Message message:messages)
                turns.put(new JSONObject().put("role",message.role()).put("content",message.text()));
            JSONObject payload=new JSONObject().put("model",model).put("max_tokens",512).put("stream",false).put("messages",turns);
            byte[] bytes=payload.toString().getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(bytes.length);
            if(request.cancelled())throw new java.io.InterruptedIOException("Request stopped");
            try(OutputStream out=conn.getOutputStream()){
                if(request.cancelled())throw new java.io.InterruptedIOException("Request stopped");
                out.write(bytes);
            }
            int code=conn.getResponseCode();
            if(code==429)return new Reply("AI usage limit reached. Local notes and reminders still work.",false);
            if(code!=200)return new Reply("AI connection unavailable (HTTP "+code+"). No other provider was used.",false);
            try(InputStream in=conn.getInputStream();ByteArrayOutputStream body=new ByteArrayOutputStream()){
                byte[] chunk=new byte[4096];int len;
                while((len=in.read(chunk))!=-1){
                    if(request.cancelled())throw new java.io.InterruptedIOException("Request stopped");
                    if(body.size()+len>131072)throw new IOException("Response too large");
                    body.write(chunk,0,len);
                }
                String answer=new JSONObject(body.toString("UTF-8")).getJSONArray("choices")
                    .getJSONObject(0).getJSONObject("message").getString("content");
                return answer.trim().isEmpty()?new Reply("The AI returned no answer.",false):new Reply(answer,true);
            }
        }finally{request.detach();conn.disconnect();}
    }
}

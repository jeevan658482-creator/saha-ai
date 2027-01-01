package org.saha.ai;

import java.net.URI;
import javax.net.ssl.HttpsURLConnection;
import java.io.*;
import java.nio.charset.StandardCharsets;
import org.json.*;
import org.saha.ai.core.EngineProvider;
import org.saha.ai.core.EndpointPolicy;

final class HttpsEngineProvider implements EngineProvider {
    private final URI endpoint;
    private final String model,token;
    private final Edition edition;
    HttpsEngineProvider(String endpoint,String model,String token,Edition edition){
        this.endpoint=EndpointPolicy.validate(endpoint);this.model=model;this.token=token;this.edition=edition;
    }
    public Edition edition(){return edition;}
    public String modelName(){return model;}
    public String respond(String question) throws Exception{
        if(question==null||question.trim().isEmpty()||question.length()>2000)throw new IllegalArgumentException("Question too long or empty.");
        HttpsURLConnection conn=(HttpsURLConnection)endpoint.toURL().openConnection();
        conn.setInstanceFollowRedirects(false);
        conn.setConnectTimeout(10000);conn.setReadTimeout(30000);
        conn.setRequestMethod("POST");conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type","application/json");
        if(!token.isEmpty())conn.setRequestProperty("Authorization","Bearer "+token);
        try{
            JSONObject payload=new JSONObject().put("model",model).put("max_tokens",512).put("stream",false)
                .put("messages",new JSONArray().put(new JSONObject().put("role","user").put("content",question)));
            byte[] bytes=payload.toString().getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(bytes.length);
            try(OutputStream out=conn.getOutputStream()){out.write(bytes);}
            int code=conn.getResponseCode();
            if(code==429)return "AI usage limit reached. Local notes and reminders still work.";
            if(code!=200)return "AI connection unavailable (HTTP "+code+"). No other provider was used.";
            try(InputStream in=conn.getInputStream();ByteArrayOutputStream body=new ByteArrayOutputStream()){
                byte[] chunk=new byte[4096];int len;
                while((len=in.read(chunk))!=-1){
                    if(body.size()+len>131072)throw new IOException("Response too large");
                    body.write(chunk,0,len);
                }
                String answer=new JSONObject(body.toString("UTF-8")).getJSONArray("choices")
                    .getJSONObject(0).getJSONObject("message").getString("content");
                return answer.trim().isEmpty()?"The AI returned no answer.":answer;
            }
        }finally{conn.disconnect();}
    }
}

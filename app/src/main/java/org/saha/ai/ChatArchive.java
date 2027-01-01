package org.saha.ai;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Local-only, bounded history of explicit AI questions. Never stores tool/notification output. */
final class ChatArchive {
    record Turn(String question,String answer,long timestamp,String source) {}
    record Session(String id,String title,long updated,List<Turn> turns) {}
    private static final int MAX_SESSIONS=20,MAX_TURNS=30,MAX_ANSWER=8192;
    private final SharedPreferences prefs;
    ChatArchive(Context context){prefs=context.getSharedPreferences("saha_chat_private",Context.MODE_PRIVATE);}
    synchronized String current(){
        String id=prefs.getString("current","");
        if(!id.isEmpty())return id;
        return newChat();
    }
    synchronized String newChat(){
        String id=UUID.randomUUID().toString();
        return prefs.edit().putString("current",id).commit()?id:"";
    }
    synchronized boolean select(String id){
        if(id==null||id.isEmpty()||sessions().stream().noneMatch(s->s.id().equals(id)))return false;
        return prefs.edit().putString("current",id).commit();
    }
    synchronized List<Session> sessions(){
        List<Session> out=new ArrayList<>();
        try{
            JSONArray array=new JSONArray(prefs.getString("sessions","[]"));
            for(int i=0;i<array.length()&&out.size()<MAX_SESSIONS;i++){
                JSONObject obj=array.getJSONObject(i);JSONArray raw=obj.getJSONArray("turns");
                List<Turn> turns=new ArrayList<>();
                for(int j=Math.max(0,raw.length()-MAX_TURNS);j<raw.length();j++){
                    JSONObject t=raw.getJSONObject(j);
                    turns.add(new Turn(t.getString("question"),t.getString("answer"),t.getLong("timestamp"),t.optString("source","AI")));
                }
                out.add(new Session(obj.getString("id"),obj.getString("title"),obj.getLong("updated"),List.copyOf(turns)));
            }
        }catch(Exception ignored){}
        return List.copyOf(out);
    }
    synchronized Session session(String id){
        for(Session s:sessions())if(s.id().equals(id))return s;
        return new Session(id,"New chat",0,List.of());
    }
    synchronized boolean append(String id,String question,String answer){return append(id,question,answer,"AI");}
    synchronized boolean append(String id,String question,String answer,String source){
        if(id==null||id.isEmpty()||question==null||question.isBlank()||question.length()>2000||answer==null)return false;
        try{
            List<Session> sessions=new ArrayList<>(sessions());
            Session old=session(id);
            List<Turn> turns=new ArrayList<>(old.turns());
            long now=System.currentTimeMillis();
            turns.add(new Turn(question,answer.length()>MAX_ANSWER?answer.substring(0,MAX_ANSWER)+"…":answer,now,("Local".equals(source)||"HTTPS".equals(source))?source:"AI"));
            if(turns.size()>MAX_TURNS)turns.remove(0);
            String title=old.turns().isEmpty()?question.replaceAll("\\s+"," ").trim():old.title();
            if(title.length()>56)title=title.substring(0,56)+"…";
            sessions.removeIf(s->s.id().equals(id));
            sessions.add(0,new Session(id,title,now,List.copyOf(turns)));
            return write(sessions);
        }catch(Exception e){return false;}
    }
    synchronized List<Session> search(String query){
        if(!org.saha.ai.core.ChatSearch.validQuery(query))return List.of();
        List<Session> found=new ArrayList<>();
        for(Session session:sessions()){
            List<String> fields=new ArrayList<>();fields.add(session.title());
            for(Turn turn:session.turns()){fields.add(turn.question());fields.add(turn.answer());}
            if(org.saha.ai.core.ChatSearch.matches(query,fields))found.add(session);
        }
        return List.copyOf(found);
    }
    synchronized boolean rename(String id,String title){
        final String clean;
        try{clean=org.saha.ai.core.ChatSearch.validateTitle(title);}catch(IllegalArgumentException e){return false;}
        List<Session> rows=new ArrayList<>(sessions());
        for(int i=0;i<rows.size();i++){
            Session old=rows.get(i);
            if(old.id().equals(id)){
                rows.set(i,new Session(old.id(),clean,old.updated(),old.turns()));
                return write(rows);
            }
        }
        return false;
    }
    synchronized boolean delete(String id){
        List<Session> sessions=new ArrayList<>(sessions());
        sessions.removeIf(s->s.id().equals(id));
        return write(sessions);
    }
    synchronized boolean clear(){return prefs.edit().clear().commit();}
    private boolean write(List<Session> sessions){
        try{
            JSONArray arr=new JSONArray();
            for(Session s:sessions.subList(0,Math.min(MAX_SESSIONS,sessions.size()))){
                JSONArray turns=new JSONArray();
                for(Turn t:s.turns())turns.put(new JSONObject().put("question",t.question()).put("answer",t.answer()).put("timestamp",t.timestamp()).put("source",t.source()));
                arr.put(new JSONObject().put("id",s.id()).put("title",s.title()).put("updated",s.updated()).put("turns",turns));
            }
            return prefs.edit().putString("sessions",arr.toString()).commit();
        }catch(Exception e){return false;}
    }
}

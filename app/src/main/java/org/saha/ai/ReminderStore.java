package org.saha.ai;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONObject;
import java.time.*;
import java.util.Objects;
import java.util.ArrayList;
import java.util.List;

/** Private, persistent reminder records. IDs identify alarms without exposing notes to other apps. */
final class ReminderStore {
    static final class Record {
        final String id,message; final Instant when;
        final LocalTime dailyTime; final ZoneId dailyZone;
        Record(String id,String message,Instant when){this(id,message,when,null,null);}
        Record(String id,String message,Instant when,LocalTime dailyTime,ZoneId dailyZone){
            if((dailyTime==null)!=(dailyZone==null))throw new IllegalArgumentException("Incomplete recurrence.");
            this.id=id;this.message=message;this.when=when;this.dailyTime=dailyTime;this.dailyZone=dailyZone;
        }
        boolean daily(){return dailyTime!=null;}
        boolean matches(Record other){return other!=null&&id.equals(other.id)&&message.equals(other.message)&&when.equals(other.when)&&Objects.equals(dailyTime,other.dailyTime)&&Objects.equals(dailyZone,other.dailyZone);}
        String recurrence(){return daily()?" • Daily "+dailyTime+" ("+dailyZone+")":"";}
        JSONObject json()throws org.json.JSONException{
            JSONObject obj=new JSONObject();obj.put("message",message);obj.put("when",when.toEpochMilli());
            if(daily()){obj.put("dailyTime",dailyTime.toString());obj.put("dailyZone",dailyZone.getId());}return obj;
        }
    }
    private final SharedPreferences prefs;
    ReminderStore(Context c){prefs=c.getSharedPreferences("saha_reminders_private",Context.MODE_PRIVATE);}
    boolean put(Record r){
        try{
            JSONObject obj=r.json();
            return prefs.edit().putString(r.id,obj.toString()).commit();
        }catch(Exception e){return false;}
    }
    Record get(String id){
        if(id==null)return null;
        try{
            JSONObject obj=new JSONObject(prefs.getString(id,""));
            return obj.has("dailyTime")||obj.has("dailyZone")?new Record(id,obj.getString("message"),Instant.ofEpochMilli(obj.getLong("when")),LocalTime.parse(obj.getString("dailyTime")),ZoneId.of(obj.getString("dailyZone"))):new Record(id,obj.getString("message"),Instant.ofEpochMilli(obj.getLong("when")));
        }catch(Exception e){return null;}
    }
    /** Single preference transaction replaces only the reviewed record. Caller holds the receiver lock. */
    boolean replace(Record expected,Record replacement){
        Record current=get(expected.id);
        if(current==null||!current.matches(expected)||get(replacement.id)!=null)return false;
        try{
            JSONObject obj=replacement.json();
            return prefs.edit().remove(expected.id).putString(replacement.id,obj.toString()).commit();
        }catch(Exception e){return false;}
    }
    /** Best-effort atomic rollback if persistence reported failure after in-memory mutation. */
    boolean restoreOriginal(Record original,String replacementId){
        try{
            JSONObject obj=original.json();
            return prefs.edit().remove(replacementId).putString(original.id,obj.toString()).commit();
        }catch(Exception e){return false;}
    }
    boolean remove(String id){return prefs.edit().remove(id).commit();}
    List<Record> all(){
        List<Record> result=new ArrayList<>();
        for(String id:prefs.getAll().keySet()){Record r=get(id);if(r!=null)result.add(r);}
        return result;
    }
}

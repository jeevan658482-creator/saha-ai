package org.saha.ai;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONObject;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Private, persistent reminder records. IDs identify alarms without exposing notes to other apps. */
final class ReminderStore {
    static final class Record {
        final String id,message; final Instant when;
        Record(String id,String message,Instant when){this.id=id;this.message=message;this.when=when;}
    }
    private final SharedPreferences prefs;
    ReminderStore(Context c){prefs=c.getSharedPreferences("saha_reminders_private",Context.MODE_PRIVATE);}
    boolean put(Record r){
        try{
            JSONObject obj=new JSONObject();
            obj.put("message",r.message);obj.put("when",r.when.toEpochMilli());
            return prefs.edit().putString(r.id,obj.toString()).commit();
        }catch(Exception e){return false;}
    }
    Record get(String id){
        if(id==null)return null;
        try{
            JSONObject obj=new JSONObject(prefs.getString(id,""));
            return new Record(id,obj.getString("message"),Instant.ofEpochMilli(obj.getLong("when")));
        }catch(Exception e){return null;}
    }
    boolean remove(String id){return prefs.edit().remove(id).commit();}
    List<Record> all(){
        List<Record> result=new ArrayList<>();
        for(String id:prefs.getAll().keySet()){Record r=get(id);if(r!=null)result.add(r);}
        return result;
    }
}

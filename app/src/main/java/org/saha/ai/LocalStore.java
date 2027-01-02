package org.saha.ai;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import java.util.*;
import org.saha.ai.core.CommandEngine;
import org.saha.ai.core.MemoryTransfer;
import org.saha.ai.core.MemoryEntries;

final class LocalStore implements CommandEngine.Store {
    private static final Object LOCK=new Object();
    private static final String NOTE_META="notes_created_at_v1";
    record DatedNote(String text,long createdAt){}
    private String fingerprint(String text)throws Exception{
        byte[] digest=java.security.MessageDigest.getInstance("SHA-256").digest(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        StringBuilder hex=new StringBuilder(64);for(byte b:digest)hex.append(String.format(java.util.Locale.ROOT,"%02x",b&255));return hex.toString();
    }
    /** Legacy/imported records have unknown time; corrupted or misaligned metadata never invents a date. */
    private List<Long> noteTimes(List<String> notes){
        List<Long> times=new ArrayList<>(Collections.nCopies(notes.size(),0L));
        try{
            JSONArray raw=new JSONArray(prefs.getString(NOTE_META,"[]"));
            if(raw.length()!=notes.size())return times;
            for(int i=0;i<notes.size();i++){
                if(raw.isNull(i))continue;
                org.json.JSONObject row=raw.getJSONObject(i);
                if(!fingerprint(notes.get(i)).equals(row.optString("sha256","")))return new ArrayList<>(Collections.nCopies(notes.size(),0L));
                long value=row.getLong("time");if(value>0)times.set(i,value);
            }
            return times;
        }catch(Exception e){return new ArrayList<>(Collections.nCopies(notes.size(),0L));}
    }
    private JSONArray encodeNoteTimes(List<String> notes,List<Long> times)throws Exception{
        if(notes.size()!=times.size())throw new IllegalArgumentException("Note metadata mismatch");
        JSONArray rows=new JSONArray();for(int i=0;i<notes.size();i++){
            long value=times.get(i);if(value<=0)rows.put(org.json.JSONObject.NULL);
            else rows.put(new org.json.JSONObject().put("sha256",fingerprint(notes.get(i))).put("time",value));
        }return rows;
    }
    List<DatedNote> datedNotes(){synchronized(LOCK){
        try{List<String> notes=readChecked("notes");List<Long> times=noteTimes(notes);List<DatedNote> rows=new ArrayList<>();
            for(int i=0;i<notes.size();i++)rows.add(new DatedNote(notes.get(i),times.get(i)));return List.copyOf(rows);
        }catch(org.json.JSONException e){return List.of();}
    }}
    private final SharedPreferences prefs;
    LocalStore(Context context) { prefs = context.getSharedPreferences("saha_private", Context.MODE_PRIVATE); }
    @Override public boolean save(String category, String value) {
        synchronized(LOCK){
            try {
                if("notes".equals(category)){
                    List<String> notes=readChecked("notes");List<Long> times=noteTimes(notes);
                    notes.add(value);times.add(System.currentTimeMillis());
                    return prefs.edit().putString("notes",new JSONArray(notes).toString()).putString(NOTE_META,encodeNoteTimes(notes,times).toString()).commit();
                }
                JSONArray arr = new JSONArray(prefs.getString(category, "[]"));
                arr.put(value);
                return prefs.edit().putString(category, arr.toString()).commit();
            } catch (Exception e) { return false; }
        }
    }
    boolean changeEntry(String category,List<String> expected,int index,String replacement){
        synchronized(LOCK){
            try{
                List<String> current=readChecked(category);
                var changed=MemoryEntries.change(category,current,expected,index,replacement);
                if(changed.isEmpty())return false;
                var editor=prefs.edit().putString(category,new JSONArray(changed.get()).toString());
                if("notes".equals(category)){
                    List<Long> times=noteTimes(current);if(replacement==null)times.remove(index);
                    editor.putString(NOTE_META,encodeNoteTimes(changed.get(),times).toString());
                }return editor.commit();
            }catch(Exception e){return false;}
        }
    }
    boolean clearNotesAndShopping(){synchronized(LOCK){return prefs.edit().remove("notes").remove("shopping").remove(NOTE_META).commit();}}
    @Override public List<String> read(String category) {
        synchronized(LOCK){
            try{return readChecked(category);}catch(org.json.JSONException e){return new ArrayList<>();}
        }
    }
    private List<String> readChecked(String category) throws org.json.JSONException{
        List<String> results=new ArrayList<>();
        JSONArray arr=new JSONArray(prefs.getString(category,"[]"));
        for(int i=0;i<arr.length();i++)results.add(arr.getString(i));
        return results;
    }
    MemoryTransfer.Snapshot snapshot() throws org.json.JSONException{
        synchronized(LOCK){return new MemoryTransfer.Snapshot(readChecked("notes"),readChecked("shopping"));}
    }
    private String receivedKey(String local,String peer){
        if(local==null||peer==null||!local.matches("[0-9a-f]{32}")||!peer.matches("[0-9a-f]{32}")||local.equals(peer))
            throw new IllegalArgumentException("Invalid peer IDs");
        return "pair_received_"+local+"_"+peer;
    }
    long received(String local,String peer){synchronized(LOCK){return prefs.getLong(receivedKey(local,peer),0);}}
    boolean mergePaired(MemoryTransfer.Received received,String local,String peer){
        synchronized(LOCK){
            String key=receivedKey(local,peer);
            if(received==null||received.sequence()<=prefs.getLong(key,0))return false;
            return mergeInternal(received.snapshot(),key,received.sequence());
        }
    }
    boolean merge(MemoryTransfer.Snapshot snapshot){synchronized(LOCK){return mergeInternal(snapshot,null,0);}}
    private boolean mergeInternal(MemoryTransfer.Snapshot snapshot,String sequenceKey,long sequence){
        try{
            List<String> notes=readChecked("notes"), shopping=readChecked("shopping");
            List<Long> times=noteTimes(notes);
            Set<String> seenNotes=new HashSet<>(notes),seenShopping=new HashSet<>(shopping);
            for(String item:snapshot.notes())if(seenNotes.add(item)){notes.add(item);times.add(0L);}
            for(String item:snapshot.shopping())if(seenShopping.add(item))shopping.add(item);
            SharedPreferences.Editor editor=prefs.edit().putString("notes",new JSONArray(notes).toString())
                .putString("shopping",new JSONArray(shopping).toString()).putString(NOTE_META,encodeNoteTimes(notes,times).toString());
            // Sequence and merged memory are committed together; a replay cannot add deleted entries back.
            if(sequenceKey!=null)editor.putLong(sequenceKey,sequence);
            return editor.commit();
        }catch(Exception e){return false;}
    }
}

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
    private final SharedPreferences prefs;
    LocalStore(Context context) { prefs = context.getSharedPreferences("saha_private", Context.MODE_PRIVATE); }
    @Override public boolean save(String category, String value) {
        synchronized(LOCK){
            try {
                JSONArray arr = new JSONArray(prefs.getString(category, "[]"));
                arr.put(value);
                return prefs.edit().putString(category, arr.toString()).commit();
            } catch (Exception e) { return false; }
        }
    }
    boolean changeEntry(String category,List<String> expected,int index,String replacement){
        synchronized(LOCK){
            try{
                var changed=MemoryEntries.change(category,readChecked(category),expected,index,replacement);
                return changed.isPresent()&&prefs.edit().putString(category,new JSONArray(changed.get()).toString()).commit();
            }catch(Exception e){return false;}
        }
    }
    boolean clearNotesAndShopping(){synchronized(LOCK){return prefs.edit().remove("notes").remove("shopping").commit();}}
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
            Set<String> seenNotes=new HashSet<>(notes),seenShopping=new HashSet<>(shopping);
            for(String item:snapshot.notes())if(seenNotes.add(item))notes.add(item);
            for(String item:snapshot.shopping())if(seenShopping.add(item))shopping.add(item);
            SharedPreferences.Editor editor=prefs.edit().putString("notes",new JSONArray(notes).toString())
                .putString("shopping",new JSONArray(shopping).toString());
            // Sequence and merged memory are committed together; a replay cannot add deleted entries back.
            if(sequenceKey!=null)editor.putLong(sequenceKey,sequence);
            return editor.commit();
        }catch(Exception e){return false;}
    }
}

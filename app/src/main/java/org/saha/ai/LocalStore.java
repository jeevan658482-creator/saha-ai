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
    boolean merge(MemoryTransfer.Snapshot snapshot){
        synchronized(LOCK){
            try{
                // Preserve existing list order and all existing entries, including repeated items.
                List<String> notes=readChecked("notes"), shopping=readChecked("shopping");
                Set<String> seenNotes=new HashSet<>(notes),seenShopping=new HashSet<>(shopping);
                for(String item:snapshot.notes())if(seenNotes.add(item))notes.add(item);
                for(String item:snapshot.shopping())if(seenShopping.add(item))shopping.add(item);
                // Both categories committed together. No overwrite or automatic reminder creation.
                return prefs.edit().putString("notes",new JSONArray(notes).toString())
                    .putString("shopping",new JSONArray(shopping).toString()).commit();
            }catch(Exception e){return false;}
        }
    }
}

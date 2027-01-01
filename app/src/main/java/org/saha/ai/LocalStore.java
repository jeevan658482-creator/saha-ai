package org.saha.ai;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import java.util.*;
import org.saha.ai.core.CommandEngine;

final class LocalStore implements CommandEngine.Store {
    private final SharedPreferences prefs;
    LocalStore(Context context) { prefs = context.getSharedPreferences("saha_private", Context.MODE_PRIVATE); }
    @Override public synchronized boolean save(String category, String value) {
        try {
            JSONArray arr = new JSONArray(prefs.getString(category, "[]"));
            arr.put(value);
            return prefs.edit().putString(category, arr.toString()).commit();
        } catch (Exception e) { return false; }
    }
    synchronized boolean clearNotesAndShopping(){return prefs.edit().remove("notes").remove("shopping").commit();}
    @Override public synchronized List<String> read(String category) {
        List<String> results = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs.getString(category, "[]"));
            for (int i=0; i<arr.length(); i++) results.add(arr.getString(i));
        } catch(Exception ignored) { }
        return results;
    }
}

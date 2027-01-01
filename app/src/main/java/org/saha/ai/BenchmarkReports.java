package org.saha.ai;

import android.content.Context;
import android.content.SharedPreferences;

/** Private, bounded synthetic benchmark report history; never holds user prompts or weights. */
final class BenchmarkReports {
    private static final Object LOCK=new Object();
    private static final int MAX_REPORT_CHARS=64000;
    private final SharedPreferences prefs;
    BenchmarkReports(Context c){prefs=c.getSharedPreferences("saha_benchmark_reports",Context.MODE_PRIVATE);}
    private static String key(boolean liteRt){return liteRt?"litert":"llama";}
    String latest(boolean liteRt){synchronized(LOCK){return prefs.getString(key(liteRt),"");}}
    boolean saveCompleted(boolean liteRt,String report,boolean completed){
        synchronized(LOCK){
            if(!completed||report==null||report.isBlank()||report.length()>MAX_REPORT_CHARS)return false;
            return prefs.edit().putString(key(liteRt),report).commit();
        }
    }
    boolean delete(boolean liteRt){synchronized(LOCK){return prefs.edit().remove(key(liteRt)).commit();}}
}

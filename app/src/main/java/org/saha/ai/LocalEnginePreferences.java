package org.saha.ai;

import android.content.Context;
import android.content.SharedPreferences;
import org.saha.ai.core.LocalEngineCandidate;

/** Isolated from connection credentials: selecting a trial option must never route a question. */
final class LocalEnginePreferences {
    private final SharedPreferences prefs;
    LocalEnginePreferences(Context context){
        prefs=context.getSharedPreferences("saha_local_engine_evaluation",Context.MODE_PRIVATE);
    }
    LocalEngineCandidate selected(){return LocalEngineCandidate.preferred(prefs.getString("candidate",null));}
    boolean save(LocalEngineCandidate candidate){return prefs.edit().putString("candidate",candidate.name()).commit();}
}

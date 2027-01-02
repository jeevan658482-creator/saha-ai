package org.saha.ai;

import android.content.Context;
import android.content.SharedPreferences;
import org.saha.ai.core.LocalModelProfile;

/** Planning preference; never changes engine, file, connection or default inference. */
final class ModelProfilePreferences {
    private final SharedPreferences prefs;
    ModelProfilePreferences(Context context){prefs=context.getSharedPreferences("saha_model_profile",Context.MODE_PRIVATE);}
    LocalModelProfile selected(){return LocalModelProfile.fromSaved(prefs.getString("profile",null));}
    boolean save(LocalModelProfile p){return p!=null&&prefs.edit().putString("profile",p.name()).commit();}
    boolean clear(){return prefs.edit().remove("profile").commit();}
}

package org.saha.ai;

import java.io.File;
import java.lang.reflect.Method;

/** Optional bridge present only in the separate LiteRT-LM trial APK. */
final class LiteRtTrialRuntime {
    private static final String CLASS_NAME="org.saha.ai.trial.LiteRtTrial";
    private static Class<?> bridge() throws ClassNotFoundException {return Class.forName(CLASS_NAME);}
    static boolean available(){
        try{
            Class<?> c=bridge();
            c.getMethod("infer",File.class,File.class,File.class,String.class);
            c.getMethod("cancel");
            return true;
        }catch(ReflectiveOperationException|LinkageError e){return false;}
    }
    static String infer(File privateDirectory,File model,File cache,String question) throws Exception{
        Method method=bridge().getMethod("infer",File.class,File.class,File.class,String.class);
        Object output=method.invoke(null,privateDirectory,model,cache,question);
        if(!(output instanceof String)||((String)output).trim().isEmpty())throw new IllegalStateException("No local trial output.");
        return (String)output;
    }
    static void cancel(){
        try{bridge().getMethod("cancel").invoke(null);}catch(ReflectiveOperationException|LinkageError ignored){}
    }
}

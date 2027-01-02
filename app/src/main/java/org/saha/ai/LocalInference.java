package org.saha.ai;

import android.app.ActivityManager;
import android.content.Context;
import java.io.File;
import org.saha.ai.core.InferenceMemory;

/** The shared cold-inference gate: all user entry points check actual RAM here.
 * No remote fallback, no automatic model switch, and no model download.
 */
final class LocalInference {
    private LocalInference(){}
    static final class MemoryRefusal extends Exception {
        MemoryRefusal(String reason){super(reason+" No remote provider was contacted.");}
    }
    static void requireCapacity(Context context,File model)throws MemoryRefusal{
        if(!model.isFile())throw new MemoryRefusal("Choose a compatible model first.");
        InferenceMemory.Decision decision;
        try{
            ActivityManager am=context.getSystemService(ActivityManager.class);
            if(am==null)throw new IllegalStateException();
            ActivityManager.MemoryInfo m=new ActivityManager.MemoryInfo();
            am.getMemoryInfo(m);
            decision=InferenceMemory.assess(model.length(),m.totalMem,m.availMem,m.threshold,m.lowMemory,android.os.Process.is64Bit());
        }catch(RuntimeException ex){throw new MemoryRefusal("Android could not report reliable available RAM. Retry later.");}
        if(!decision.allowed())throw new MemoryRefusal(decision.reason());
    }
    static String run(Context context,boolean liteRt,File directory,File model,String question)throws Exception{
        requireCapacity(context,model);
        return liteRt?LiteRtTrialRuntime.infer(directory,model,context.getCacheDir(),question):LlamaTrialNative.infer(directory,model,question);
    }
}

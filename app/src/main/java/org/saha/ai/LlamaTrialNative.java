package org.saha.ai;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Optional native trial boundary. Not an enabled provider; no network or model downloads. */
final class LlamaTrialNative {
    private static final boolean AVAILABLE;
    static {
        boolean loaded=false;
        try{System.loadLibrary("saha_llama_trial");loaded=true;}catch(UnsatisfiedLinkError ignored){}
        AVAILABLE=loaded;
    }
    static boolean available(){return AVAILABLE;}
    static String infer(File privateModelDirectory,File explicitModel,String question) throws IOException {
        if(!AVAILABLE)throw new IllegalStateException("Optional llama.cpp trial library is not installed.");
        File root=privateModelDirectory.getCanonicalFile(),model=explicitModel.getCanonicalFile();
        if(!model.getParentFile().equals(root)||!model.isFile()||!model.getName().endsWith(".gguf"))
            throw new IllegalArgumentException("Choose an imported local GGUF file.");
        if(model.length()<4||model.length()>2L*1024*1024*1024)throw new IllegalArgumentException("Model exceeds the trial file limit.");
        try(FileInputStream in=new FileInputStream(model)){
            byte[] header=new byte[4];
            int offset=0;while(offset<4){int n=in.read(header,offset,4-offset);if(n<0)break;offset+=n;}
            if(offset!=4)throw new IllegalArgumentException("Incomplete GGUF header.");
            if(!java.util.Arrays.equals(header,new byte[]{'G','G','U','F'}))throw new IllegalArgumentException("Not a GGUF file.");
        }
        byte[] response=inferNative(model.getPath().getBytes(StandardCharsets.UTF_8),question.getBytes(StandardCharsets.UTF_8));
        if(response==null)throw new IllegalStateException("Local runtime returned no response.");
        return new String(response,StandardCharsets.UTF_8);
    }
    static void cancel(){if(AVAILABLE)cancelNative();}
    private static native byte[] inferNative(byte[] privateModelPath, byte[] prompt);
    private static native void cancelNative();
}

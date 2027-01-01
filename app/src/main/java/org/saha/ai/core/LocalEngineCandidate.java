package org.saha.ai.core;

/** Evaluation preference only; this catalog does not activate or install any runtime. */
public enum LocalEngineCandidate {
    LLAMA_CPP("llama.cpp", "GGUF", true, "https://github.com/ggml-org/llama.cpp/blob/master/docs/android.md"),
    LITERT_LM("Google LiteRT-LM", ".litertlm", false, "https://github.com/google-ai-edge/LiteRT-LM"),
    MLC_LLM("MLC LLM", "MLC-converted weights + matching runtime library", false, "https://llm.mlc.ai/docs/deploy/android");

    private final String title,format,documentation;
    private final boolean recommended;
    LocalEngineCandidate(String title,String format,boolean recommended,String documentation){
        this.title=title;this.format=format;this.recommended=recommended;this.documentation=documentation;
    }
    public String title(){return title;}
    public String modelFormat(){return format;}
    public String documentation(){return documentation;}
    public boolean recommended(){return recommended;}
    public String displayLabel(){return title+(recommended?" (Recommended)":"");}
    public static LocalEngineCandidate preferred(String saved){
        if(saved!=null)for(LocalEngineCandidate option:values())if(option.name().equals(saved))return option;
        return LLAMA_CPP;
    }
}

package org.saha.ai.core;

/**
 * Advisory model budgets, not measured model memory or an execution cap.
 * Decimal GB are used for both app RAM targets and model file guidance.
 * Android available memory and free storage change over time.
 */
public enum LocalModelProfile {
    LIGHTWEIGHT("Lightweight",1,2,924_455_968L,
        "Qwen2.5-1.5B-Instruct Q3_K_M (0.92 GB file; provisional desktop trial; Android unverified; calculation errors observed)",
        "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/blob/main/qwen2.5-1.5b-instruct-q3_k_m.gguf"),
    RECOMMENDED("Recommended",3,4,1_920_000_000L,
        "SmolLM3-3B Q4_K_M (preferred trial; 1.92 GB file; desktop 3.45 GB peak; Android unverified)",
        "https://huggingface.co/ggml-org/SmolLM3-3B-GGUF"),
    ADVANCED("Advanced",5,7,4_000_000_000L,
        "Larger candidate to be evaluated; larger-file runtime support is pending",
        "");

    public static final long GB=1_000_000_000L;
    public static final long STORAGE_HEADROOM=300_000_000L;
    private final String label, candidate, source;
    private final int minGb,maxGb;
    private final long estimatedFileBytes;
    LocalModelProfile(String label,int minGb,int maxGb,long estimatedFileBytes,String candidate,String source){
        this.label=label;this.minGb=minGb;this.maxGb=maxGb;this.estimatedFileBytes=estimatedFileBytes;
        this.candidate=candidate;this.source=source;
    }
    /** Advisory recommendation only; approval and physical testing are needed before any future default activation. */
    public static String primaryDefaultCandidate(){return "Primary default candidate: Qwen2.5-1.5B-Instruct Q3_K_M (pending owner approval and phone testing; not activated).";}
    public String label(){return label;}
    public String budgetLabel(){return label+" • "+minGb+"–"+maxGb+" GB app RAM target";}
    public long maxRamBytes(){return maxGb*GB;}
    public long estimatedFileBytes(){return estimatedFileBytes;}
    public long storageNeeded(){return estimatedFileBytes+STORAGE_HEADROOM;}
    public String candidate(){return candidate;}
    public String source(){return source;}
    public boolean planningOnly(){return this==ADVANCED;}
    public static LocalModelProfile fromSaved(String name){
        if(name!=null)for(LocalModelProfile profile:values())if(profile.name().equals(name))return profile;
        return null;
    }
    public record Capacity(long totalRam,long availableRam,long lowMemoryThreshold,long freeStorage,boolean lowMemory,boolean is64Bit){
        public boolean known(){return totalRam>0&&availableRam>=0&&availableRam<=totalRam&&lowMemoryThreshold>=0&&freeStorage>=0;}
        public long reserve(){return Math.max(GB,lowMemoryThreshold);}
        public long usableRam(){return known()&&availableRam>=reserve()?availableRam-reserve():0;}
        public boolean fits(LocalModelProfile p){
            return p!=null&&known()&&is64Bit&&!lowMemory&&usableRam()>=p.maxRamBytes()&&freeStorage>=p.storageNeeded();
        }
        /** Prefer the balanced profile, never choose advanced automatically. */
        public LocalModelProfile suggest(){
            if(fits(RECOMMENDED))return RECOMMENDED;
            return fits(LIGHTWEIGHT)?LIGHTWEIGHT:null;
        }
        public String assessment(LocalModelProfile profile){
            if(!known())return "Capacity unavailable; do not assume this profile fits.";
            if(!is64Bit)return "64-bit local runtime required.";
            if(lowMemory)return "Android reports low memory; free RAM before local inference.";
            if(usableRam()<profile.maxRamBytes())return "Not enough available RAM to reserve system headroom.";
            if(freeStorage<profile.storageNeeded())return "Not enough free storage for estimated private model copy plus headroom.";
            return profile.planningOnly()?"Capacity target fits, but larger-file runtime is not supported yet.":"Capacity target fits estimate; real-device inference is unverified.";
        }
    }
}

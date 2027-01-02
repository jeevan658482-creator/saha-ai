package org.saha.ai.core;

/** Conservative preflight for cold local trials; file size is NOT a measured memory peak.
 * Runs against current Android available RAM, not an advertised device RAM or profile.
 */
public final class InferenceMemory {
    private InferenceMemory(){}
    public static final long MB=1_000_000L;
    public record Decision(boolean allowed,long estimatedBytes,long reserveBytes,String reason){}
    public static Decision assess(long fileBytes,long total,long available,long threshold,boolean low,boolean is64Bit){
        if(fileBytes<=0||fileBytes>LocalModelImport.MAX_BYTES)
            return new Decision(false,0,0,"Choose a valid compatible private model first.");
        // Small trial files do not need a full GB of additional system reserve.
        long reserve=Math.max(fileBytes<128*MB?256*MB:LocalModelProfile.GB,threshold);
        long estimate=2*fileBytes+128*MB;
        if(total<=0||available<0||available>total||threshold<0||threshold>total)
            return new Decision(false,estimate,reserve,"Android could not report reliable available RAM. Retry later.");
        if(!is64Bit)return new Decision(false,estimate,reserve,"A 64-bit local runtime is required.");
        if(low)return new Decision(false,estimate,reserve,"Android reports low memory. Close other apps and retry.");
        if(available<reserve||available-reserve<estimate)
            return new Decision(false,estimate,reserve,"Not enough available RAM for the estimated local trial plus system reserve. Close other apps or choose a smaller compatible model.");
        return new Decision(true,estimate,reserve,"Capacity estimate passed; actual local inference may still use more RAM.");
    }
}

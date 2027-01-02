package org.saha.ai.core;

/** Known checksum labels for locally measured synthetic model trials only. */
public final class ModelIdentity {
    private ModelIdentity(){}
    public static String label(String sha){
        if(sha==null)return "Fingerprint unavailable";
        return switch(sha.toLowerCase(java.util.Locale.ROOT)){
            case "58cb5c05ecef48e82961f1a2be6544145ea26136f69dddda4bbbd092f0e4b993" -> "Qwen2.5-1.5B-Instruct Q3_K_M • provisional lightweight desktop trial; Android unverified";
            case "d2387ca2dbfee2ffabce7120d3770dadca0b293052bc2f0e138fdc940d9bc7b5" -> "Qwen3-1.7B Q4_K_M • desktop screening; Android unverified";
            case "8334b850b7bd46238c16b0c550df2138f0889bf433809008cc17a8b05761863e" -> "SmolLM3-3B Q4_K_M • preferred English desktop trial; Android unverified";
            case "decd2598bc2c8ed08c19adc3c8fdd461ee19ed5708679d1c54ef54a5a30d4f33" -> "SmolLM2-1.7B-Instruct Q4_K_M • desktop screening showed low accuracy";
            case "da2572f16c06133561ce56accaa822216f2391ef4d37fba427801cd6736417d4" -> "Qwen3-0.6B Q4_0 • desktop screening showed low accuracy";
            case "2df6821ec12702dafd33915e7a1a1adc7c4b053f3672fd9555dfaf3a114c4139" -> "Qwen3-0.6B LiteRT no-think int4 • trained inference unverified";
            default -> "Unrecognized checksum; compatibility and accuracy are not verified";
        };
    }
}

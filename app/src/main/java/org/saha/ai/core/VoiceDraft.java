package org.saha.ai.core;

/** Dictation changes only a user-reviewed text draft; never an executable action. */
public final class VoiceDraft {
    public static final int MAX_CHARS=4096;
    private VoiceDraft(){}
    public static String append(String existing,String heard){
        String draft=existing==null?"":existing;
        if(heard==null||heard.trim().isEmpty())throw new IllegalArgumentException("No speech");
        String suffix=heard.trim();
        String separator=draft.isEmpty()||Character.isWhitespace(draft.charAt(draft.length()-1))?"":" ";
        if(draft.length()>MAX_CHARS||suffix.length()>MAX_CHARS-draft.length()-separator.length())
            throw new IllegalArgumentException("Draft too long");
        return draft+separator+suffix;
    }
}

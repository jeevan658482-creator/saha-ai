package org.saha.ai.core;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;

/** Local, bounded, Unicode-aware literal search and explicit chat-title validation. */
public final class ChatSearch {
    private ChatSearch(){}
    /** Android's ICU regex does not support Java's (?U) flag; normalize whitespace
     * by codepoint instead, preserving Kannada and other Unicode text. */
    private static String collapseWhitespace(String value){
        StringBuilder out=new StringBuilder();boolean pending=false;
        for(int i=0;i<value.length();){
            int cp=value.codePointAt(i);i+=Character.charCount(cp);
            if(Character.isWhitespace(cp)||Character.isSpaceChar(cp)){if(out.length()>0)pending=true;continue;}
            if(pending){out.append(' ');pending=false;}out.appendCodePoint(cp);
        }
        return out.toString();
    }
    private static String normalize(String value){
        return collapseWhitespace(Normalizer.normalize(value==null?"":value,Normalizer.Form.NFKC)
            .toLowerCase(Locale.ROOT));
    }
    public static boolean validQuery(String query){
        return query!=null&&query.codePointCount(0,query.length())<=120&&!normalize(query).isBlank();
    }
    public static boolean matches(String query,List<String> fields){
        if(!validQuery(query)||fields==null)return false;
        String[] terms=normalize(query).split(" ");
        List<String> normalized=fields.stream().map(ChatSearch::normalize).toList();
        // Each term must be in this one conversation. Neither regex nor provider calls.
        for(String term:terms){
            boolean found=false;
            for(String field:normalized)if(field.contains(term)){found=true;break;}
            if(!found)return false;
        }
        return true;
    }
    public static String validateTitle(String input){
        if(input==null||input.codePoints().anyMatch(Character::isISOControl))throw new IllegalArgumentException("Enter a single-line title");
        String value=collapseWhitespace(input);
        if(value.isBlank()||value.codePointCount(0,value.length())>56)throw new IllegalArgumentException("Enter a title of 1–56 characters");
        return value;
    }
}

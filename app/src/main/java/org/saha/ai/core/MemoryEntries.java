package org.saha.ai.core;

import java.util.*;

/** One explicit edit or removal against the exact snapshot the owner reviewed. */
public final class MemoryEntries {
    private MemoryEntries(){}
    public static boolean category(String c){return "notes".equals(c)||"shopping".equals(c);}
    public static Optional<List<String>> change(String category,List<String> current,List<String> expected,int index,String replacement){
        if(!category(category)||current==null||expected==null||!current.equals(expected)||index<0||index>=current.size())return Optional.empty();
        ArrayList<String> next=new ArrayList<>(current);
        if(replacement==null)next.remove(index);
        else{
            String value=replacement.trim();
            if(value.isEmpty()||value.length()>2000)return Optional.empty();
            next.set(index,value);
        }
        return Optional.of(List.copyOf(next));
    }
}

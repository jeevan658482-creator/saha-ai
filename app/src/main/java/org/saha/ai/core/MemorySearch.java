package org.saha.ai.core;

import java.util.ArrayList;
import java.util.List;

/** Literal local-only search. Terms must belong to the same memory record. */
public final class MemorySearch {
    private MemorySearch(){}
    public record Hit(String category,String text){}
    public record Result(int total,List<Hit> hits){
        public Result{hits=List.copyOf(hits);}
        public String label(){return total+" local "+(total==1?"match":"matches")+"; showing "+hits.size()+".";}
        public String display(){
            if(total==0)return "No saved memory matches that query.";
            List<String> rows=new ArrayList<>();
            for(Hit hit:hits)rows.add(hit.category()+": "+hit.text());
            return String.join("\n\n",rows);
        }
        public String shortReadback(){
            if(total==0)return "No saved memory matches that query.";
            StringBuilder out=new StringBuilder(total+" local "+(total==1?"match":"matches")+".");
            int spoken=0;
            for(Hit hit:hits){
                String line="\n"+hit.category()+": "+hit.text();
                if(out.length()+line.length()>1500)break;
                out.append(line);spoken++;
            }
            if(spoken<total)out.append("\nOpen Search private memory in the app to view the remaining matches.");
            return out.toString();
        }
    }
    public static Result search(String query,List<String> notes,List<String> shopping,List<String> reminders,int limit){
        if(!ChatSearch.validQuery(query))throw new IllegalArgumentException("Enter 1–120 characters to search.");
        if(limit<1||limit>50)throw new IllegalArgumentException("Invalid result limit");
        List<Hit> hits=new ArrayList<>();int total=0;
        for(int group=0;group<3;group++){
            List<String> entries=group==0?notes:group==1?shopping:reminders;
            String label=group==0?"Note":group==1?"Shopping":"Reminder";
            if(entries==null)continue;
            for(String entry:entries)if(entry!=null&&ChatSearch.matches(query,List.of(entry))){
                total++;
                if(hits.size()<limit)hits.add(new Hit(label,entry));
            }
        }
        return new Result(total,hits);
    }
}

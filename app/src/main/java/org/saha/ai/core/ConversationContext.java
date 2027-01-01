package org.saha.ai.core;

import java.util.ArrayList;
import java.util.List;

/** Bounded, explicitly approved AI-only conversation turns. Never includes tool output or memory. */
public final class ConversationContext {
    public static final int MAX_TURNS=4, MAX_CHARS=6000;
    public record Turn(String question,String answer){}
    public record Message(String role,String text){}
    private ConversationContext(){}
    public static List<Message> build(String question, List<Turn> past, boolean shareHistory){
        if(question==null||question.isBlank()||question.length()>2000)
            throw new IllegalArgumentException("Enter a question of at most 2,000 characters.");
        List<Message> messages=new ArrayList<>();
        int room=MAX_CHARS-question.length(), included=0;
        if(shareHistory&&past!=null){
            for(int i=past.size()-1;i>=0&&included<MAX_TURNS;i--){
                Turn t=past.get(i);
                if(t==null||t.question()==null||t.answer()==null||t.question().isBlank()||t.answer().isBlank())continue;
                // Whole turns only. Oversized older content is excluded, never truncated silently.
                if(t.question().length()>room||t.answer().length()>room-t.question().length())break;
                messages.add(0,new Message("assistant",t.answer()));
                messages.add(0,new Message("user",t.question()));
                room-=t.question().length()+t.answer().length();included++;
            }
        }
        messages.add(new Message("user",question));
        return List.copyOf(messages);
    }
}

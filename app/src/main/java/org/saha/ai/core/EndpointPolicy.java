package org.saha.ai.core;

import java.net.URI;
import java.util.Locale;

/** Endpoint consent and validation; TLS is required and credentials never go in a URL. */
public final class EndpointPolicy {
    private EndpointPolicy(){}
    public static URI validate(String endpoint){
        URI u=URI.create(endpoint.trim());
        if(!"https".equalsIgnoreCase(u.getScheme())||u.getHost()==null||u.getUserInfo()!=null||
            u.getRawQuery()!=null||u.getRawFragment()!=null||u.getPort() < -1 ||u.getPort()==0)
            throw new IllegalArgumentException("Use an HTTPS endpoint without credentials, query parameters or a fragment.");
        if(!"/v1/chat/completions".equals(u.getPath()) && !u.getPath().endsWith("/v1/chat/completions"))
            throw new IllegalArgumentException("Use the full HTTPS chat-completions endpoint.");
        return u;
    }
    public static String explicitLocalQuestion(String command){
        if(command==null)return null;
        String trimmed=command.trim(),prefix="ask local ";
        if(!trimmed.toLowerCase(Locale.ROOT).startsWith(prefix))return null;
        String question=trimmed.substring(prefix.length()).trim();
        return question.isEmpty()||question.length()>2000?null:question;
    }
    public static boolean requestsLocal(String command){
        if(command==null)return false;
        String trimmed=command.trim().toLowerCase(Locale.ROOT);
        return trimmed.equals("ask local")||trimmed.startsWith("ask local ");
    }
    public static String explicitQuestion(String command){
        if(command==null)return null;
        String trimmed=command.trim();
        String prefix="ask ai ";
        if(!trimmed.toLowerCase(Locale.ROOT).startsWith(prefix))return null;
        String question=trimmed.substring(prefix.length()).trim();
        return question.isEmpty()||question.length()>2000?null:question;
    }
}

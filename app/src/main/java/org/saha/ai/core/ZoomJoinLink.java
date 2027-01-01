package org.saha.ai.core;

import java.net.URI;
import java.util.Locale;

/** Only participant join links. Never forward a host start URL or arbitrary website. */
public final class ZoomJoinLink {
    private ZoomJoinLink(){}
    public static boolean valid(String text) {
        if(text==null||text.length()>1024||text.chars().anyMatch(Character::isWhitespace))return false;
        try {
            URI u=new URI(text);
            String h=u.getHost();
            if(h==null||!"https".equalsIgnoreCase(u.getScheme())||u.getRawUserInfo()!=null||u.getPort()!=-1||u.getRawFragment()!=null)return false;
            h=h.toLowerCase(Locale.ROOT);
            if(!h.equals("zoom.us")&&!h.endsWith(".zoom.us"))return false;
            String path=u.getRawPath();
            if(path==null||!path.matches("/j/[0-9]{9,11}"))return false;
            // Accept only the embedded participant passcode, not host or redirect parameters.
            String q=u.getRawQuery();
            return q==null||q.matches("pwd=[A-Za-z0-9_%.-]{1,256}");
        }catch(Exception invalid){return false;}
    }
}

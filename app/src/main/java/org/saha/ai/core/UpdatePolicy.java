package org.saha.ai.core;
import java.net.URI;
import java.util.Locale;
/** Only a newer, signed APK from the official repository can be offered. */
public final class UpdatePolicy {
    private UpdatePolicy(){}
    public static final String APP="org.saha.ai", REPO="https://github.com/jeevan658482-creator/saha-ai";
    public static final String MANIFEST=REPO+"/releases/latest/download/saha-update.json";
    public static final long MAX_APK=200L*1024*1024;
    public record Release(long versionCode,String versionName,String tag,String sha256,long size){
        public Release{
            if(versionCode<1||versionCode>Integer.MAX_VALUE||versionName==null||
                !versionName.matches("[0-9]+\\.[0-9]+\\.[0-9]+")||!("v"+versionName).equals(tag)||
                sha256==null||!sha256.matches("[a-fA-F0-9]{64}")||size<1||size>MAX_APK) throw new IllegalArgumentException("Invalid release");
            sha256=sha256.toLowerCase(Locale.ROOT);
        }
        public boolean newer(long installed){return versionCode>installed;}
        public String apkUrl(){return REPO+"/releases/download/"+tag+"/Saha-AI.apk";}
    }
    public static boolean allowed(URI u){
        if(u==null||!"https".equalsIgnoreCase(u.getScheme())||u.getHost()==null||u.getUserInfo()!=null||
            u.getFragment()!=null||(u.getPort()!=-1&&u.getPort()!=443))return false;
        String h=u.getHost().toLowerCase(Locale.ROOT);
        if(h.equals("github.com"))return u.getRawQuery()==null&&u.getRawPath().matches("/jeevan658482-creator/saha-ai/releases/(?:latest/download/saha-update\\.json|download/v[0-9]+\\.[0-9]+\\.[0-9]+/Saha-AI\\.apk|download/v[0-9]+\\.[0-9]+\\.[0-9]+/saha-update\\.json)");
        return h.equals("release-assets.githubusercontent.com")||h.equals("objects.githubusercontent.com");
    }
    public static boolean accepts(String currentPackage,String incomingPackage,long currentVersion,long actualVersion,long expectedVersion,String currentSigner,String incomingSigner){
        return APP.equals(currentPackage)&&APP.equals(incomingPackage)&&actualVersion==expectedVersion&&actualVersion>currentVersion&&
            currentSigner!=null&&currentSigner.matches("[a-fA-F0-9]{64}")&&currentSigner.equalsIgnoreCase(incomingSigner);
    }
}

package org.saha.ai.core;

import java.util.Locale;

/** Strict, explicit native intent requests. No automatically executed AI-proposed actions. */
public record NativeActionRequest(Type type,String primary,String secondary) {
    public enum Type { WEB_SEARCH, MAP_SEARCH, DIAL, EMAIL_DRAFT, SMS_DRAFT }
    public static NativeActionRequest parse(String text){
        if(text==null)return null;
        String value=text.trim(), lower=value.toLowerCase(Locale.ROOT);
        if(lower.startsWith("search web "))return one(Type.WEB_SEARCH,value.substring(11),500);
        if(lower.startsWith("search maps "))return one(Type.MAP_SEARCH,value.substring(12),300);
        if(lower.startsWith("dial ")){
            String number=value.substring(5).trim();
            if(!number.matches("\\+?[0-9][0-9 ()-]{1,24}"))throw new IllegalArgumentException("Use a valid phone number. MMI and USSD codes are not supported.");
            number=number.replaceAll("[ ()-]","");
            if(!number.matches("\\+?[0-9]{3,15}"))throw new IllegalArgumentException("Use 3 to 15 digits.");
            return new NativeActionRequest(Type.DIAL,number,"");
        }
        if(lower.startsWith("draft sms "))return one(Type.SMS_DRAFT,value.substring(10),1500);
        if(lower.startsWith("draft email ")){
            String[] parts=value.substring(12).split("\\|",2);
            if(parts.length!=2)throw new IllegalArgumentException("Use: draft email subject | message");
            return new NativeActionRequest(Type.EMAIL_DRAFT,checked(parts[0],150),checked(parts[1],1500));
        }
        return null;
    }
    private static NativeActionRequest one(Type type,String text,int max){
        return new NativeActionRequest(type,checked(text,max),"");
    }
    private static String checked(String text,int max){
        String cleaned=text.trim();
        if(cleaned.isEmpty()||cleaned.length()>max||cleaned.codePoints().anyMatch(c->Character.isISOControl(c)&&c!=10&&c!=9))
            throw new IllegalArgumentException("Enter a short valid request.");
        return cleaned;
    }
    public String successMessage(){
        return switch(type){
            case WEB_SEARCH -> "Web search requested in the installed search app.";
            case MAP_SEARCH -> "Map search requested in the installed maps app.";
            case DIAL -> "Number opened in the dialer. No call was placed by Saha.";
            case EMAIL_DRAFT -> "Email draft opened. Choose the recipient, review and tap Send yourself.";
            case SMS_DRAFT -> "SMS draft opened. Choose the recipient, review and tap Send yourself.";
        };
    }
}

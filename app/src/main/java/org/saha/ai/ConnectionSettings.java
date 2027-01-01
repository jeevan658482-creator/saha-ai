package org.saha.ai;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import java.nio.charset.StandardCharsets;
import org.saha.ai.core.EndpointPolicy;
import org.saha.ai.core.EngineProvider;

final class ConnectionSettings {
    private static final String ALIAS="saha_engine_token_v1";
    private final SharedPreferences prefs;
    ConnectionSettings(Context context){prefs=context.getSharedPreferences("saha_connection_private",Context.MODE_PRIVATE);}
    String endpoint(){return prefs.getString("endpoint","");}
    String model(){return prefs.getString("model","");}
    boolean managed(){return prefs.getBoolean("managed",false);}
    boolean isEnabled(){return prefs.getBoolean("enabled",false);}
    String revision(){return prefs.getString("revision","");}
    String status(){
        if(!isEnabled())return "Disconnected";
        return switch(prefs.getString("last_result","")){
            case "ok" -> "Last AI request succeeded";
            case "failed" -> "Last AI request failed";
            default -> "Configured; not yet tested";
        };
    }
    synchronized void recordResult(String revision,boolean verified){
        if(isEnabled()&&revision().equals(revision))
            prefs.edit().putString("last_result",verified?"ok":"failed").commit();
    }
    private SecretKey key() throws Exception{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        java.security.Key stored=ks.getKey(ALIAS,null);
        if(stored instanceof SecretKey)return (SecretKey)stored;
        KeyGenerator gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return gen.generateKey();
    }
    synchronized boolean save(String endpoint,String model,String token,boolean managed) throws Exception{
        String checked=EndpointPolicy.validate(endpoint).toASCIIString();
        if(model.trim().isEmpty()||model.length()>150||token.length()>4096)throw new IllegalArgumentException("Provide a model identifier and a valid token.");
        if(managed&&token.trim().isEmpty())throw new IllegalArgumentException("Managed connections require an authentication token.");
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key());
        cipher.updateAAD((checked+"\n"+model.trim()).getBytes(StandardCharsets.UTF_8));
        byte[] ciphertext=cipher.doFinal(token.getBytes(StandardCharsets.UTF_8));
        return prefs.edit().putString("endpoint",checked).putString("model",model.trim())
            .putString("token",Base64.encodeToString(ciphertext,Base64.NO_WRAP))
            .putString("iv",Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP))
            .putBoolean("managed",managed).putBoolean("enabled",true)
            .putString("revision",java.util.UUID.randomUUID().toString()).remove("last_result").commit();
    }
    synchronized void clear(){prefs.edit().clear().commit();}
    synchronized EngineProvider provider() throws Exception{
        if(!isEnabled())return null;
        String endpoint=endpoint(), model=model();
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(prefs.getString("iv",""),Base64.NO_WRAP)));
        cipher.updateAAD((endpoint+"\n"+model).getBytes(StandardCharsets.UTF_8));
        String token=new String(cipher.doFinal(Base64.decode(prefs.getString("token",""),Base64.NO_WRAP)),StandardCharsets.UTF_8);
        return new HttpsEngineProvider(endpoint,model,token,managed()?EngineProvider.Edition.MANAGED:EngineProvider.Edition.SELF_HOSTED);
    }
}

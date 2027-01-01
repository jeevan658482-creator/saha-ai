package org.saha.ai;

import android.content.*;
import android.security.keystore.*;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.Arrays;
import javax.crypto.*;
import javax.crypto.spec.*;
import org.saha.ai.core.DevicePairing;

/** One confirmed peer. The AES memory key is wrapped by an Android Keystore key. */
final class DevicePairStore {
    private static final String ALIAS="saha-pair-wrap-v1";
    private static final Object LOCK=new Object();
    private final SharedPreferences prefs;
    DevicePairStore(Context context){prefs=context.getSharedPreferences("saha_pair_private",Context.MODE_PRIVATE);}
    record Peer(String localId,String peerId,SecretKey key){@Override public String toString(){return "Confirmed peer "+peerId;}}
    boolean configured(){synchronized(LOCK){return prefs.contains("cipher");}}
    private static KeyStore keystore()throws Exception{KeyStore k=KeyStore.getInstance("AndroidKeyStore");k.load(null);return k;}
    private static byte[] aad(String local,String peer){return ("saha-pair-v1:"+local+":"+peer).getBytes(StandardCharsets.UTF_8);}
    private static boolean id(String id){return id!=null&&id.matches("[0-9a-f]{32}");}
    boolean saveConfirmed(DevicePairing.Pair pair){
        synchronized(LOCK){
            if(configured()||pair==null||!id(pair.localId())||!id(pair.peerId())||pair.localId().equals(pair.peerId()))return false;
            byte[] plain=pair.memoryKey().getEncoded();
            if(plain==null||plain.length!=32)return false;
            try{
                KeyStore keys=keystore();
                if(keys.containsAlias(ALIAS))keys.deleteEntry(ALIAS);
                KeyGenerator generator=KeyGenerator.getInstance("AES","AndroidKeyStore");
                generator.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build());
                SecretKey wrap=generator.generateKey();
                Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,wrap);c.updateAAD(aad(pair.localId(),pair.peerId()));
                byte[] encrypted=c.doFinal(plain);
                boolean saved=prefs.edit().putString("local",pair.localId()).putString("peer",pair.peerId())
                    .putString("iv",Base64.encodeToString(c.getIV(),Base64.NO_WRAP)).putString("cipher",Base64.encodeToString(encrypted,Base64.NO_WRAP))
                    .putLong("sent",0).commit();
                if(!saved)keys.deleteEntry(ALIAS);
                return saved;
            }catch(Exception e){return false;}finally{Arrays.fill(plain,(byte)0);}
        }
    }
    Peer current()throws Exception{
        synchronized(LOCK){
            if(!configured())return null;
            String local=prefs.getString("local",""),peer=prefs.getString("peer","");
            if(!id(local)||!id(peer)||local.equals(peer))throw new GeneralSecurityException("Invalid peer identity");
            KeyStore keys=keystore();Key wrap=keys.getKey(ALIAS,null);
            if(!(wrap instanceof SecretKey))throw new GeneralSecurityException("Pair key unavailable");
            Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE,wrap,new GCMParameterSpec(128,Base64.decode(prefs.getString("iv",""),Base64.NO_WRAP)));
            c.updateAAD(aad(local,peer));byte[] plain=c.doFinal(Base64.decode(prefs.getString("cipher",""),Base64.NO_WRAP));
            try{if(plain.length!=32)throw new GeneralSecurityException("Invalid peer key");return new Peer(local,peer,new SecretKeySpec(plain,"AES"));}
            finally{Arrays.fill(plain,(byte)0);}
        }
    }
    boolean matches(Peer pair){
        synchronized(LOCK){return pair!=null&&configured()&&pair.localId().equals(prefs.getString("local",""))&&pair.peerId().equals(prefs.getString("peer",""));}
    }
    boolean whileCurrent(Peer pair,java.util.function.BooleanSupplier operation){synchronized(LOCK){return matches(pair)&&operation.getAsBoolean();}}
    long nextSent(Peer pair)throws GeneralSecurityException{
        synchronized(LOCK){
            if(!matches(pair))throw new GeneralSecurityException("Pair changed");
            long previous=prefs.getLong("sent",0);
            if(previous<0||previous==Long.MAX_VALUE||!prefs.edit().putLong("sent",previous+1).commit())throw new GeneralSecurityException("Could not reserve sequence");
            return previous+1;
        }
    }
    boolean disconnect(){
        synchronized(LOCK){
            try{KeyStore keys=keystore();if(keys.containsAlias(ALIAS))keys.deleteEntry(ALIAS);return prefs.edit().clear().commit();}
            catch(Exception e){return false;}
        }
    }
}

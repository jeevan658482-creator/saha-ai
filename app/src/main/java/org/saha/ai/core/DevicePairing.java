package org.saha.ai.core;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.interfaces.ECPublicKey;
import java.security.spec.*;
import java.util.*;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

/**
 * Ephemeral P-256 ECDH with an out-of-band, owner-compared verification code.
 * Invitations contain only public keys. The derived key must not be persisted
 * or used until both owners verify the same code over a separate trusted channel.
 */
public final class DevicePairing {
    private static final String PREFIX="SAHA1.";
    private final KeyPair ephemeral;
    private DevicePairing(KeyPair pair){ephemeral=pair;}
    public static DevicePairing begin() throws GeneralSecurityException{
        KeyPairGenerator gen=KeyPairGenerator.getInstance("EC");
        gen.initialize(new ECGenParameterSpec("secp256r1"),new SecureRandom());
        return new DevicePairing(gen.generateKeyPair());
    }
    public String invitation(){return PREFIX+Base64.getUrlEncoder().withoutPadding().encodeToString(ephemeral.getPublic().getEncoded());}
    public record Pair(String localId,String peerId,String verification,SecretKey memoryKey){
        @Override public String toString(){return "Pair[local="+localId+",peer="+peerId+",not confirmed]";}
    }
    public Pair derive(String invitation) throws GeneralSecurityException{
        if(invitation==null||invitation.length()>200||!invitation.startsWith(PREFIX))
            throw new GeneralSecurityException("Invalid pairing invitation");
        byte[] peerBytes;
        try{peerBytes=Base64.getUrlDecoder().decode(invitation.substring(PREFIX.length()));}
        catch(IllegalArgumentException e){throw new GeneralSecurityException("Invalid pairing invitation");}
        if(peerBytes.length<60||peerBytes.length>128)throw new GeneralSecurityException("Invalid pairing public key size");
        PublicKey candidate=KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(peerBytes));
        if(!(candidate instanceof ECPublicKey peer))throw new GeneralSecurityException("Invalid pairing public key");
        ECPublicKey local=(ECPublicKey)ephemeral.getPublic();
        ECParameterSpec a=local.getParams(),b=peer.getParams();
        if(!a.getCurve().equals(b.getCurve())||!a.getGenerator().equals(b.getGenerator())||
            !a.getOrder().equals(b.getOrder())||a.getCofactor()!=b.getCofactor())
            throw new GeneralSecurityException("Unsupported pairing curve");
        byte[] localBytes=local.getEncoded(),canonicalPeer=peer.getEncoded();
        if(Arrays.equals(localBytes,canonicalPeer))throw new GeneralSecurityException("Pair two distinct devices");
        byte[] first=compare(localBytes,canonicalPeer)<0?localBytes:canonicalPeer;
        byte[] second=first==localBytes?canonicalPeer:localBytes;
        byte[] transcript=transcript(first,second);
        KeyAgreement agreement=KeyAgreement.getInstance("ECDH");
        agreement.init(ephemeral.getPrivate());agreement.doPhase(peer,true);
        byte[] secret=agreement.generateSecret();
        byte[] salt=MessageDigest.getInstance("SHA-256").digest("Saha paired memory v1".getBytes(StandardCharsets.UTF_8));
        byte[] prk=null,derived=null,verify=null;
        try{
            prk=hmac(salt,secret);
            derived=hmac(prk,concat("memory-key".getBytes(StandardCharsets.UTF_8),transcript,new byte[]{1}));
            verify=hmac(prk,concat("verify-code".getBytes(StandardCharsets.UTF_8),transcript,new byte[]{1}));
            String code=hex(Arrays.copyOf(verify,4)).toUpperCase(Locale.ROOT);
            return new Pair(id(localBytes),id(canonicalPeer),code.substring(0,4)+"-"+code.substring(4),new SecretKeySpec(derived,"AES"));
        }finally{
            Arrays.fill(secret,(byte)0);
            if(prk!=null)Arrays.fill(prk,(byte)0);
            if(derived!=null)Arrays.fill(derived,(byte)0);
            if(verify!=null)Arrays.fill(verify,(byte)0);
        }
    }
    private static int compare(byte[] a,byte[] b){
        for(int i=0;i<Math.min(a.length,b.length);i++){int c=Integer.compare(a[i]&255,b[i]&255);if(c!=0)return c;}
        return Integer.compare(a.length,b.length);
    }
    private static byte[] transcript(byte[] first,byte[] second)throws GeneralSecurityException{
        try{ByteArrayOutputStream bytes=new ByteArrayOutputStream();DataOutputStream out=new DataOutputStream(bytes);
            out.writeUTF("SahaDevicePair-v1");out.writeInt(first.length);out.write(first);out.writeInt(second.length);out.write(second);out.flush();return bytes.toByteArray();
        }catch(IOException impossible){throw new GeneralSecurityException(impossible);}
    }
    private static byte[] concat(byte[]... values){
        int n=0;for(byte[] v:values)n+=v.length;byte[] out=new byte[n];int i=0;
        for(byte[] v:values){System.arraycopy(v,0,out,i,v.length);i+=v.length;}return out;
    }
    private static byte[] hmac(byte[] key,byte[] value)throws GeneralSecurityException{
        Mac mac=Mac.getInstance("HmacSHA256");mac.init(new SecretKeySpec(key,"HmacSHA256"));return mac.doFinal(value);
    }
    private static String id(byte[] pub)throws GeneralSecurityException{
        return hex(Arrays.copyOf(MessageDigest.getInstance("SHA-256").digest(pub),16));
    }
    private static String hex(byte[] bytes){
        char[] out=new char[bytes.length*2],chars="0123456789abcdef".toCharArray();
        for(int i=0;i<bytes.length;i++){out[2*i]=chars[(bytes[i]>>>4)&15];out[2*i+1]=chars[bytes[i]&15];}return new String(out);
    }
}

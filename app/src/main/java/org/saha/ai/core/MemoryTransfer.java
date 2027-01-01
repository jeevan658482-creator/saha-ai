package org.saha.ai.core;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.util.*;

/**
 * Offline, authenticated note/list transfer envelope. Not a pairing protocol or a live sync
 * service. A future explicitly paired connection supplies the 256-bit key and replay state.
 * The receiver previews and merges only after owner consent; alarms, tokens and messages
 * are deliberately outside this payload.
 */
public final class MemoryTransfer {
    private MemoryTransfer(){}
    private static final byte[] MAGIC={'S','A','H','A',1};
    private static final int NONCE=12, TAG=16, MAX=512*1024, MAX_ITEMS=500, MAX_TEXT=8192;
    private static final SecureRandom RNG=new SecureRandom();
    public record Snapshot(List<String> notes,List<String> shopping){
        public Snapshot {notes=List.copyOf(notes);shopping=List.copyOf(shopping);}
    }
    public record Received(long sequence,Snapshot snapshot) {}
    static void checkId(String id){
        if(id==null||!id.matches("[A-Za-z0-9_-]{1,64}"))throw new IllegalArgumentException("Invalid paired device ID");
    }
    static void checkKey(SecretKey key){
        if(key==null||!"AES".equalsIgnoreCase(key.getAlgorithm())||key.getEncoded()==null||key.getEncoded().length!=32)
            throw new IllegalArgumentException("A 256-bit paired AES key is required");
    }
    private static byte[] aad(String sender,String recipient) throws IOException {
        checkId(sender);checkId(recipient);
        if(sender.equals(recipient))throw new IllegalArgumentException("Pair must have distinct devices");
        ByteArrayOutputStream b=new ByteArrayOutputStream();
        try(DataOutputStream d=new DataOutputStream(b)){d.write(MAGIC);d.writeUTF(sender);d.writeUTF(recipient);}
        return b.toByteArray();
    }
    private static void writeList(DataOutputStream d,List<String> values) throws IOException{
        if(values.size()>MAX_ITEMS)throw new IOException("Too many entries");
        d.writeInt(values.size());
        for(String v:values){
            if(v.isBlank())throw new IOException("Empty entry");
            byte[] bytes=v.getBytes(StandardCharsets.UTF_8);
            if(bytes.length>MAX_TEXT)throw new IOException("Entry too large");
            d.writeInt(bytes.length);d.write(bytes);
            if(d.size()>MAX)throw new IOException("Snapshot too large");
        }
    }
    private static List<String> readList(DataInputStream d) throws IOException{
        int count=d.readInt();
        if(count<0||count>MAX_ITEMS)throw new IOException("Invalid item count");
        List<String> result=new ArrayList<>(count);
        CharsetDecoder decoder=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT);
        for(int i=0;i<count;i++){
            int length=d.readInt();
            if(length<1||length>MAX_TEXT||length>d.available())throw new IOException("Invalid entry size");
            byte[] bytes=new byte[length];d.readFully(bytes);
            String value=decoder.decode(ByteBuffer.wrap(bytes)).toString();
            if(value.isBlank())throw new IOException("Empty entry");
            result.add(value);
        }
        return List.copyOf(result);
    }
    public static byte[] seal(Snapshot snapshot,SecretKey key,String sender,String recipient,long sequence)
            throws IOException,GeneralSecurityException {
        Objects.requireNonNull(snapshot);checkKey(key);
        if(sequence<1)throw new IllegalArgumentException("Invalid sequence");
        byte[] context=aad(sender,recipient),nonce=new byte[NONCE];
        RNG.nextBytes(nonce);
        ByteArrayOutputStream buf=new ByteArrayOutputStream();
        try(DataOutputStream d=new DataOutputStream(buf)){d.writeLong(sequence);writeList(d,snapshot.notes());writeList(d,snapshot.shopping());}
        if(buf.size()>MAX)throw new IOException("Snapshot too large");
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE,key,new GCMParameterSpec(TAG*8,nonce));
        cipher.updateAAD(context);
        byte[] plain=buf.toByteArray(),encrypted;
        try{encrypted=cipher.doFinal(plain);}finally{Arrays.fill(plain,(byte)0);}
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        out.write(MAGIC);out.write(nonce);out.write(encrypted);
        return out.toByteArray();
    }
    /** Call with the receiver's last committed sequence; persist a newer sequence atomically with approved import. */
    public static Received open(byte[] envelope,SecretKey key,String sender,String recipient,long lastAccepted)
            throws IOException,GeneralSecurityException {
        checkKey(key);
        if(lastAccepted<0||envelope==null||envelope.length<MAGIC.length+NONCE+TAG+16||envelope.length>MAX+MAGIC.length+NONCE+TAG)
            throw new IOException("Invalid envelope length");
        if(!Arrays.equals(MAGIC,Arrays.copyOf(envelope,MAGIC.length)))throw new IOException("Unsupported envelope version");
        byte[] nonce=Arrays.copyOfRange(envelope,MAGIC.length,MAGIC.length+NONCE);
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(TAG*8,nonce));
        cipher.updateAAD(aad(sender,recipient));
        byte[] plain=cipher.doFinal(envelope,MAGIC.length+NONCE,envelope.length-MAGIC.length-NONCE);
        try(DataInputStream d=new DataInputStream(new ByteArrayInputStream(plain))){
            long sequence=d.readLong();
            if(sequence<=lastAccepted)throw new IOException("Replay or stale sequence");
            Snapshot result=new Snapshot(readList(d),readList(d));
            if(d.available()!=0)throw new IOException("Unexpected payload");
            return new Received(sequence,result);
        }finally{Arrays.fill(plain,(byte)0);}
    }
}

package org.saha.ai.core;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.Arrays;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

/** Single transfer, explicitly paired peers only. Network address is never a trust signal.
 * The transport supplies bounded timeouts and cancellation. The caller still previews
 * and commits the received snapshot atomically after owner confirmation.
 */
public final class PeerLanProtocol {
    private PeerLanProtocol(){}
    private static final byte[] MAGIC={'S','L','A','N',1};
    private static final int NONCE=32, MAC=32, MAX=512*1024+33;
    private static final SecureRandom RANDOM=new SecureRandom();

    /** Literal RFC1918 address, no DNS, IPv6, loopback, multicast or public destination. */
    public static InetAddress privateAddress(String literal)throws IOException{
        if(literal==null||!literal.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}"))throw new IOException("Use a private Wi-Fi IPv4 address");
        String[] p=literal.split("\\.");byte[] b=new byte[4];int[] v=new int[4];
        for(int i=0;i<4;i++){if(p[i].length()>1&&p[i].startsWith("0"))throw new IOException("Invalid IP address");v[i]=Integer.parseInt(p[i]);if(v[i]>255)throw new IOException("Invalid IP address");b[i]=(byte)v[i];}
        if(!(v[0]==10||(v[0]==172&&v[1]>=16&&v[1]<=31)||(v[0]==192&&v[1]==168)))throw new IOException("Only private Wi-Fi destinations are supported");
        if(v[3]==0||v[3]==255)throw new IOException("Use the peer device address, not a network or broadcast address");
        return InetAddress.getByAddress(b);
    }
    public static int port(String value)throws IOException{
        if(value==null||!value.matches("[0-9]{4,5}"))throw new IOException("Invalid transfer port");
        int p=Integer.parseInt(value);if(p<1024||p>65535)throw new IOException("Invalid transfer port");return p;
    }
    private static byte[] nonce(){byte[] b=new byte[NONCE];RANDOM.nextBytes(b);return b;}
    private static byte[] read(DataInputStream in,int len)throws IOException{byte[] b=new byte[len];in.readFully(b);return b;}
    private static byte[] digest(byte[] b)throws GeneralSecurityException{return MessageDigest.getInstance("SHA-256").digest(b);}
    private static byte[] mac(SecretKey key,String type,String sender,String receiver,byte[] s,byte[] r,byte[] body)throws IOException,GeneralSecurityException{
        MemoryTransfer.checkKey(key);MemoryTransfer.checkId(sender);MemoryTransfer.checkId(receiver);
        if(sender.equals(receiver))throw new GeneralSecurityException("Distinct peers required");
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(DataOutputStream out=new DataOutputStream(bytes)){out.write(MAGIC);out.writeUTF(type);out.writeUTF(sender);out.writeUTF(receiver);out.write(s);out.write(r);out.write(body);}
        // Domain separation from the AES-GCM envelope key.
        byte[] material=key.getEncoded(),sub=null;
        try{
            Mac h=Mac.getInstance("HmacSHA256");h.init(new SecretKeySpec(material,"HmacSHA256"));sub=h.doFinal("Saha-LAN-authentication-v1".getBytes(StandardCharsets.UTF_8));
            h.init(new SecretKeySpec(sub,"HmacSHA256"));return h.doFinal(bytes.toByteArray());
        }finally{Arrays.fill(material,(byte)0);if(sub!=null)Arrays.fill(sub,(byte)0);}
    }
    private static void verify(byte[] actual,byte[] expected)throws GeneralSecurityException{
        if(!MessageDigest.isEqual(actual,expected))throw new GeneralSecurityException("Paired peer authentication failed");
    }
    private static void checkHeader(DataInputStream in)throws IOException{
        if(!Arrays.equals(read(in,MAGIC.length),MAGIC))throw new IOException("Unsupported LAN transfer");
    }
    /** Only sends ciphertext after authenticating the receiver. Receipt means preview-ready, not merged. */
    public static void send(InputStream input,OutputStream output,SecretKey key,String sender,String recipient,byte[] envelope)throws IOException,GeneralSecurityException{
        if(envelope==null||envelope.length<49||envelope.length>MAX)throw new IOException("Invalid transfer envelope");
        DataInputStream in=new DataInputStream(input);DataOutputStream out=new DataOutputStream(output);
        byte[] s=nonce();out.write(MAGIC);out.write(s);out.flush();
        checkHeader(in);byte[] r=read(in,NONCE);
        verify(read(in,MAC),mac(key,"receiver",sender,recipient,s,r,new byte[0]));
        byte[] hash=digest(envelope);
        out.writeInt(envelope.length);out.write(envelope);out.write(mac(key,"sender",sender,recipient,s,r,hash));out.flush();
        verify(read(in,MAC),mac(key,"preview-received",sender,recipient,s,r,hash));
    }
    /** No stores or side effects: caller receives a verified snapshot and still asks to merge. */
    public static MemoryTransfer.Received receive(InputStream input,OutputStream output,SecretKey key,String sender,String recipient,long lastAccepted)throws IOException,GeneralSecurityException{
        DataInputStream in=new DataInputStream(input);DataOutputStream out=new DataOutputStream(output);
        checkHeader(in);byte[] s=read(in,NONCE),r=nonce();
        out.write(MAGIC);out.write(r);out.write(mac(key,"receiver",sender,recipient,s,r,new byte[0]));out.flush();
        int length=in.readInt();if(length<49||length>MAX)throw new IOException("Invalid transfer length");
        byte[] envelope=read(in,length),hash=digest(envelope);
        verify(read(in,MAC),mac(key,"sender",sender,recipient,s,r,hash));
        var snapshot=MemoryTransfer.open(envelope,key,sender,recipient,lastAccepted);
        out.write(mac(key,"preview-received",sender,recipient,s,r,hash));out.flush();return snapshot;
    }
}

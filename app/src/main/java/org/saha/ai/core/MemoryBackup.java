package org.saha.ai.core;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/** Password-protected, explicitly shared notes/list file; not a cloud account or live sync. */
public final class MemoryBackup {
    private MemoryBackup(){}
    private static final byte[] MAGIC={'S','A','H','B',1};
    private static final int SALT_BYTES=16,ITERATIONS=600_000;
    public static final int MAX_FILE_BYTES=513*1024;
    private static final String SENDER="backup",RECIPIENT="owner";
    private static final SecureRandom RNG=new SecureRandom();
    private static SecretKeySpec key(char[] password,byte[] salt) throws GeneralSecurityException{
        if(password==null||password.length<12||password.length>128)
            throw new IllegalArgumentException("Use a passphrase of 12 to 128 characters.");
        PBEKeySpec spec=new PBEKeySpec(password,salt,ITERATIONS,256);
        byte[] material=null;
        try{
            material=SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            return new SecretKeySpec(material,"AES");
        }finally{spec.clearPassword();if(material!=null)Arrays.fill(material,(byte)0);}
    }
    public static byte[] seal(MemoryTransfer.Snapshot snapshot,char[] password) throws IOException,GeneralSecurityException{
        byte[] salt=new byte[SALT_BYTES];RNG.nextBytes(salt);
        byte[] payload=MemoryTransfer.seal(snapshot,key(password,salt),SENDER,RECIPIENT,1);
        byte[] result=new byte[MAGIC.length+salt.length+payload.length];
        if(result.length>MAX_FILE_BYTES)throw new IOException("Backup is too large.");
        System.arraycopy(MAGIC,0,result,0,MAGIC.length);
        System.arraycopy(salt,0,result,MAGIC.length,salt.length);
        System.arraycopy(payload,0,result,MAGIC.length+salt.length,payload.length);
        return result;
    }
    public static MemoryTransfer.Snapshot open(byte[] bytes,char[] password) throws IOException,GeneralSecurityException{
        if(bytes==null||bytes.length<=MAGIC.length+SALT_BYTES||bytes.length>MAX_FILE_BYTES||
            !Arrays.equals(MAGIC,Arrays.copyOf(bytes,MAGIC.length)))throw new IOException("Invalid backup file.");
        byte[] salt=Arrays.copyOfRange(bytes,MAGIC.length,MAGIC.length+SALT_BYTES);
        byte[] payload=Arrays.copyOfRange(bytes,MAGIC.length+SALT_BYTES,bytes.length);
        return MemoryTransfer.open(payload,key(password,salt),SENDER,RECIPIENT,0).snapshot();
    }
}

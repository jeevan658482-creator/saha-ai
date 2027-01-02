package org.saha.ai.core;

import java.io.*;
import java.nio.file.*;
import java.util.Arrays;
import java.security.MessageDigest;
import java.util.function.BooleanSupplier;
import java.util.function.LongConsumer;

/** Bounded, atomic import of a user-picked GGUF stream into a fixed private filename. */
public final class LocalModelImport {
    public static final long MAX_BYTES=2L*1024*1024*1024;
    public static final long RESERVE_BYTES=300_000_000L;
    private static final byte[] MAGIC={'G','G','U','F'};
    private static final byte[] LITERT_MAGIC={'L','I','T','E','R','T','L','M'};
    private LocalModelImport(){}
    public static synchronized long copyGguf(InputStream source, File privateDir,long maxBytes) throws IOException{
        return copy(source,privateDir,maxBytes,MAGIC,"chosen-model.gguf",-1,null,null,()->false,n->{});
    }
    public static synchronized long copyLiteRt(InputStream source, File privateDir,long maxBytes) throws IOException{
        return copy(source,privateDir,maxBytes,LITERT_MAGIC,"chosen-model.litertlm",-1,null,null,()->false,n->{});
    }
    /** A known document size is advisory until the bounded stream is fully read. */
    public static long allowedCopyBytes(long declaredBytes,long freeBytes) throws IOException{
        if(declaredBytes==0||declaredBytes>MAX_BYTES||declaredBytes< -1)throw new IOException("Selected file is empty or exceeds the 2 GiB model limit.");
        if(freeBytes<=RESERVE_BYTES)throw new IOException("Not enough free storage for a private model copy.");
        long allowed=Math.min(MAX_BYTES,freeBytes-RESERVE_BYTES);
        if(declaredBytes>allowed)throw new IOException("Not enough free storage for a private model copy.");
        return allowed;
    }
    /** Bounded stream import preserving the old file; never trusts provider size alone. */
    public static synchronized long copyChecked(InputStream source,File privateDir,boolean liteRt,long declaredBytes,java.util.function.LongSupplier freeBytes)throws IOException{
        if(freeBytes==null)throw new IllegalArgumentException("Space check required.");
        long maximum=allowedCopyBytes(declaredBytes,freeBytes.getAsLong());
        return copy(source,privateDir,maximum,liteRt?LITERT_MAGIC:MAGIC,liteRt?"chosen-model.litertlm":"chosen-model.gguf",declaredBytes,freeBytes,null,()->false,n->{});
    }
    /** Downloads use an exact pinned size and SHA; existing copy survives every failed transfer. */
    public static synchronized long copyVerifiedGguf(InputStream source,File privateDir,long expectedBytes,String sha,
            java.util.function.LongSupplier freeBytes,BooleanSupplier stopped,LongConsumer progress)throws IOException{
        if(expectedBytes<=MAGIC.length||sha==null||!sha.matches("[0-9a-f]{64}")||freeBytes==null||stopped==null||progress==null)
            throw new IllegalArgumentException("Invalid verified model metadata.");
        allowedCopyBytes(expectedBytes,freeBytes.getAsLong());
        return copy(source,privateDir,expectedBytes,MAGIC,"chosen-model.gguf",expectedBytes,freeBytes,sha,stopped,progress);
    }
    private static void checkStopped(BooleanSupplier stopped)throws InterruptedIOException{
        if(Thread.currentThread().isInterrupted()||stopped.getAsBoolean())throw new InterruptedIOException("Model transfer cancelled.");
    }
    /** Removes only the previously reviewed private imported copy; never the selected source document. */
    public static synchronized boolean remove(File privateDir, boolean liteRt,long expectedBytes,long expectedModified) throws IOException{
        if(privateDir==null||expectedBytes<=0||expectedModified<=0)return false;
        Path path=privateDir.getCanonicalFile().toPath().resolve(liteRt?"chosen-model.litertlm":"chosen-model.gguf");
        if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS))return false;
        var attrs=Files.readAttributes(path,java.nio.file.attribute.BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);
        if(attrs.size()!=expectedBytes||attrs.lastModifiedTime().toMillis()!=expectedModified)return false;
        return Files.deleteIfExists(path);
    }
    private static long copy(InputStream source,File privateDir,long maxBytes,byte[] magic,String filename,long declaredBytes,java.util.function.LongSupplier freeBytes,String sha,BooleanSupplier stopped,LongConsumer progress) throws IOException{
        if(source==null||privateDir==null||maxBytes<magic.length||maxBytes>MAX_BYTES)throw new IllegalArgumentException("Invalid import parameters.");
        if(!privateDir.isDirectory()&&!privateDir.mkdirs())throw new IOException("Cannot create private model directory.");
        File directory=privateDir.getCanonicalFile();
        Path output=directory.toPath().resolve(filename);
        MessageDigest digest=null;
        if(sha!=null)try{digest=MessageDigest.getInstance("SHA-256");}catch(java.security.NoSuchAlgorithmException e){throw new IOException("Checksum unavailable.",e);}
        checkStopped(stopped);
        Path temporary=Files.createTempFile(directory.toPath(),"import-",".tmp");
        try{
            byte[] header=new byte[magic.length];
            int offset=0;
            while(offset<header.length){
                checkStopped(stopped);
                int n=source.read(header,offset,header.length-offset);
                if(n<=0)throw new IOException("Incomplete model header.");
                offset+=n;
            }
            if(!Arrays.equals(header,magic))throw new IOException("Choose a matching model file.");
            long size=header.length;
            long nextSpaceCheck=0;
            if(freeBytes!=null&&freeBytes.getAsLong()<RESERVE_BYTES+header.length)throw new IOException("Free storage changed during model import.");
            try(FileOutputStream stream=new FileOutputStream(temporary.toFile())){
                stream.write(header);
                if(digest!=null)digest.update(header);
                byte[] buffer=new byte[65536];
                while(true){
                    checkStopped(stopped);
                    int n=source.read(buffer);
                    checkStopped(stopped);
                    if(n==-1)break;
                    if(n==0)continue;
                    if(n>maxBytes-size)throw new IOException("Model stream exceeded its allowed copy size.");
                    if(declaredBytes>=0&&n>declaredBytes-size)throw new IOException("Model stream exceeds declared document size.");
                    if(freeBytes!=null&&size>=nextSpaceCheck){
                        if(freeBytes.getAsLong()<RESERVE_BYTES+Math.min(8L*1024*1024,maxBytes-size))throw new IOException("Free storage changed during model import.");
                        nextSpaceCheck=size+8L*1024*1024;
                    }
                    stream.write(buffer,0,n);size+=n;
                    if(digest!=null)digest.update(buffer,0,n);
                    progress.accept(size);
                }
                if(size<=magic.length||declaredBytes>=0&&size!=declaredBytes)throw new IOException("Incomplete model file or document size changed.");
                if(freeBytes!=null&&freeBytes.getAsLong()<RESERVE_BYTES)throw new IOException("Free storage changed during model import.");
                if(digest!=null&&!sha.equals(hex(digest.digest())))throw new IOException("Model checksum mismatch.");
                stream.getFD().sync();
            }
            checkStopped(stopped);
            Files.move(temporary,output,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            return size;
        }finally{Files.deleteIfExists(temporary);}
    }
    private static String hex(byte[] bytes){
        StringBuilder out=new StringBuilder(bytes.length*2);
        for(byte b:bytes)out.append(Character.forDigit((b>>4)&15,16)).append(Character.forDigit(b&15,16));
        return out.toString();
    }
}

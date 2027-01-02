package org.saha.ai.core;

import java.io.*;
import java.nio.file.*;
import java.util.Arrays;

/** Bounded, atomic import of a user-picked GGUF stream into a fixed private filename. */
public final class LocalModelImport {
    public static final long MAX_BYTES=2L*1024*1024*1024;
    public static final long RESERVE_BYTES=300_000_000L;
    private static final byte[] MAGIC={'G','G','U','F'};
    private static final byte[] LITERT_MAGIC={'L','I','T','E','R','T','L','M'};
    private LocalModelImport(){}
    public static synchronized long copyGguf(InputStream source, File privateDir,long maxBytes) throws IOException{
        return copy(source,privateDir,maxBytes,MAGIC,"chosen-model.gguf",-1,null);
    }
    public static synchronized long copyLiteRt(InputStream source, File privateDir,long maxBytes) throws IOException{
        return copy(source,privateDir,maxBytes,LITERT_MAGIC,"chosen-model.litertlm",-1,null);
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
        return copy(source,privateDir,maximum,liteRt?LITERT_MAGIC:MAGIC,liteRt?"chosen-model.litertlm":"chosen-model.gguf",declaredBytes,freeBytes);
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
    private static long copy(InputStream source,File privateDir,long maxBytes,byte[] magic,String filename,long declaredBytes,java.util.function.LongSupplier freeBytes) throws IOException{
        if(source==null||privateDir==null||maxBytes<magic.length||maxBytes>MAX_BYTES)throw new IllegalArgumentException("Invalid import parameters.");
        if(!privateDir.isDirectory()&&!privateDir.mkdirs())throw new IOException("Cannot create private model directory.");
        File directory=privateDir.getCanonicalFile();
        Path output=directory.toPath().resolve(filename);
        Path temporary=Files.createTempFile(directory.toPath(),"import-",".tmp");
        try{
            byte[] header=new byte[magic.length];
            int offset=0;
            while(offset<header.length){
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
                byte[] buffer=new byte[65536];
                for(int n;(n=source.read(buffer))!=-1;){
                    if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Import cancelled.");
                    if(n==0)continue;
                    if(n>maxBytes-size)throw new IOException("Model stream exceeded its allowed copy size.");
                    if(declaredBytes>=0&&n>declaredBytes-size)throw new IOException("Model stream exceeds declared document size.");
                    if(freeBytes!=null&&size>=nextSpaceCheck){
                        if(freeBytes.getAsLong()<RESERVE_BYTES+Math.min(8L*1024*1024,maxBytes-size))throw new IOException("Free storage changed during model import.");
                        nextSpaceCheck=size+8L*1024*1024;
                    }
                    stream.write(buffer,0,n);size+=n;
                }
                if(size<=magic.length||declaredBytes>=0&&size!=declaredBytes)throw new IOException("Incomplete model file or document size changed.");
                if(freeBytes!=null&&freeBytes.getAsLong()<RESERVE_BYTES)throw new IOException("Free storage changed during model import.");
                stream.getFD().sync();
            }
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Import cancelled.");
            Files.move(temporary,output,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            return size;
        }finally{Files.deleteIfExists(temporary);}
    }
}

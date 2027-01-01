package org.saha.ai.core;

import java.io.*;
import java.nio.file.*;
import java.util.Arrays;

/** Bounded, atomic import of a user-picked GGUF stream into a fixed private filename. */
public final class LocalModelImport {
    public static final long MAX_BYTES=2L*1024*1024*1024;
    private static final byte[] MAGIC={'G','G','U','F'};
    private LocalModelImport(){}
    public static long copyGguf(InputStream source, File privateDir,long maxBytes) throws IOException{
        if(source==null||privateDir==null||maxBytes<4||maxBytes>MAX_BYTES)throw new IllegalArgumentException("Invalid import parameters.");
        if(!privateDir.isDirectory()&&!privateDir.mkdirs())throw new IOException("Cannot create private model directory.");
        File directory=privateDir.getCanonicalFile();
        Path output=directory.toPath().resolve("chosen-model.gguf");
        Path temporary=Files.createTempFile(directory.toPath(),"import-",".tmp");
        try{
            byte[] header=new byte[4];
            int offset=0;
            while(offset<header.length){
                int n=source.read(header,offset,header.length-offset);
                if(n<=0)throw new IOException("Incomplete GGUF header.");
                offset+=n;
            }
            if(!Arrays.equals(header,MAGIC))throw new IOException("Choose a GGUF file.");
            long size=header.length;
            try(FileOutputStream stream=new FileOutputStream(temporary.toFile())){
                stream.write(header);
                byte[] buffer=new byte[65536];
                for(int n;(n=source.read(buffer))!=-1;){
                    if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Import cancelled.");
                    if(n==0)continue;
                    if(n>maxBytes-size)throw new IOException("Model exceeds the 2 GB trial limit.");
                    stream.write(buffer,0,n);size+=n;
                }
                if(size<=4)throw new IOException("Incomplete GGUF file.");
                stream.getFD().sync();
            }
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Import cancelled.");
            Files.move(temporary,output,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            return size;
        }finally{Files.deleteIfExists(temporary);}
    }
}

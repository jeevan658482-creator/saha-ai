package org.saha.ai.core;

import java.io.*;
import java.net.*;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.LongConsumer;
import java.util.function.LongSupplier;

/** Explicit user-confirmed downloads only. Catalog entries pin the source, byte length and full-file digest. */
public final class ModelDownload {
    private ModelDownload(){}
    public enum Model {
        QWEN25("Qwen2.5-1.5B-Instruct Q3_K_M (recommended)", "Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/a615a81362316d7b9f5a7a9c4313adfdf9b54588/qwen2.5-1.5b-instruct-q3_k_m.gguf",924455968L,"58cb5c05ecef48e82961f1a2be6544145ea26136f69dddda4bbbd092f0e4b993"),
        QWEN3("Qwen3-1.7B Q4_K_M", "ggml-org/Qwen3-1.7B-GGUF/resolve/daeb8e2d528a760970442092f6bf1e55c3b659eb/Qwen3-1.7B-Q4_K_M.gguf",1282439264L,"d2387ca2dbfee2ffabce7120d3770dadca0b293052bc2f0e138fdc940d9bc7b5"),
        SMOLLM3("SmolLM3-3B Q4_K_M", "ggml-org/SmolLM3-3B-GGUF/resolve/4965cb60b150737b68a0408c36aeefb65078f894/SmolLM3-Q4_K_M.gguf",1915305312L,"8334b850b7bd46238c16b0c550df2138f0889bf433809008cc17a8b05761863e");
        public final String label,source,sha;
        public final long bytes;
        Model(String label,String path,long bytes,String sha){this.label=label;this.source="https://huggingface.co/"+path;this.bytes=bytes;this.sha=sha;}
        public String guidance(){
            return switch(this){
                case QWEN25 -> "Lightweight candidate • development CPU peak sampled RAM 1.30 GB.";
                case QWEN3 -> "Alternative • development CPU peak sampled RAM 2.18 GB.";
                case SMOLLM3 -> "Higher-capacity candidate • development CPU peak sampled RAM 3.45 GB.";
            };
        }
        public String description(){return label+" • "+String.format(java.util.Locale.ROOT,"%.2f GB",bytes/1_000_000_000.0)+" • Apache-2.0";}
    }
    private static final Set<String> HOSTS=Set.of("huggingface.co","us.aws.cdn.hf.co","us.gcp.cdn.hf.co","cdn-lfs-us-1.hf.co","cdn-lfs-eu-1.hf.co","cas-bridge.xethub.hf.co");
    public static URI trusted(URI uri)throws IOException{
        if(uri==null||!"https".equalsIgnoreCase(uri.getScheme())||uri.getHost()==null||
            !HOSTS.contains(uri.getHost().toLowerCase(java.util.Locale.ROOT))||uri.getUserInfo()!=null||
            (uri.getPort()!=-1&&uri.getPort()!=443)||uri.getFragment()!=null)throw new IOException("Model download source is not allowed.");
        return uri;
    }
    @FunctionalInterface public interface ConnectionFactory { HttpURLConnection open(URI uri)throws IOException; }
    public static long download(Model model,File dir,LongSupplier free,BooleanSupplier stopped,LongConsumer progress)throws IOException{
        return transfer(URI.create(model.source),model.bytes,model.sha,dir,free,stopped,progress,
                uri->(HttpURLConnection)uri.toURL().openConnection());
    }
    /** Android can bind every request to the exact network the user consented to. */
    public static long download(Model model,File dir,LongSupplier free,BooleanSupplier stopped,LongConsumer progress,
                                ConnectionFactory factory)throws IOException{
        return transfer(URI.create(model.source),model.bytes,model.sha,dir,free,stopped,progress,factory);
    }
    static long transfer(URI source,long bytes,String sha,File dir,LongSupplier free,BooleanSupplier stopped,
                         LongConsumer progress,ConnectionFactory factory)throws IOException{
        LocalModelImport.allowedCopyBytes(bytes,free.getAsLong());
        URI uri=trusted(source);
        for(int hops=0;hops<=4;hops++){
            ensureRunning(stopped);
            HttpURLConnection c=factory.open(uri);
            try{
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(15000);c.setReadTimeout(15000);
                c.setRequestMethod("GET");c.setUseCaches(false);
                c.setRequestProperty("Accept-Encoding","identity");
                int code=c.getResponseCode();
                ensureRunning(stopped);
                if(code==301||code==302||code==303||code==307||code==308){
                    String location=c.getHeaderField("Location");
                    if(location==null||hops==4)throw new IOException("Model redirect is missing or excessive.");
                    try{uri=trusted(uri.resolve(location));}catch(IllegalArgumentException e){throw new IOException("Invalid model redirect.");}
                    continue;
                }
                if(code!=200)throw new IOException("Model server did not return a complete file.");
                long length=c.getContentLengthLong();
                if(length>=0&&length!=bytes)throw new IOException("Model download size mismatch.");
                String encoding=c.getContentEncoding();
                if(encoding!=null&&!"identity".equalsIgnoreCase(encoding))throw new IOException("Unexpected model encoding.");
                try(InputStream in=c.getInputStream()){
                    return LocalModelImport.copyVerifiedGguf(in,dir,bytes,sha,free,stopped,progress);
                }
            }finally{c.disconnect();}
        }
        throw new IOException("Too many model redirects.");
    }
    private static void ensureRunning(BooleanSupplier stopped)throws InterruptedIOException{
        if(stopped.getAsBoolean()||Thread.currentThread().isInterrupted())throw new InterruptedIOException("Model download cancelled.");
    }
}

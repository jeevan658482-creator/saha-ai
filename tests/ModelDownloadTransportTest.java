package org.saha.ai.core;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.atomic.*;
public final class ModelDownloadTransportTest {
    static int checks=0;
    static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);checks++;}
    static final URI ROOT=URI.create("https://huggingface.co/fake-synthetic-fixture");
    static final byte[] OLD={'G','G','U','F',1,2,3}, NEW={'G','G','U','F',4,5,6,7,8};
    static final long FREE=LocalModelImport.RESERVE_BYTES+10000000;
    static final class Mock extends HttpURLConnection {
        final int code; final byte[] data; final long length; final String location,encoding;
        boolean disconnected,opened;
        Mock(URI u,int code,byte[] data,long length,String location,String encoding)throws IOException{
            super(u.toURL());this.code=code;this.data=data;this.length=length;this.location=location;this.encoding=encoding;
        }
        public void connect(){}
        public void disconnect(){disconnected=true;}
        public boolean usingProxy(){return false;}
        public int getResponseCode(){return code;}
        public String getHeaderField(String k){return "Location".equals(k)?location:null;}
        public long getContentLengthLong(){return length;}
        public String getContentEncoding(){return encoding;}
        public InputStream getInputStream(){opened=true;return new ByteArrayInputStream(data);}
    }
    static String sha(byte[] data)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));}
    static void reject(File dir,Mock m,byte[] data,String hash,String label)throws Exception{
        try{ModelDownload.transfer(ROOT,data.length,hash,dir,()->FREE,()->false,n->{},uri->m);throw new AssertionError("accepted "+label);}
        catch(IOException expected){check(m.disconnected,label+" disconnected");}
        check(Arrays.equals(Files.readAllBytes(dir.toPath().resolve("chosen-model.gguf")),NEW),label+" retains prior model");
        check(Objects.requireNonNull(dir.list()).length==1,label+" temporary cleaned");
    }
    public static void main(String[] args)throws Exception{
        File dir=Files.createTempDirectory("synthetic-download-test").toFile();
        Path installed=dir.toPath().resolve("chosen-model.gguf");Files.write(installed,OLD);
        String sha=sha(NEW);
        var first=new Mock(ROOT,302,new byte[0],0,"https://us.aws.cdn.hf.co/fixture","identity");
        var second=new Mock(URI.create("https://us.aws.cdn.hf.co/fixture"),200,NEW,NEW.length,null,"identity");
        var opened=new ArrayList<URI>();var progress=new AtomicLong();
        long count=ModelDownload.transfer(ROOT,NEW.length,sha,dir,()->FREE,()->false,progress::set,uri->{opened.add(uri);return opened.size()==1?first:second;});
        check(count==NEW.length&&progress.get()==NEW.length,"complete redirect transfer reports exact size");
        check(opened.size()==2&&opened.get(1).getHost().equals("us.aws.cdn.hf.co"),"trusted final host selected");
        check(first.disconnected&&second.disconnected&&!first.opened&&second.opened,"only final body opened and both closed");
        check(!first.getInstanceFollowRedirects()&&!second.getInstanceFollowRedirects(),"automatic redirect disabled");
        check(second.getRequestMethod().equals("GET")&&"identity".equals(second.getRequestProperty("Accept-Encoding")),"exact uncompressed body requested");
        check(second.getConnectTimeout()==15000&&second.getReadTimeout()==15000,"bounded network timeout");
        check(Arrays.equals(Files.readAllBytes(installed),NEW)&&Objects.requireNonNull(dir.list()).length==1,"verified exact atomic replacement");
        reject(dir,new Mock(ROOT,206,NEW,NEW.length,null,null),NEW,sha,"partial HTTP");
        reject(dir,new Mock(ROOT,200,NEW,NEW.length+1,null,null),NEW,sha,"wrong length");
        reject(dir,new Mock(ROOT,200,NEW,NEW.length,null,"gzip"),NEW,sha,"unexpected encoding");
        reject(dir,new Mock(ROOT,200,OLD,-1,null,null),NEW,sha,"truncated unknown length");
        reject(dir,new Mock(ROOT,200,NEW,NEW.length,null,null),NEW,sha(OLD),"incorrect checksum");
        var cancel=new AtomicBoolean(false);var cm=new Mock(ROOT,200,NEW,NEW.length,null,null);
        try{ModelDownload.transfer(ROOT,NEW.length,sha,dir,()->FREE,cancel::get,n->cancel.set(true),uri->cm);throw new AssertionError("cancel committed");}catch(IOException expected){check(cm.disconnected,"cancel disconnects");}
        check(Arrays.equals(Files.readAllBytes(installed),NEW)&&Objects.requireNonNull(dir.list()).length==1,"cancel retains old file and cleans temporary");
        var bad=new Mock(ROOT,302,new byte[0],0,"https://example.invalid/fixture",null);var requests=new AtomicInteger();
        try{ModelDownload.transfer(ROOT,NEW.length,sha,dir,()->FREE,()->false,n->{},uri->{requests.incrementAndGet();return bad;});throw new AssertionError("unsafe redirect");}catch(IOException expected){check(requests.get()==1&&!bad.opened&&bad.disconnected,"blocked cross-origin redirect before fetch");}
        requests.set(0);
        try{ModelDownload.transfer(ROOT,NEW.length,sha,dir,()->FREE,()->false,n->{},uri->{requests.incrementAndGet();return new Mock(uri,302,new byte[0],0,ROOT.toString(),null);});throw new AssertionError("infinite redirect");}catch(IOException expected){check(requests.get()==5,"redirect chain capped");}catch(Exception e){throw new AssertionError(e);}
        check(Arrays.equals(Files.readAllBytes(installed),NEW)&&Objects.requireNonNull(dir.list()).length==1,"all reject paths preserve previous file");
        Files.delete(installed);Files.delete(dir.toPath());
        System.out.println("SAHA_MODEL_TRANSPORT_PASS "+checks+" checks; simulated HTTP only, no network or trained weights.");
    }
}

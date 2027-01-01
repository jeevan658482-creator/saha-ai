package org.saha.ai;

import android.content.Context;
import android.net.*;
import java.io.*;
import java.net.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.saha.ai.core.PeerLanProtocol;
import org.saha.ai.core.MemoryTransfer;

/** One explicit foreground transfer. Never discovers hosts or listens on a wildcard address. */
final class PeerLanSession implements AutoCloseable{
    static final int WINDOW_MS=90_000, IO_MS=10_000;
    private final Network network;
    private final InetAddress address;
    private final int prefix;
    private final AtomicBoolean cancelled=new AtomicBoolean();
    private final ScheduledExecutorService timer=Executors.newSingleThreadScheduledExecutor();
    private ServerSocket listener;private Socket socket;
    private PeerLanSession(Network network,InetAddress address,int prefix){
        this.network=network;this.address=address;this.prefix=prefix;
        timer.schedule(this::close,WINDOW_MS,TimeUnit.MILLISECONDS);
    }
    static PeerLanSession open(Context context)throws IOException{
        ConnectivityManager cm=(ConnectivityManager)context.getSystemService(Context.CONNECTIVITY_SERVICE);
        if(cm==null)throw new IOException("Wi-Fi not connected");
        Network n=cm.getActiveNetwork();NetworkCapabilities cap=n==null?null:cm.getNetworkCapabilities(n);
        LinkProperties link=n==null?null:cm.getLinkProperties(n);
        if(cap==null||link==null||!cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)||cap.hasTransport(NetworkCapabilities.TRANSPORT_VPN))throw new IOException("Connect both devices to trusted Wi-Fi first");
        for(LinkAddress a:link.getLinkAddresses())if(a.getAddress() instanceof Inet4Address){
            try{return new PeerLanSession(n,PeerLanProtocol.privateAddress(a.getAddress().getHostAddress()),a.getPrefixLength());}catch(IOException ignore){}
        }
        throw new IOException("No private Wi-Fi IPv4 address");
    }
    private boolean sameSubnet(InetAddress remote){
        byte[] a=address.getAddress(),b=remote.getAddress();
        if(b.length!=4||prefix<8||prefix>30)return false;
        for(int i=0;i<4;i++){int bits=Math.max(0,Math.min(8,prefix-i*8));int mask=bits==0?0:(255<<(8-bits))&255;if(((a[i]^b[i])&mask)!=0)return false;}
        return true;
    }
    private synchronized void assertOpen()throws IOException{if(cancelled.get())throw new IOException("Transfer stopped");}
    synchronized String listen()throws IOException{
        assertOpen();if(listener!=null||socket!=null)throw new IOException("Already running");
        listener=new ServerSocket();listener.bind(new InetSocketAddress(address,0),1);listener.setSoTimeout(WINDOW_MS);
        return address.getHostAddress()+":"+listener.getLocalPort();
    }
    MemoryTransfer.Received receive(DevicePairStore.Peer peer,long lastAccepted)throws Exception{
        ServerSocket server;synchronized(this){assertOpen();if(listener==null)throw new IOException("Not listening");server=listener;}
        try(Socket accepted=server.accept()){
            synchronized(this){assertOpen();socket=accepted;}
            if(!sameSubnet(accepted.getInetAddress()))throw new IOException("Outside the local subnet");
            accepted.setSoTimeout(IO_MS);
            return PeerLanProtocol.receive(accepted.getInputStream(),accepted.getOutputStream(),peer.key(),peer.peerId(),peer.localId(),lastAccepted);
        }finally{close();}
    }
    void send(String literal,String port,DevicePairStore.Peer peer,byte[] encrypted)throws Exception{
        InetAddress remote=PeerLanProtocol.privateAddress(literal);int p=PeerLanProtocol.port(port);
        if(!sameSubnet(remote)||remote.equals(address))throw new IOException("Choose the paired device on this Wi-Fi subnet");
        try(Socket connected=network.getSocketFactory().createSocket()){
            synchronized(this){assertOpen();socket=connected;}
            connected.connect(new InetSocketAddress(remote,p),IO_MS);connected.setSoTimeout(IO_MS);
            PeerLanProtocol.send(connected.getInputStream(),connected.getOutputStream(),peer.key(),peer.localId(),peer.peerId(),encrypted);
        }finally{close();}
    }
    boolean stopped(){return cancelled.get();}
    @Override public synchronized void close(){
        cancelled.set(true);
        if(listener!=null)try{listener.close();}catch(IOException ignore){}
        if(socket!=null)try{socket.close();}catch(IOException ignore){}
        timer.shutdownNow();
    }
}

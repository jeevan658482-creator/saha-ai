package org.saha.ai.core;

/** A one-request cancellation gate; the caller runs any returned abort outside the UI thread. */
public final class RequestCancellation {
    private boolean cancelled;
    private Runnable abort;
    public synchronized boolean attach(Runnable action){
        if(action==null)throw new IllegalArgumentException("Missing abort action");
        if(cancelled)return false;
        if(abort!=null)throw new IllegalStateException("Abort already attached");
        abort=action;return true;
    }
    public synchronized void detach(){abort=null;}
    public synchronized boolean cancelled(){return cancelled;}
    public synchronized Runnable cancel(){
        if(cancelled)return null;
        cancelled=true;Runnable action=abort;abort=null;return action;
    }
}

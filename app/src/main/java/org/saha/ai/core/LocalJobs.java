package org.saha.ai.core;

import java.util.Objects;
import java.util.concurrent.*;

/** One process-local model or model-file job at a time. Only that job's owner can cancel it. */
public final class LocalJobs {
    private LocalJobs(){}
    private record Active(Object owner,Runnable cancel){}
    private static Active active;
    public static synchronized boolean busy(){return active!=null;}
    public static synchronized Future<?> submit(ExecutorService executor,Object owner,Runnable work,Runnable cancel){
        Objects.requireNonNull(executor);Objects.requireNonNull(owner);Objects.requireNonNull(work);Objects.requireNonNull(cancel);
        if(active!=null)return null;
        Active job=new Active(owner,cancel);
        active=job;
        try{
            return executor.submit(()->{
                try{work.run();}
                finally{synchronized(LocalJobs.class){if(active==job)active=null;}}
            });
        }catch(RejectedExecutionException ex){active=null;return null;}
    }
    /** Does not release the lease: the worker must finish before another model job can start. */
    public static synchronized boolean cancel(Object owner){
        if(active==null||active.owner()!=owner)return false;
        try{active.cancel().run();}catch(RuntimeException|LinkageError ignored){}
        return true;
    }
}

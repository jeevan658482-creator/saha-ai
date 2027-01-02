package org.saha.ai.core;

import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/** Diagnostic-only sampling of this process's PSS in KiB; not a model allocation counter. */
public final class SampledProcessMemory implements AutoCloseable {
    public static final class Samples {
        private long baseline=-1, highest=-1;
        private int count, during;
        public synchronized void before(long kib){if(count==0 && kib>0){baseline=kib;highest=kib;count=1;}}
        public synchronized void add(long kib,boolean inFlight){
            if(kib<=0)return;
            highest=Math.max(highest,kib);count++;
            if(inFlight)during++;
        }
        public synchronized String report(){
            if(baseline<=0||highest<=0||count<2)return "Process memory sampling unavailable.";
            String measurements=String.format(Locale.ROOT,
                "Sampled app process PSS: baseline %.1f MiB; highest %.1f MiB; increase %.1f MiB (%d samples, %d during run).",
                baseline/1024.0,highest/1024.0,Math.max(0,highest-baseline)/1024.0,count,during);
            return measurements+"\nDiagnostic estimate for the entire app, including its share of shared pages; not model-only RAM or an exact peak. Short peaks may be missed.";
        }
    }
    private final LongSupplier source;
    private final Samples samples=new Samples();
    private final ScheduledExecutorService task;
    private boolean closed;
    private int polls;
    public SampledProcessMemory(LongSupplier source){
        this.source=source;
        samples.before(read());
        task=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"saha-memory-diagnostics");t.setDaemon(true);return t;});
        task.scheduleWithFixedDelay(this::poll,750,750,TimeUnit.MILLISECONDS);
    }
    private long read(){try{return source.getAsLong();}catch(RuntimeException failure){return -1;}}
    private synchronized void poll(){
        if(closed)return;
        if(polls++>=1200){task.shutdown();return;}
        samples.add(read(),true);
    }
    /** Idempotent and stops the diagnostic worker, including cancellation/failure paths. */
    @Override public synchronized void close(){
        if(closed)return;
        closed=true;task.shutdownNow();samples.add(read(),false);
    }
    public String finish(){close();return samples.report();}
}

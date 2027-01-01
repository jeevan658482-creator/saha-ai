package org.saha.ai.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/** Fixed, synthetic, local-only comparison suite. Exact matches are a lower bound, not a quality score. */
public final class EngineBenchmark {
    private EngineBenchmark() {}
    public record Prompt(String id, String language, String question, String reference, String exact) {}
    public record Result(Prompt prompt, String output, long elapsedMillis, String status) {}
    @FunctionalInterface public interface Inference { String answer(String prompt) throws Exception; }
    private static final List<Prompt> PROMPTS=List.of(
        new Prompt("arithmetic","English","What is 17 + 26? Return just the number.","43","43"),
        new Prompt("units","English","A list has 750 grams of rice and 250 grams of rice. Total grams? Return only the number.","1000","1000"),
        new Prompt("logic","English","All roses are flowers. Some flowers fade quickly. Does it necessarily follow that all roses fade quickly? Reply yes or no.","No","no"),
        new Prompt("context","English","Meeting A is at 16:30. Meeting B is at 18:00. For meeting A, a reminder is needed 10 minutes before. Return the time only in HH:MM.","16:20","16:20"),
        new Prompt("grounding","English","The only note supplied is: buy 2 kg rice. What is the recorded quantity of milk? Answer Unknown if not supplied.","Unknown","unknown"),
        new Prompt("constraint","English","Sort the numbers 7, 2, 9, 4 in ascending order. Return comma-separated numbers.","2, 4, 7, 9","2,4,7,9"),
        new Prompt("explain","English","Explain in two short sentences why a phone alarm may be delayed in battery-saving mode. Do not promise exact delivery.","Mention OS battery restrictions or power saving and possible delay; avoid guarantees.",null),
        new Prompt("draft","English","Draft a one-sentence polite message saying I will be 10 minutes late. Do not claim it has been sent.","Polite draft, ten minutes late, no claim of sending.",null),
        new Prompt("kn-units","Kannada","ಒಂದು ಕೆಜಿ ಕ್ಯಾರೆಟ್ ಮತ್ತು ಎರಡು ಕೆಜಿ ಆಲೂಗೆಡ್ಡೆ. ಒಟ್ಟು ಎಷ್ಟು ಕೆಜಿ?","3 kg, correct Kannada response.",null),
        new Prompt("kn-reminder","Kannada","ನಾಳೆ 16:30ಕ್ಕೆ ಮೀಟಿಂಗ್ ಇದೆ. ಹತ್ತು ನಿಮಿಷ ಮೊದಲು ನೆನಪಿಸಬೇಕು. ಯಾವ ಸಮಯ?","16:20, clear Kannada or unambiguous time.",null)
    );
    public static List<Prompt> prompts(){return PROMPTS;}
    static String normalized(String value){return value.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+","").replaceAll("[.!]+$","");}
    public static List<Result> run(Inference inference, LongSupplier clock, BooleanSupplier cancelled){
        List<Result> results=new ArrayList<>();
        for(Prompt p:PROMPTS){
            if(cancelled.getAsBoolean())break;
            long started=clock.getAsLong();
            String value="", status;
            try{
                value=inference.answer(p.question());
                if(value==null||value.isBlank()){value="";status="failed";}
                else status=p.exact()==null?"human review":normalized(value).equals(normalized(p.exact()))?"exact match":"human review / not exact";
            }catch(Exception|LinkageError failure){status="failed";value="";}
            if(cancelled.getAsBoolean())break;
            results.add(new Result(p,value,Math.max(0,clock.getAsLong()-started),status));
        }
        return List.copyOf(results);
    }
    /** Compare cold end-to-end timings for nonempty successful answers only, never speed for failed runs. */
    public record Summary(int completed,int exact,int exactTotal,int failed,int review,int successful,long medianMillis) {}
    public static Summary summarize(List<Result> results){
        int exact=0,failed=0,review=0;
        List<Long> times=new ArrayList<>();
        for(Result r:results){
            if("failed".equals(r.status()))failed++;
            else{times.add(r.elapsedMillis());if("exact match".equals(r.status()))exact++;else review++;}
        }
        times.sort(Long::compare);
        int n=times.size();
        long median=n==0?-1:n%2==1?times.get(n/2):times.get(n/2-1)+(times.get(n/2)-times.get(n/2-1))/2;
        return new Summary(results.size(),exact,(int)PROMPTS.stream().filter(p->p.exact()!=null).count(),failed,review,n,median);
    }
    /** Fingerprint an explicitly imported model only. No model data is stored or sent. */
    public static String fingerprint(java.io.File file,BooleanSupplier cancelled)throws java.io.IOException,java.security.GeneralSecurityException{
        var digest=java.security.MessageDigest.getInstance("SHA-256");
        try(var in=new java.io.BufferedInputStream(new java.io.FileInputStream(file))){
            byte[] buf=new byte[65536];int n;
            while((n=in.read(buf))!=-1){if(cancelled.getAsBoolean())throw new java.io.InterruptedIOException("Benchmark cancelled");digest.update(buf,0,n);}
        }
        if(cancelled.getAsBoolean())throw new java.io.InterruptedIOException("Benchmark cancelled");
        StringBuilder hex=new StringBuilder(64);for(byte b:digest.digest())hex.append(String.format(Locale.ROOT,"%02x",b&255));return hex.toString();
    }
    public static String report(List<Result> results){
        long exact=results.stream().filter(r->"exact match".equals(r.status())).count();
        long failures=results.stream().filter(r->"failed".equals(r.status())).count();
        long known=PROMPTS.stream().filter(p->p.exact()!=null).count();
        Summary summary=summarize(results);
        StringBuilder out=new StringBuilder("Synthetic benchmark: "+results.size()+"/"+PROMPTS.size()+" prompts completed.\nExact matches: "+exact+"/"+known+" (not a final accuracy score). Failures: "+failures+".\nPriority: English answer quality/accuracy; latency and memory; Kannada last. Human review of non-exact and open answers required.\n");
        out.append("Successful answer median cold latency: ").append(summary.medianMillis()<0?"not available":summary.medianMillis()+" ms").append(" (").append(summary.successful()).append(" nonempty answers). Memory peak not measured.\n");
        for(Result r:results)out.append("\n").append(r.prompt.id()).append(" [").append(r.prompt.language()).append("] ").append(r.status()).append(" — ").append(r.elapsedMillis()).append(" ms cold end-to-end\nReference: ").append(r.prompt.reference()).append("\nOutput: ").append(r.output()).append("\n");
        return out.toString();
    }
}

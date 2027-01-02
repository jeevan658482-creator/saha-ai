package org.saha.ai.core;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Small bounded decimal grammar, not a scripting language. Never uses a model or device actions. */
public final class OfflineCalculator {
    private OfflineCalculator(){}
    private static final String NUM="(?:[0-9]{1,12}(?:\\.[0-9]{1,12})?|\\.[0-9]{1,12})";
    private static final Pattern NUMBER=Pattern.compile(NUM);
    private static final Pattern PERCENT=Pattern.compile("^([+-]?"+NUM+")\\s*(?:%|percent)\\s+(of|off)\\s+([+-]?"+NUM+")$",Pattern.CASE_INSENSITIVE);
    private static final BigDecimal MAX=new BigDecimal("1000000000000000000");
    private static final String HELP="Try calculate (17 + 26) * 2, calculate 15% of 240, or calculate 15% off 240.";
    public static String command(String text){
        if(text==null)return null;
        String lower=text.toLowerCase(Locale.ROOT);
        if(lower.equals("calculate"))return HELP;
        boolean explicit=lower.startsWith("calculate ");
        boolean question=lower.startsWith("what is ");
        if(!explicit&&!question)return null;
        String expr=text.substring(explicit?10:8).trim();
        if(expr.endsWith("?"))expr=expr.substring(0,expr.length()-1).trim();
        if(expr.isEmpty()||expr.length()>96)return explicit?HELP:null;
        Matcher percent=PERCENT.matcher(expr);
        String canonical=expr.toLowerCase(Locale.ROOT)
            .replaceAll("\\bmultiplied by\\b|\\btimes\\b","*")
            .replaceAll("\\bdivided by\\b","/")
            .replaceAll("\\bplus\\b","+").replaceAll("\\bminus\\b","-")
            .replace('×','*').replace('÷','/').replace('−','-');
        boolean percentage=percent.matches();
        boolean arithmetic=canonical.matches("[0-9.()+*/\\-\\s]+");
        // Ordinary non-mathematical questions remain outside this deterministic command.
        if(!explicit && !percentage && (!arithmetic || !canonical.matches(".*[+*/-].*")))return null;
        if(!percentage&&!arithmetic)return HELP;
        try {
            BigDecimal value;
            boolean approximate=false;
            if(percentage){
                BigDecimal rate=new BigDecimal(percent.group(1));
                BigDecimal amount=new BigDecimal(percent.group(3));
                if(rate.signum()<0 || ("off".equalsIgnoreCase(percent.group(2)) && rate.compareTo(BigDecimal.valueOf(100))>0))
                    return "Use a nonnegative percentage; a discount cannot exceed 100%.";
                BigDecimal part=checked(amount.multiply(rate).movePointLeft(2));
                value=checked("off".equalsIgnoreCase(percent.group(2))?amount.subtract(part):part);
            }else{
                Parser parser=new Parser(canonical);
                value=parser.expression(0);
                parser.space();
                if(parser.index!=canonical.length())throw new IllegalArgumentException();
                approximate=parser.approximate;
            }
            return (approximate?"Approximate result: ":"Result: ")+value.stripTrailingZeros().toPlainString();
        }catch(ArithmeticException e){return "Cannot divide by zero.";}
        catch(IllegalArgumentException e){return "Invalid or oversized calculation. "+HELP;}
    }
    private static BigDecimal checked(BigDecimal x){
        BigDecimal value=x.stripTrailingZeros();
        if(value.abs().compareTo(MAX)>0||value.scale()>24)throw new IllegalArgumentException();
        return value;
    }
    private static final class Parser{
        final String text;
        int index,operations;
        boolean approximate;
        Parser(String text){this.text=text;}
        void space(){while(index<text.length()&&Character.isWhitespace(text.charAt(index)))index++;}
        boolean take(char c){space();if(index<text.length()&&text.charAt(index)==c){index++;return true;}return false;}
        void operation(){if(++operations>32)throw new IllegalArgumentException();}
        BigDecimal expression(int depth){
            BigDecimal a=term(depth);
            while(true){if(take('+')){operation();a=checked(a.add(term(depth)));}else if(take('-')){operation();a=checked(a.subtract(term(depth)));}else return a;}
        }
        BigDecimal term(int depth){
            BigDecimal a=factor(depth);
            while(true){if(take('*')){operation();a=checked(a.multiply(factor(depth)));}else if(take('/')){
                operation();BigDecimal b=factor(depth);if(b.signum()==0)throw new ArithmeticException();
                BigDecimal q;try{q=a.divide(b);}catch(ArithmeticException nonTerminating){q=a.divide(b,12,RoundingMode.HALF_UP);approximate=true;}
                a=checked(q);
            }else return a;}
        }
        BigDecimal factor(int depth){
            if(depth>8)throw new IllegalArgumentException();
            if(take('+')){operation();return factor(depth+1);}
            if(take('-')){operation();return checked(factor(depth+1).negate());}
            if(take('(')){BigDecimal a=expression(depth+1);if(!take(')'))throw new IllegalArgumentException();return a;}
            space();Matcher m=NUMBER.matcher(text);m.region(index,text.length());if(!m.lookingAt())throw new IllegalArgumentException();
            index=m.end();return checked(new BigDecimal(m.group()));
        }
    }
}

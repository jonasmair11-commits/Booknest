package app.booknest.shelf;

import java.text.Normalizer;
import java.util.*;

final class TitleMatch {
    private TitleMatch(){}
    static String normalize(String title){
        String s=Normalizer.normalize(title,Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        // Ignore Latin accents without dropping meaningful marks in other scripts.
        s=Normalizer.normalize(s,Normalizer.Form.NFD).replaceAll("(?<=[a-z])\\p{M}+", "");
        return Normalizer.normalize(s,Normalizer.Form.NFC).replaceAll("['’]","")
                .replaceAll("[^\\p{L}\\p{M}\\p{N}]+"," ").trim();
    }
    private static String withoutArticle(String s){return s.replaceFirst("^(?:the|an|a) ","");}

    // Optimal string alignment distance includes adjacent transpositions.
    static int distance(String a,String b){
        int n=a.length(),m=b.length();
        int[] older=new int[m+1],last=new int[m+1],next=new int[m+1];
        for(int j=0;j<=m;j++)last[j]=j;
        for(int i=1;i<=n;i++){
            next[0]=i;
            for(int j=1;j<=m;j++){
                int cost=a.charAt(i-1)==b.charAt(j-1)?0:1;
                next[j]=Math.min(Math.min(last[j]+1,next[j-1]+1),last[j-1]+cost);
                if(i>1 && j>1 && a.charAt(i-1)==b.charAt(j-2) && a.charAt(i-2)==b.charAt(j-1))
                    next[j]=Math.min(next[j],older[j-2]+1);
            }
            int[] tmp=older;older=last;last=next;next=tmp;
        }
        return last[m];
    }
    static double score(String query,String candidate){
        String left=normalize(query),right=normalize(candidate);
        if(left.isEmpty()||right.isEmpty())return 0;
        if(left.equals(right))return 1;
        String q=withoutArticle(left),t=withoutArticle(right);
        if(q.equals(t))return .97;
        if(t.startsWith(q)||right.startsWith(left))return .81+.13*q.length()/Math.max(t.length(),q.length());
        if((" "+t).contains(" "+q))return .78;
        double full=1.0-distance(q,t)/(double)Math.max(q.length(),t.length());
        String[] parts=q.split(" "),words=t.split(" ");
        double sum=0;
        int pos=0;
        for(String part:parts){
            double best=0;
            int at=pos;
            for(int j=pos;j<words.length;j++){
                String word=words[j];
                double value=word.equals(part)?1:word.startsWith(part)?.9:
                    1-distance(part,word)/(double)Math.max(part.length(),word.length());
                if(value>best){best=value;at=j;}
                if(best==1)break;
            }
            sum+=best;
            pos=at+1;
        }
        return Math.max(full,.93*sum/parts.length);
    }

    // The title endpoint can return nothing for a partial word. Search a few
    // short, sanitized prefixes, then rank the returned full titles locally.
    static String broaden(String query){
        String clean=withoutArticle(normalize(query));
        List<String> terms=new ArrayList<>();
        for(String word:clean.split(" ")){
            if(word.length()<2 || word.matches("and|of|to|the|in|on|for|or|not"))continue;
            terms.add(word);
            if(terms.size()>=3)break;
        }
        if(terms.isEmpty())return "";
        String last=terms.remove(terms.size()-1);
        String prefix=prefix(last);
        if(terms.isEmpty()){
            // A typo in the first few characters would defeat a plain prefix search.
            StringJoiner choices=new StringJoiner(" OR ");
            choices.add("title:"+prefix+"*");
            if(last.matches("[a-z]{3,30}")){
                for(int i=0;i<Math.min(prefix.length(),last.length()-1);i++){
                    if(last.charAt(i)!=last.charAt(i+1))
                        choices.add("title:"+last.substring(0,i)+last.charAt(i+1)+last.charAt(i)+last.substring(i+2));
                }
            }
            return choices.toString();
        }
        String anchor=terms.get(0);
        for(String word:terms)if(word.length()>anchor.length())anchor=word;
        // Limit the number and width of wildcards for common search terms.
        if(prefix.length()>=3 && anchor.length()>=4)anchor=prefix(anchor)+"*";
        return "title:"+anchor+" AND title:"+prefix+"*";
    }
    private static String prefix(String word){
        int count=word.codePointCount(0,word.length());
        int length=count<=3?count:Math.min(5,Math.max(3,(count+1)/2));
        return word.substring(0,word.offsetByCodePoints(0,length));
    }
}

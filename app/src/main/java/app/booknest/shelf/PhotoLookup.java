package app.booknest.shelf;

import java.util.*;
import java.util.regex.*;
import static app.booknest.shelf.SpineReader.Suggestion;

/** Catalogue evidence for a photo. Text recognition alone cannot identify a title. */
final class PhotoLookup {
    private static final Pattern BYLINE=Pattern.compile("(?i)^(.+?)\\s+(?:written by|by)\\s+([\\p{L}.-]+(?:\\s+[\\p{L}.-]+){1,4})$");
    private final Map<Suggestion,String> originals=new LinkedHashMap<>();
    private final Set<Suggestion> selected=new HashSet<>();
    private final Map<String,String> credits=new HashMap<>();

    PhotoLookup(List<Suggestion> rows,List<Shelf.Title> library,List<Suggestion> queue){
        for(Shelf.Title old:library)remember(old.name,old.author,false);
        for(Suggestion row:rows){
            Shelf.Title t=row.title;
            boolean known=false;
            for(Shelf.Title old:library)if(ScanReview.sameName(t,old)){known=true;break;}
            if(known)continue;
            originals.put(row,t.name);
            if(row.checked)selected.add(row);
            hold(row,"Not searched");
            if(t.name.matches("(?i).*(?:@|https?://|www\\.).*")){
                row.lookupNote="Check this text";continue;
            }
            queue.add(row);
        }
        // Try the most distinctive spines first. Their credits may explain other lines.
        queue.sort(Comparator.comparingInt(r->-priority(r)));
    }

    private int priority(Suggestion row){
        return (row.occurrences>1?8:0)+(row.title.manga()||row.needsVolumes?4:0)
            +(selected.contains(row)?2:0)+(row.title.name.split(" ").length>=3?1:0);
    }

    private static void hold(Suggestion row,String note){
        row.checked=false;row.unconfirmed=true;row.lookupNote=note;
    }

    private static String key(String text){
        return TitleMatch.normalize(text).replace(" ","");
    }
    private void remember(String title,String authors,boolean scanned){
        if(authors.isEmpty())return;
        credits.put(key(authors),title);
        String[] parts=authors.split(",");
        if(parts.length==2)credits.put(key(parts[1]+parts[0]),title);
        for(String author:authors.split("(?i)\\s*(?:[,;&]|\\band\\b|\\bund\\b)\\s*")){
            String name=TitleMatch.normalize(author);
            if(name.length()<3)continue;
            credits.put(key(name),title);
            int space=name.lastIndexOf(' ');
            if(space>0){
                String last=name.substring(space+1);
                credits.put(key(last+name.substring(0,space)),title);
                // Only use a surname by itself when the corresponding book was
                // also found in this photo. Avoid initials and very short words.
                if(scanned&&last.length()>=5)credits.putIfAbsent(last,title);
            }
        }
    }

    boolean credit(Suggestion row){
        String original=originals.get(row);
        if(original==null)return false;
        String work=credits.get(key(original));
        if(work==null||key(work).equals(key(original)))return false;
        if(!row.unconfirmed){
            // A biography can have an exact title match on an author's name.
            // Undo that autofill when a later row identifies the byline.
            row.title.name=original;
            row.title.author=row.title.isbn=row.title.synopsis=row.title.publisher="";row.title.total=0;
            row.cover=null;
        }
        hold(row,"Possible author of “"+work+"”");
        return true;
    }

    // A series can have spin-offs in the results. Only accept a clear title
    // match with no competing close edition or work. Never pick a printed
    // volume automatically for a manga series.
    static boolean clear(Catalog.Results results,boolean manga){
        if(results==null||results.books.isEmpty())return false;
        Catalog.Book best=results.books.get(0);
        return (!manga||best.series)&&best.score>=.97
            &&(results.books.size()==1||best.score-results.books.get(1).score>=.06);
    }

    static Catalog.Results search(Catalog catalog,String name,boolean manga){
        Catalog.Results out=manga?catalog.searchManga(name):catalog.search(name,false);
        if(!manga&&(out.books.isEmpty()||out.books.get(0).score<.85)){
            // A whole spine may read "Title by Author". Check the complete title
            // first, then accept the split only if the catalogue agrees on the credit.
            Matcher parts=BYLINE.matcher(name);
            if(parts.matches()){
                Catalog.Results titles=catalog.search(parts.group(1),false);
                titles.books.removeIf(b->!key(parts.group(2)).equals(key(b.author)));
                if(!titles.books.isEmpty())out=titles;
            }
            // A single manga with an unreadable number looks like a book.
            // A weak print result should not hide a clear series match.
            if(out.books.isEmpty()||out.books.get(0).score<.85){
                Catalog.Results series=catalog.seriesOnly(name);
                if(out.books.isEmpty()||clear(series,true)){
                    series.failed|=out.failed;series.limited|=out.limited;
                    out=series;
                }
            }
        }
        if(clear(out,manga))catalog.complete(out.books.get(0));
        return out;
    }

    void apply(Suggestion row,Catalog.Results results,boolean manga){
        if(results==null||results.books.isEmpty()){
            hold(row,results==null||results.failed?"Search unavailable · check title":"No close match · check title");
            return;
        }
        Catalog.Book best=results.books.get(0);
        if(!clear(results,manga)){
            row.alternatives=results;
            hold(row,"Tap to choose a match");
            if(best.series&&!row.title.manga())row.needsVolumes=true;
            // Even when two editions compete, the byline can flag a stray name.
            for(Catalog.Book book:results.books)if(book.score>=.97)remember(book.title,book.author,true);
            return;
        }
        if(best.series&&!row.title.manga())row.needsVolumes=true;
        BatchLookup.fill(row,best);
        row.checked=selected.contains(row)&&!row.needsVolumes&&!row.estimated;
        remember(best.title,best.author,true);
    }

    void finish(List<Suggestion> rows){
        // Recheck credits in both directions, including authors read before their books.
        for(Suggestion row:rows)credit(row);
    }
}

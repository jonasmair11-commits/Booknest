package app.booknest.shelf;

import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.math.BigDecimal;
import static android.view.ViewGroup.LayoutParams.*;
import static app.booknest.shelf.Art.*;
import static app.booknest.shelf.Shelf.Title;

/** A snapshot of the whole shelf, independent of filters or sorting. */
final class Statistics {
    int titles,manga,series,complete,fullSets,known,priced,undated;
    long copies,mangaCopies,missing;
    final int[] reading=new int[Shelf.STATES.length];
    final Map<String,Long> publishers=new TreeMap<>(String.CASE_INSENSITIVE_ORDER),
        authors=new TreeMap<>(String.CASE_INSENSITIVE_ORDER),months=new TreeMap<>(),spend=new TreeMap<>();
    Statistics(List<Title> all){
        titles=all.size();
        for(Title t:all){
            int count=t.count();copies+=count;reading[t.status]++;
            if(t.manga()){manga++;mangaCopies+=count;}
            if(t.numbered())series++;
            if(t.complete)complete++;
            if(t.target()>0){known++;if(t.towardsTotal()==t.target())fullSets++;}
            missing+=t.gaps().cardinality();
            if(t.paid>=0){priced++;spend.merge(t.currency,t.paid,Long::sum);}
            if(!t.publisher.isEmpty())publishers.merge(t.publisher,(long)count,Long::sum);
            if(!t.author.isEmpty())authors.merge(t.author,(long)count,Long::sum);
            if(!t.added.isEmpty())months.merge(t.added,1L,Long::sum);else undated++;
        }
    }

    private MainActivity a;
    private LinearLayout box;
    void show(MainActivity activity,LinearLayout content){
        a=activity;box=content;
        if(titles==0){a.add(box,a.caption("Add a book or manga to see your statistics."),MATCH_PARENT,WRAP_CONTENT,24);return;}
        LinearLayout banner=a.column();
        banner.setBackground(a.bg(0xFF155842,20,0));banner.setPadding(a.dp(18),a.dp(15),a.dp(18),a.dp(18));
        a.add(banner,a.text("Your collection",15,0xFFC9EDDB,HEAD),MATCH_PARENT,WRAP_CONTENT,0);
        LinearLayout metrics=a.row();
        metric(metrics,copies,"Copies");metric(metrics,titles,"Titles");metric(metrics,series,"Series");
        a.add(banner,metrics,MATCH_PARENT,WRAP_CONTENT,8);
        a.add(box,banner,MATCH_PARENT,WRAP_CONTENT,0);
        LinearLayout split=a.row();
        category(split,"Manga",manga,mangaCopies);a.gap(split,10);category(split,"Books",titles-manga,copies-mangaCopies);
        a.add(box,split,MATCH_PARENT,WRAP_CONTENT,10);
        heading("Collection progress");
        line("Marked complete",Math.round(100.0*complete/titles)+"%",complete,titles);
        caption(complete+" of "+titles+" titles marked complete");
        if(known>0)caption(fullSets+" of "+known+" sets with a known total have every number.");
        if(missing>0)caption(missing+(missing==1?" missing copy":" missing copies")+" across your shelf");
        heading("Reading status");
        for(int i=0;i<reading.length;i++)line(Shelf.STATES[i],String.valueOf(reading[i]),reading[i],titles);
        heading("Collection value");
        if(priced==0)caption("Enter the total paid in Edit to track your spending.");
        else{
            for(Map.Entry<String,Long> item:spend.entrySet())
                a.add(box,a.text(item.getKey()+" "+BigDecimal.valueOf(item.getValue(),2).toPlainString(),23,a.GREEN,HEAD),MATCH_PARENT,WRAP_CONTENT,7);
            caption("Purchase prices recorded for "+priced+" of "+titles+" titles");
        }
        ranking("Top authors",authors,"Add an author in Edit to see counts.");
        ranking("Top publishers",publishers,"Add a publisher in Edit to see counts.");
        heading("Titles added by month");
        YearMonth now=YearMonth.now();
        long max=0;
        for(int i=0;i<6;i++)max=Math.max(max,months.getOrDefault(now.minusMonths(i).toString(),0L));
        for(int i=5;i>=0;i--){
            YearMonth month=now.minusMonths(i);
            long count=months.getOrDefault(month.toString(),0L);
            line(month.format(DateTimeFormatter.ofPattern("MMM yyyy")),String.valueOf(count),count,max);
        }
        caption("Counts titles still on your shelf."+(undated>0?" Excludes "+undated+" without a recorded date.":""));
    }
    private void metric(LinearLayout row,long n,String title){
        LinearLayout cell=a.column();
        a.add(cell,a.text(String.valueOf(n),n>99999?18:27,Color.WHITE,SERIF),MATCH_PARENT,WRAP_CONTENT,0);
        a.add(cell,a.text(title,14,0xFFD8F3DE,HEAD),MATCH_PARENT,WRAP_CONTENT,3);
        a.add(row,cell,0,WRAP_CONTENT,0);
    }
    private void category(LinearLayout row,String name,int n,long count){
        LinearLayout cell=a.column();
        cell.setBackground(a.bg(a.SURFACE,15,a.LINE));cell.setPadding(a.dp(12),a.dp(12),a.dp(12),a.dp(12));
        a.add(cell,a.text(name,17,a.INK,HEAD),MATCH_PARENT,WRAP_CONTENT,0);
        a.add(cell,a.caption(n+(n==1?" title":" titles")+" · "+count+(count==1?" copy":" copies")),MATCH_PARENT,WRAP_CONTENT,5);
        a.add(row,cell,0,WRAP_CONTENT,0);
    }
    private void heading(String name){a.add(box,a.text(name,21,a.INK,SERIF),MATCH_PARENT,WRAP_CONTENT,23);}
    private void caption(String text){a.add(box,a.caption(text),MATCH_PARENT,WRAP_CONTENT,6);}
    private void line(String label,String value,long n,long total){
        LinearLayout row=a.row();
        a.add(row,a.text(label,15,a.INK,HEAD),0,WRAP_CONTENT,0);a.gap(row,10);
        a.add(row,a.text(value,15,a.GREEN,HEAD),WRAP_CONTENT,WRAP_CONTENT,0);
        a.add(box,row,MATCH_PARENT,WRAP_CONTENT,12);
        LibraryViews.Bar track=new LibraryViews.Bar(a);track.set(n,total);
        a.add(box,track,MATCH_PARENT,6,5);
    }
    private void ranking(String title,Map<String,Long> map,String hint){
        heading(title);
        if(map.isEmpty()){caption(hint);return;}
        caption("By physical copies");
        List<String> keys=new ArrayList<>(map.keySet());
        keys.sort((x,y)->Long.compare(map.get(y),map.get(x)));
        for(int i=0;i<Math.min(keys.size(),5);i++){
            String name=keys.get(i);
            line(name,String.valueOf(map.get(name)),map.get(name),map.get(keys.get(0)));
        }
    }
}

package app.booknest.shelf;

import android.view.Gravity;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;
import static android.view.ViewGroup.LayoutParams.*;
import static app.booknest.shelf.Art.*;
import static app.booknest.shelf.SpineReader.Suggestion;

/** Sequential catalogue requests shared by shelf photos and manual batch searches. */
final class BatchLookup {
    private final List<Suggestion> queue=new ArrayList<>();
    private final PhotoLookup photo;
    private int index;
    private CompletableFuture<Catalog.Results> request;
    private Future<?> worker;
    private boolean stopped;

    BatchLookup(List<Suggestion> rows,List<Shelf.Title> library){
        this(rows,library,false);
    }

    BatchLookup(List<Suggestion> rows,List<Shelf.Title> library,boolean automatic){
        photo=automatic?new PhotoLookup(rows,library,queue):null;
        if(automatic){skipCredits();return;}
        for(Suggestion row:rows){
            Shelf.Title t=row.title;
            if(!row.checked||row.needsVolumes||row.cover!=null||!t.author.isEmpty()
                ||!t.isbn.isEmpty()||!t.synopsis.isEmpty())continue;
            ScanReview.Change change=ScanReview.check(t,library);
            if(!change.blocked&&change.existing==null)queue.add(row);
        }
    }

    private void skipCredits(){
        while(photo!=null&&index<queue.size()&&photo.credit(queue.get(index)))index++;
    }
    void finish(List<Suggestion> rows){
        if(photo!=null)photo.finish(rows);
    }
    boolean finished(){return index==queue.size();}
    int size(){return queue.size();}
    void stop(){
        stopped=true;
        if(worker!=null)worker.cancel(true);
    }

    static Catalog.Results search(Catalog catalog,String name,boolean manga){
        Catalog.Results results=manga?catalog.searchManga(name):catalog.search(name,false);
        if(results.certain()&&results.books.get(0).series==manga)
            catalog.complete(results.books.get(0));
        return results;
    }

    static void apply(Suggestion row,Catalog.Results results){
        row.alternatives=null;
        if(results==null||results.books.isEmpty()){
            row.lookupNote=results==null||results.failed?"Search unavailable":"No close match";
        }else if(!results.certain()||results.books.get(0).series!=row.title.manga()){
            row.alternatives=results;
            row.lookupNote="Tap to choose a match";
        }else{
            fill(row,results.books.get(0));
        }
    }

    static void fill(Suggestion row,Catalog.Book book){
        Shelf.Title t=row.title;
        t.name=book.title;t.author=book.author;t.synopsis=book.description;
        t.publisher=book.publisher;
        if(t.manga()&&t.edition.isEmpty()&&book.total>0&&Shelf.parse(t.volumes).length()-1<=book.total)
            t.total=book.total;
        if(!book.series)t.isbn=book.isbn;
        row.cover=book.image;
        row.lookupNote=book.source();
        row.unconfirmed=false;
    }

    void show(MainActivity a,ScanReview review){
        Suggestion row=queue.get(index);
        LinearLayout box=a.column();box.setGravity(Gravity.CENTER);
        a.add(box,new ProgressBar(a),56,56,0);
        a.add(box,a.text("Finding details · "+(index+1)+" of "+size(),21,a.INK,SERIF),WRAP_CONTENT,WRAP_CONTENT,18);
        a.add(box,a.caption(row.title.name),WRAP_CONTENT,WRAP_CONTENT,9);
        a.add(box,a.button("Stop and review",false,0,()->review.cancel(a)),WRAP_CONTENT,WRAP_CONTENT,20);
        a.add(a.body,box,MATCH_PARENT,0,0);
        boolean manga=row.title.manga()||row.needsVolumes;
        if(request==null){
            Catalog catalog=a.catalog;
            String name=row.title.name;
            CompletableFuture<Catalog.Results> result=new CompletableFuture<>();
            request=result;
            worker=LookupPanel.WORKERS.submit(()->{
                try{result.complete(photo==null?search(catalog,name,manga):PhotoLookup.search(catalog,name,manga));}
                catch(RuntimeException failure){result.completeExceptionally(failure);}
            });
        }
        CompletableFuture<Catalog.Results> active=request;
        active.whenComplete((results,error)->a.runOnUiThread(()->{
            if(stopped||a.isFinishing()||a.isDestroyed()||a.scan!=review||request!=active)return;
            if(photo==null)apply(row,results);
            else photo.apply(row,results,manga);
            request=null;index++;skipCredits();
            review.show(a);
        }));
    }
}

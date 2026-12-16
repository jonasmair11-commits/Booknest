package app.booknest.shelf;

import android.os.*;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.util.concurrent.*;
import java.util.Arrays;
import static android.view.ViewGroup.LayoutParams.*;
import static app.booknest.shelf.Art.*;
import static app.booknest.shelf.MainActivity.value;

final class LookupPanel {
    static final ExecutorService WORKERS=Executors.newFixedThreadPool(2);
    private final MainActivity a;
    private final LinearLayout panel;
    private final Handler main=new Handler(Looper.getMainLooper());
    private int generation;
    private Future<?> job;
    private boolean filling;
    boolean selecting;
    private Catalog.Book automatic;
    private final Runnable delayed=()->start(valueTitle(),false);

    LookupPanel(MainActivity activity,LinearLayout container){
        a=activity;panel=container;
        panel.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        hint();
    }
    private String valueTitle(){return value(a.name);}
    private void hint(){
        String source=a.manga?"MangaDex series search":"Open Library, then Google Books";
        status(a.autoLookup()?"Auto lookup · "+source:"Tap search to look up this title.");
    }
    private void status(String msg){
        panel.removeAllViews();
        TextView line=a.caption(msg);line.setTextSize(13);
        a.add(panel,line,MATCH_PARENT,WRAP_CONTENT,0);
    }
    void stop(){
        generation++;main.removeCallbacks(delayed);
        if(job!=null)job.cancel(true);
        selecting=false;
    }
    private boolean current(int token){
        return token==generation&&!a.isFinishing()&&!a.isDestroyed()&&a.editing;
    }
    void changed(){
        if(filling)return;
        stop();
        clearSuggestions();
        // Keep edits made by hand. Drop untouched suggestions if the user continues typing.
        if(automatic!=null){
            if(value(a.author).equals(automatic.author))a.author.setText("");
            if(a.code().equals(automatic.isbn))a.isbn.setText("");
            if(value(a.synopsis).equals(automatic.description))a.synopsis.setText("");
            if(Arrays.equals(a.image,automatic.image)){a.image=null;a.updateCover();}
            automatic=null;
        }
        hint();
        String normalized=TitleMatch.normalize(valueTitle());
        if(a.autoLookup()&&!normalized.isEmpty())main.postDelayed(delayed,normalized.length()<3?1300:750);
    }
    void explicit(){
        if(TitleMatch.normalize(valueTitle()).isEmpty()){a.problem(a.name,"Enter a title to search");return;}
        a.hideKeyboard();start(valueTitle(),false);
    }
    void byIsbn(String isbn){
        a.hideKeyboard();start(isbn,true);scrollHere();
    }
    private void scrollHere(){
        panel.post(()->{if(panel.isAttachedToWindow())a.form.smoothScrollTo(0,Math.max(0,panel.getTop()-a.dp(89)));});
    }
    private void start(String query,boolean isbn){
        stop();
        int token=generation;
        boolean series=a.manga&&!isbn;
        status(isbn?"Looking up ISBN…":series?"Searching for manga series…":"Searching for titles…");
        job=WORKERS.submit(()->{
            try{
                Catalog.Results results=series?a.catalog.searchManga(query):a.catalog.search(query,isbn);
                main.post(()->{if(current(token))show(results,isbn);});
            }catch(CancellationException ignored){}
            catch(RuntimeException failure){main.post(()->{if(current(token))unavailable(false);});}
        });
    }
    private void unavailable(boolean limited){
        status(limited?"Lookup limit reached. Try later or enter details yourself.":"Lookup unavailable. Check your connection or enter the details yourself.");
    }
    private boolean blankDetails(){
        return a.editId==0 && value(a.author).isEmpty() && a.code().isEmpty()
            && value(a.synopsis).isEmpty() && a.image==null;
    }
    private void show(Catalog.Results results,boolean isbn){
        if(results.books.isEmpty()){
            if(results.failed)unavailable(results.limited);
            else status("No close matches. Try another spelling or add the details yourself.");
            return;
        }
        if(results.certain()&&(isbn||!a.manga||results.books.get(0).series)&&(isbn||blankDetails())){
            choose(results.books.get(0),!isbn);return;
        }
        if(a.name.hasFocus())scrollHere();
        list(results,3);
    }
    void reviewMatches(Catalog.Results results){list(results,3);}
    private void list(Catalog.Results results,int visible){
        stop();
        int token=generation;
        int total=results.books.size(),count=Math.min(visible,total);
        panel.removeAllViews();
        LinearLayout header=a.row();
        a.add(header,a.text(total==1?(results.books.get(0).series?"Is this your series?":"Is this your edition?"):"Choose a match",15,a.GREEN,HEAD),0,WRAP_CONTENT,0);
        TextView dismiss=a.button("Dismiss",false,0,()->{stop();hint();});
        a.touch(dismiss,0,12,0,()->{stop();hint();});
        a.add(header,dismiss,WRAP_CONTENT,WRAP_CONTENT,0);
        a.add(panel,header,MATCH_PARENT,WRAP_CONTENT,0);
        Cover[] covers=new Cover[count];
        for(int i=0;i<count;i++){
            Catalog.Book book=results.books.get(i);
            LinearLayout row=a.row(),info=a.column();
            row.setPadding(a.dp(10),a.dp(10),a.dp(10),a.dp(10));
            a.touch(row,a.SURFACE,14,a.LINE,()->choose(book,false));
            Cover cover=new Cover(a);covers[i]=cover;
            cover.bind(book.title,a.bitmap(book.image));
            a.add(row,cover,56,80,0);a.gap(row,11);
            TextView title=a.text(book.title,16,a.INK,HEAD);
            title.setMaxLines(2);title.setEllipsize(TextUtils.TruncateAt.END);
            a.add(info,title,MATCH_PARENT,WRAP_CONTENT,0);
            if(!book.alternate.isEmpty()){
                TextView alt=a.caption(book.alternate);alt.setTextSize(12);alt.setSingleLine();alt.setEllipsize(TextUtils.TruncateAt.END);
                a.add(info,alt,MATCH_PARENT,WRAP_CONTENT,2);
            }
            TextView author=a.caption(book.byline());author.setMaxLines(2);author.setEllipsize(TextUtils.TruncateAt.END);
            a.add(info,author,MATCH_PARENT,WRAP_CONTENT,3);
            String line=book.source()+(book.detail.isEmpty()?"":" · "+book.detail);
            a.add(info,a.text(line,12,a.MUTED,HEAD),MATCH_PARENT,WRAP_CONTENT,4);
            if(!book.isbn.isEmpty())a.add(info,a.text("ISBN "+book.isbn,12,a.GREEN,HEAD),MATCH_PARENT,WRAP_CONTENT,3);
            a.add(row,info,0,WRAP_CONTENT,0);a.add(panel,row,MATCH_PARENT,WRAP_CONTENT,6);
        }
        // Expand in small batches so a broad manga search does not fetch
        // dozens of covers before the reader has seen the closest matches.
        if(total>count){
            int next=Math.min(total,count+8);
            String label=next==total?"Show all "+total+" matches":"Show more · "+count+" of "+total;
            a.add(panel,a.button(label,false,0,()->list(results,next)),MATCH_PARENT,WRAP_CONTENT,8);
        }
        job=WORKERS.submit(()->{
            for(int i=0;i<count&&!Thread.currentThread().isInterrupted();i++){
                Catalog.Book book=results.books.get(i);
                if(book.image!=null)continue;
                Cover cover=covers[i];
                byte[] bytes=a.catalog.cover(book);
                if(bytes!=null)main.post(()->{
                    if(current(token)){book.image=bytes;cover.bind(book.title,a.bitmap(bytes));}
                });
            }
        });
    }
    private void choose(Catalog.Book book,boolean auto){
        stop();int token=generation;
        selecting=true;
        if(!auto)a.hideKeyboard();
        status("Getting details for "+book.title+"…");
        TextView cancel=a.button("Cancel lookup",false,0,()->{stop();hint();});
        a.add(panel,cancel,WRAP_CONTENT,WRAP_CONTENT,6);
        job=WORKERS.submit(()->{
            try{
                Catalog.Book full=a.catalog.complete(book);
                main.post(()->{
                    if(!current(token))return;
                    selecting=false;
                    if(auto&&!blankDetails()){
                        Catalog.Results single=new Catalog.Results();single.add(full);list(single,1);
                    }else confirm(full,auto);
                });
            }catch(CancellationException ignored){}
            catch(RuntimeException problem){main.post(()->{if(current(token)){selecting=false;unavailable(false);}});}
        });
    }
    private void confirm(Catalog.Book book,boolean auto){
        boolean conflict=(!value(a.author).isEmpty()&&!value(a.author).equals(book.author))
            ||(!book.series&&!a.code().isEmpty()&&!Catalog.equivalent(a.code(),book.isbn))
            ||(!value(a.synopsis).isEmpty()&&!value(a.synopsis).equals(book.description))
            ||(a.image!=null&&!Arrays.equals(a.image,book.image));
        if(!auto&&conflict){
            hint();
            a.dialog("Replace book details?").setMessage(book.title+"\n"+book.byline()+
                (book.series?"\n\nReplace author, cover and description? Your ISBN, volumes and reading status stay the same.":
                "\n\nReplace author, cover, ISBN and description with the selected record? Unavailable fields will be cleared. Volumes and reading status stay the same."))
                .setNegativeButton("Cancel",null).setPositiveButton("Replace",(d,i)->apply(book,false)).show();
        }else apply(book,auto);
    }
    private void clearSuggestions(){
        if(!a.autoTotal.isEmpty()&&value(a.total).equals(a.autoTotal))a.total.setText("");
        if(!a.autoPublisher.isEmpty()&&value(a.publisher).equals(a.autoPublisher))a.publisher.setText("");
        a.autoTotal=a.autoPublisher="";
    }
    private void apply(Catalog.Book book,boolean auto){
        filling=true;
        try{
            if(!auto||!valueTitle().equals(book.title)){
                a.name.setText(book.title);a.name.setSelection(a.name.length());
            }
            clearSuggestions();
            if(value(a.publisher).isEmpty()&&!book.publisher.isEmpty())a.publisher.setText(a.autoPublisher=book.publisher);
            if(a.manga&&a.edition.isEmpty()&&value(a.total).isEmpty()&&book.total>0)
                a.total.setText(a.autoTotal=String.valueOf(book.total));
            a.author.setText(book.author);
            if(!book.series)a.isbn.setText(book.isbn);
            a.synopsis.setText(book.description);
            a.image=book.image;a.updateCover();
            automatic=auto?book:null;
        }finally{filling=false;}
        status(book.series?"MangaDex · Series selected. Check volumes owned.":book.source()+(book.missing()?" · Some fields unavailable. Review before saving.":" · Details filled. Review before saving."));
        if(!auto)a.form.smoothScrollTo(0,0);
    }
}

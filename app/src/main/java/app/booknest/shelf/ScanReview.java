package app.booknest.shelf;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;
import static android.view.ViewGroup.LayoutParams.*;
import static app.booknest.shelf.Art.*;
import static app.booknest.shelf.Shelf.Title;
import static app.booknest.shelf.SpineReader.Suggestion;

/** Temporary import. No changes to the collection until the final Save. */
final class ScanReview {
    List<Suggestion> rows;
    boolean pasted;
    int position=-1,scroll;
    private CompletableFuture<List<Suggestion>> reading;
    private volatile boolean cancelled;
    private BatchLookup lookup;

    static ScanReview start(Context context,Uri uri,boolean capture){
        ScanReview review=new ScanReview();
        // Claim this capture before dispatch, so a cancelled scan cannot delete the next one.
        java.io.File temp=new java.io.File(context.getCacheDir(),"shelf-"+UUID.randomUUID()+".jpg");
        if(capture&&!new java.io.File(context.getCacheDir(),SharedFiles.CAMERA).renameTo(temp)){
            review.reading=new CompletableFuture<>();
            review.reading.completeExceptionally(new java.io.IOException());return review;
        }
        review.reading=CompletableFuture.supplyAsync(()->{
            try{return ShelfOcr.read(context,capture?Uri.fromFile(temp):uri,()->review.cancelled);}
            catch(Exception|OutOfMemoryError ex){throw new CompletionException(ex);}
            finally{if(capture)temp.delete();}
        },MainActivity.TASKS);
        return review;
    }

    private void pending(MainActivity a){
        LinearLayout content=a.column();
        content.setGravity(Gravity.CENTER);
        a.add(content,new ProgressBar(a),56,56,0);
        a.add(content,a.text("Reading spines…",25,a.INK,SERIF),WRAP_CONTENT,WRAP_CONTENT,20);
        a.add(content,a.caption("Checking both directions on this device."),WRAP_CONTENT,WRAP_CONTENT,10);
        a.add(content,a.button("Cancel",false,0,()->cancel(a)),WRAP_CONTENT,WRAP_CONTENT,20);
        a.add(a.body,content,MATCH_PARENT,0,0);
        reading.whenComplete((result,error)->a.runOnUiThread(()->{
            if(a.isFinishing()||a.isDestroyed()||a.scan!=this)return;
            if(error!=null){
                a.home();
                a.message("Couldn’t read this photo","Try a closer photo of fewer books in good light.");
                return;
            }
            finishPhoto(a,result);
        }));
    }

    void finishPhoto(MainActivity a,List<Suggestion> result){
        List<Title> library=a.db.all();
        prepare(result,library);
        reading=null;
        if(!pasted&&a.photoLookup())lookup=new BatchLookup(rows,library,true);
        show(a);
    }

    static boolean sameName(Title t,Title old){
        return t.nameKey().equals(old.nameKey());
    }

    void prepare(List<Suggestion> items,List<Title> library){
        rows=new ArrayList<>(items);
        for(Suggestion row:rows){
            Title t=row.title;
            List<Title> possible=new ArrayList<>();
            for(Title old:library)if(sameName(t,old))possible.add(old);
            if(possible.isEmpty())continue;
            if(possible.size()!=1){row.uncertain=true;row.checked=false;continue;}
            Title old=possible.get(0);
            if(!old.parts.isEmpty()&&t.manga()&&t.edition.isEmpty()){
                // Numbered spines default to manga until matched with a known book series.
                t.parts=t.volumes;t.volumes="";
                row.uncertain=true;row.checked=false;
            }
            if(t.manga()!=old.manga()){
                row.uncertain=true;row.checked=false;
                if(!old.manga())continue;
                row.needsVolumes=true;
            }
            if(t.edition.isEmpty()&&!old.edition.isEmpty()){
                t.edition=old.edition;
                row.uncertain=true;row.checked=false;
            }
            if(row.estimated&&Shelf.BLACK.equals(t.edition)){
                try{Shelf.physical(t.volumes,t.edition);}
                catch(IllegalArgumentException ex){t.volumes=row.observed;row.estimated=false;row.needsVolumes=t.volumes.isEmpty();}
            }
            if(t.edition.equals(old.edition)){
                t.name=old.name;t.language=old.language;
            }
        }
    }

    static final class Change {
        Title existing;
        String note="",combined="";
        boolean blocked,complete;
        int total;
        Change block(String why){blocked=true;note=why;return this;}
    }

    static Change check(Title t,List<Title> library){
        Change change=new Change();
        if(t.name.isEmpty())return change.block("Enter a title");
        if(!t.manga()&&Shelf.paired(t.edition))return change.block("Tap to enter physical book numbers");
        BitSet volumes=null;
        if(t.numbered())try{volumes=Shelf.physical(t.numbers(),t.edition);}
        catch(IllegalArgumentException ex){return change.block("Check the volume numbers");}
        for(Title old:library){
            boolean sameEdition=sameName(t,old)&&t.manga()==old.manga()&&t.edition.equalsIgnoreCase(old.edition);
            if(Catalog.equivalent(t.isbn,old.isbn)&&(!sameEdition||!t.language.equalsIgnoreCase(old.language)))
                return change.block("ISBN already on your shelf");
            if(!sameEdition)continue;
            if(!t.language.equalsIgnoreCase(old.language)){
                if(!t.language.isEmpty()&&!old.language.isEmpty())continue;
                return change.block("Check language against your shelf");
            }
            if(!old.parts.isEmpty()&&!t.numbered())return change.block("Tap to enter part numbers");
            if(!t.numbered()||!old.numbered())return change.block("Already on your shelf");
            if(change.existing!=null)return change.block("Multiple matches • edit on your shelf");
            change.existing=old;
            BitSet owned=Shelf.parse(old.numbers());
            volumes.andNot(owned);
            if(volumes.isEmpty())return change.block("Already on your shelf");
            change.note="Add "+(!old.manga()?"parts ":Shelf.paired(old.edition)?"books ":"vol. ")+Shelf.compact(volumes)+" to your series";
            owned.or(volumes);change.combined=Shelf.compact(owned);
            change.total=old.total>0?old.total:t.total;
            if(change.total>0&&owned.length()-1>change.total){
                change.total=0;
                change.note+=" · Exceeds total, will clear the total";
            }
            if(old.complete||t.complete){
                change.complete=Shelf.missingNumbers(owned,Shelf.BLACK.equals(old.edition)?6:change.total).isEmpty();
                if(!change.complete)change.note+=" · Gap in set, will clear Complete";
            }
            if(change.combined.length()>2000)return change.block("Volume list is too long");
        }
        return change;
    }

    void edit(MainActivity a,int index){
        position=index;
        Title t=new Title();
        if(index<rows.size()){
            t=rows.get(index).title;
            if(rows.get(index).needsVolumes){
                Title copy=new Title();copy.name=t.name;copy.language=t.language;copy.edition=t.edition;
                copy.author=t.author;copy.isbn=t.isbn;copy.synopsis=t.synopsis;
                copy.publisher=t.publisher;copy.volumes="1";t=copy;
            }
        }
        a.edit(t,null);
        if(index<rows.size()){
            a.image=rows.get(index).cover;
            a.updateCover();
            if(rows.get(index).needsVolumes)a.volumes.setText("");
            if(rows.get(index).alternatives!=null)a.lookupPanel.reviewMatches(rows.get(index).alternatives);
            a.initial=a.draft();
        }
    }

    void done(MainActivity a,Title t,byte[] image){
        Suggestion item=new Suggestion(t,false);
        item.cover=image;
        if(position<rows.size())item.preview=rows.get(position).preview;
        if(position==rows.size())rows.add(item);
        else rows.set(position,item);
        show(a);
    }

    void adjustRange(MainActivity a,Suggestion row){
        Title title=row.title;
        String edition=title.edition;
        boolean paired=Shelf.paired(edition)||!title.parts.isEmpty();
        int start=title.numbered()?Shelf.parse(title.numbers()).nextSetBit(0):1;
        int copies=title.numbered()&&!row.uncertain?title.count():row.occurrences;
        LinearLayout form=a.column();
        form.setPadding(a.dp(22),a.dp(12),a.dp(22),0);
        a.add(form,a.caption(row.occurrences+" matching spines · "+title.name),MATCH_PARENT,WRAP_CONTENT,0);
        EditText first=a.field(paired?"First book":"First volume",String.valueOf(start),5);
        EditText count=a.field("Number of books",String.valueOf(copies),5);
        first.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        count.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        a.label(form,paired?"First book":"First volume");a.add(form,first,MATCH_PARENT,WRAP_CONTENT,6);
        a.label(form,"Number of books");a.add(form,count,MATCH_PARENT,WRAP_CONTENT,6);
        TextView preview=a.caption("");
        a.add(form,preview,MATCH_PARENT,WRAP_CONTENT,12);
        if(!row.observed.isEmpty())a.add(form,a.caption("Read on spines · "+row.observed),MATCH_PARENT,WRAP_CONTENT,6);
        String[] result={""};
        Runnable update=()->{
            try{
                String range=Suggestion.range(Integer.parseInt(MainActivity.value(first)),
                    Integer.parseInt(MainActivity.value(count)),edition);
                result[0]=range;
                preview.setText((paired?"Books ":"Volumes ")+range);
                preview.setTextColor(a.GREEN);
            }catch(IllegalArgumentException ex){
                result[0]="";
                preview.setText(Shelf.BLACK.equals(edition)?"Use Black Edition books 1–6.":"Enter positive numbers up to 99999.");
                preview.setTextColor(a.RED);
            }
        };
        a.watch(first,update);a.watch(count,update);update.run();
        ScrollView scrollView=new ScrollView(a);scrollView.addView(form);
        android.app.AlertDialog.Builder builder=a.dialog("Adjust range").setView(scrollView)
            .setNegativeButton("Cancel",null).setPositiveButton("Apply",null);
        if(!row.observed.isEmpty()&&!row.observed.equals(title.numbers()))
            builder.setNeutralButton("Use detected",(d,i)->setNumbers(a,row,row.observed));
        android.app.AlertDialog dialog=builder.show();
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener(v->{
            if(result[0].isEmpty())return;
            dialog.dismiss();setNumbers(a,row,result[0]);
        });
    }

    private void setNumbers(MainActivity a,Suggestion row,String numbers){
        if(row.title.parts.isEmpty())row.title.volumes=numbers;else row.title.parts=numbers;
        if(row.title.total>0&&Shelf.parse(numbers).length()-1>row.title.total)row.title.total=0;
        row.estimated=false;row.checked=row.checked||!row.unconfirmed;row.uncertain=false;row.needsVolumes=false;
        show(a);
    }

    void show(MainActivity a){
        a.reset();position=-1;a.editing=false;a.grid=null;
        if(rows==null){pending(a);return;}
        if(lookup!=null){
            if(lookup.finished()){lookup.finish(rows);lookup=null;}
            else{lookup.show(a,this);return;}
        }
        List<Title> library=a.db.all();
        LinearLayout bar=a.row();
        a.add(bar,a.action(R.drawable.back,"Cancel scan",()->cancel(a)),48,48,0);
        a.add(bar,a.text(pasted?"Review list":"Review scan",22,a.INK,SERIF),0,WRAP_CONTENT,0);
        TextView save=a.button("",true,0,()->save(a));
        a.add(bar,save,WRAP_CONTENT,WRAP_CONTENT,0);
        a.add(a.body,bar,MATCH_PARENT,62,0);
        ScrollView scrollView=new ScrollView(a);
        LinearLayout list=a.column();list.setPadding(0,a.dp(4),0,a.dp(24));
        scrollView.addView(list);a.add(a.body,scrollView,MATCH_PARENT,0,0);
        if(rows.isEmpty()){
            a.add(list,a.text("No clear titles found",23,a.INK,SERIF),MATCH_PARENT,WRAP_CONTENT,20);
            a.add(list,a.caption("Move closer and keep one row in the frame. Avoid glare on shiny covers."),MATCH_PARENT,WRAP_CONTENT,9);
            a.add(list,a.button("Try another photo",true,R.drawable.camera,()->{a.home();a.scanShelf();}),MATCH_PARENT,WRAP_CONTENT,22);
        }else{
            String instructions=pasted?"Tick the titles you own. Tap a title to edit details.":"Check the ranges and tick the titles you own. Tap a title to edit numbers or leave gaps.";
            a.add(list,a.caption(instructions),MATCH_PARENT,WRAP_CONTENT,6);
            LinearLayout actions=a.row();
            a.add(actions,a.button("Language",false,0,()->{
                String[] choices={"English","German","Not set"};
                a.dialog("Language for new titles").setItems(choices,(d,i)->{
                    for(Suggestion entry:rows){
                        boolean existing=false;
                        for(Title old:library)if(sameName(old,entry.title)){existing=true;break;}
                        if(!existing)entry.title.language=i<2?choices[i]:"";
                    }
                    show(a);
                }).show();
            }),0,WRAP_CONTENT,0);
            a.gap(actions,8);
            a.add(actions,a.button("Find details",false,R.drawable.search,()->{
                BatchLookup batch=new BatchLookup(rows,library);
                if(batch.finished()){a.toast("Select new titles without details first.");return;}
                a.dialog("Find details online?").setMessage("Search for "+batch.size()+" selected title"+(batch.size()==1?"":"s")+" using MangaDex, Open Library and Google Books. The photo stays on this device. You can review matches before saving.")
                    .setNegativeButton("Cancel",null).setPositiveButton("Search",(d,i)->{lookup=batch;show(a);}).show();
            }),0,WRAP_CONTENT,0);
            a.add(list,actions,MATCH_PARENT,WRAP_CONTENT,12);
        }
        // Keep unresolved OCR text separate even after a manual correction.
        if(!pasted)rows.sort(Comparator.comparingInt(r->!r.unconfirmed?0:r.alternatives!=null?1:2));
        boolean reviewHeading=false;
        for(int i=0;i<rows.size();i++){
            int index=i;
            Suggestion row=rows.get(i);
            if(row.unconfirmed&&!reviewHeading){
                a.add(list,a.text("Needs review",20,a.INK,SERIF),MATCH_PARENT,WRAP_CONTENT,22);
                a.add(list,a.caption("These lines may be names or other text. Tap to check a match or correct a title."),MATCH_PARENT,WRAP_CONTENT,5);
                reviewHeading=true;
            }
            Title t=row.title;
            Change change=check(t,library);
            if(row.needsVolumes)change.block(row.alternatives!=null?"Tap to choose a match and enter numbers":"Tap to enter book numbers");
            if(change.blocked)row.checked=false;
            LinearLayout card=a.row();
            card.setBackground(a.bg(a.SURFACE,16,a.LINE));
            CheckBox tick=new CheckBox(a);
            tick.setContentDescription("Include "+t.name);
            tick.setChecked(row.checked);tick.setEnabled(!change.blocked);
            tick.setOnCheckedChangeListener((btn,on)->{row.checked=on;count(save);});
            a.add(card,tick,48,55,0);
            if(row.cover!=null){
                Cover cover=new Cover(a);
                cover.bind(t.name,a.bitmap(row.cover));
                a.add(card,cover,40,58,0);a.gap(card,8);
            }
            LinearLayout info=a.column();
            info.setPadding(0,a.dp(13),0,a.dp(13));
            if(row.preview!=null){
                ImageView crop=new ImageView(a);
                crop.setImageBitmap(row.preview);crop.setScaleType(ImageView.ScaleType.FIT_START);
                crop.setAdjustViewBounds(true);
                crop.setMaxHeight(a.dp(40));
                a.add(info,crop,MATCH_PARENT,WRAP_CONTENT,0);
            }
            a.add(info,a.text(t.name,17,a.INK,HEAD),MATCH_PARENT,WRAP_CONTENT,row.preview==null?0:6);
            if(!t.author.isEmpty())a.add(info,a.caption(t.author),MATCH_PARENT,WRAP_CONTENT,3);
            String summary;
            try{summary=row.needsVolumes?"Manga":t.label();}
            catch(IllegalArgumentException ex){summary="Books "+t.volumes;}
            if(!t.printing().isEmpty())summary+=" · "+t.printing();
            if(change.existing==null&&!row.needsVolumes&&!t.progress().isEmpty())summary+=" · "+t.progress();
            if(change.existing==null?t.complete:change.complete)summary+=" · Collection complete";
            if(!row.unconfirmed||t.numbered()||!t.printing().isEmpty())
                a.add(info,a.caption(summary),MATCH_PARENT,WRAP_CONTENT,4);
            if(row.unconfirmed&&row.alternatives!=null){
                Catalog.Book top=row.alternatives.books.get(0);
                String match=top.title+(top.author.isEmpty()?"":" · "+top.author);
                a.add(info,a.caption("Possible match · "+match),MATCH_PARENT,WRAP_CONTENT,4);
            }
            String note=change.note.isEmpty()?row.lookupNote:change.note;
            if(note.isEmpty()&&row.uncertain)note="Check this match";
            if(row.occurrences>1){
                String detail=row.occurrences+" matching spines";
                if(row.estimated){
                    detail+=row.observed.isEmpty()?" · Assumed start at 1":" · Estimated range";
                    if(!row.observed.isEmpty())detail+="\nRead on spines · "+row.observed;
                }else if(row.uncertain)detail+=" · Check numbers";
                a.add(info,a.text(detail,13,row.uncertain?a.GAP_INK:a.MUTED,HEAD),MATCH_PARENT,WRAP_CONTENT,6);
                if(note.equals("Check this match"))note="";
                a.add(info,a.button("Adjust range",false,0,()->{
                    scroll=scrollView.getScrollY();adjustRange(a,row);
                }),WRAP_CONTENT,WRAP_CONTENT,8);
            }
            if(!note.isEmpty())a.add(info,a.text(note,13,change.blocked?a.MUTED:row.uncertain||row.unconfirmed?a.GAP_INK:a.GREEN,HEAD),MATCH_PARENT,WRAP_CONTENT,6);
            a.add(card,info,0,WRAP_CONTENT,0);
            Runnable open=()->{scroll=scrollView.getScrollY();edit(a,index);};
            info.setOnClickListener(v->open.run());
            ImageView arrow=a.action(R.drawable.chevron,"Edit "+t.name,open);
            arrow.setRotation(-90);a.add(card,arrow,44,48,0);
            a.add(list,card,MATCH_PARENT,WRAP_CONTENT,10);
        }
        a.add(list,a.button("Add a missed title",false,R.drawable.plus,()->{scroll=scrollView.getScrollY();edit(a,rows.size());}),MATCH_PARENT,WRAP_CONTENT,14);
        if(!pasted&&!rows.isEmpty())a.add(list,a.button("Scan again",false,R.drawable.camera,()->{
            a.dialog("Discard these suggestions?").setMessage("Nothing will be added to your shelf.")
                .setNegativeButton("Keep reviewing",null).setPositiveButton("Scan again",(d,i)->{a.home();a.scanShelf();}).show();
        }),MATCH_PARENT,WRAP_CONTENT,10);
        if(!rows.isEmpty())a.add(list,a.caption("Existing series keep their details. Only new volumes or parts are added."),MATCH_PARENT,WRAP_CONTENT,12);
        count(save);a.root.requestFocus();scrollView.post(()->scrollView.scrollTo(0,scroll));
    }

    private void count(TextView save){
        int count=0;
        for(Suggestion row:rows)if(row.checked)count++;
        save.setEnabled(count>0);save.setAlpha(count>0?1f:.45f);save.setText("Save "+count);
    }

    void cancel(MainActivity a){
        if(rows==null){cancelled=true;a.home();return;}
        if(lookup!=null){lookup.stop();lookup.finish(rows);lookup=null;show(a);return;}
        if(rows.isEmpty()){a.home();return;}
        a.dialog("Discard these suggestions?").setMessage("Nothing has been saved.")
            .setNegativeButton("Keep reviewing",null).setPositiveButton("Discard",(d,i)->a.home()).show();
    }

    void save(MainActivity a){
        List<Suggestion> selected=new ArrayList<>();
        for(Suggestion row:rows)if(row.checked){
            for(Suggestion other:selected){
                Title t=row.title,u=other.title;
                if((sameName(t,u)&&t.manga()==u.manga()&&t.language.equalsIgnoreCase(u.language)&&t.edition.equalsIgnoreCase(u.edition))
                    ||Catalog.equivalent(t.isbn,u.isbn)){
                    a.message("Two entries match","Check “"+t.name+"” and combine its volumes in one entry or untick a duplicate.");
                    return;
                }
            }
            selected.add(row);
        }
        if(selected.isEmpty())return;
        try{apply(a.db,selected);}
        catch(Exception ex){a.message("Couldn’t save scan","Your shelf is unchanged. Check the entries and available storage.");return;}
        a.search="";a.filter=0;a.scrollPos=0;a.home();
        a.toast(selected.size()==1?"Saved 1 title":"Saved "+selected.size()+" titles");
    }

    static void apply(Shelf shelf,List<Suggestion> entries){
        SQLiteDatabase db=shelf.getWritableDatabase();
        db.beginTransaction();
        try{
            List<Title> library=shelf.all();
            for(Suggestion row:entries){
                Change change=check(row.title,library);
                if(change.blocked)throw new IllegalArgumentException();
                if(change.existing==null){
                    row.title.id=0;
                    shelf.save(row.title,row.cover);
                    // A rolled-back insert must never turn a staged item into an existing record.
                    row.title.id=0;
                    library.add(row.title);
                }else{
                    boolean manga=change.existing.manga();
                    if(manga)change.existing.volumes=change.combined;
                    else change.existing.parts=change.combined;
                    android.content.ContentValues update=new android.content.ContentValues();
                    change.existing.total=change.total;
                    update.put("total",change.total);
                    change.existing.complete=change.complete;
                    update.put("complete",change.complete);
                    update.put(manga?"volumes":"parts",change.combined);
                    if(db.update("titles",update,"id=?",new String[]{Long.toString(change.existing.id)})!=1)
                        throw new IllegalStateException();
                }
            }
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
}

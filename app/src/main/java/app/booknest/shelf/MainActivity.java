package app.booknest.shelf;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.text.*;
import android.util.LruCache;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.io.*;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import static app.booknest.shelf.Art.*;
import static android.view.ViewGroup.LayoutParams.*;
import static android.widget.LinearLayout.*;
import static app.booknest.shelf.Shelf.Title;

public class MainActivity extends Activity {
    static final int PICK_COVER=10,SCAN=11,BACKUP=12,RESTORE=13,PICK_BARCODE=14,TAKE_SHELF=15,PICK_SHELF=16;
    // Window colours are independent of the light, printable PDF palette.
    boolean dark;
    int PAPER=Art.PAPER,INK=Art.INK,GREEN=Art.GREEN,MUTED=Art.MUTED,PALE=Art.PALE;
    int GAP_INK=Art.GAP_INK,GAP_PAPER=Art.GAP_PAPER,SURFACE=Color.WHITE,BASE=0xFFEDEEE6;
    int LINE=0xFFDCDFD4,ON_ACCENT=0xFFFFFFFF,RED=0xFFA63827;
    static final String[] SORT={"Recently added","Title A–Z","Author A–Z","Reading first","Missing first","Complete first"};
    static final ExecutorService TASKS=Executors.newSingleThreadExecutor();
    Shelf db;
    ScanReview scan;
    List<Title> all,shown;
    LinearLayout root,body;
    GridView grid;
    EditText query,name,author,volumes,isbn,synopsis;
    Catalog catalog;
    LookupPanel lookupPanel;
    TextView noMatch,online,helper,volLabel,removeCover;
    TextView setCount;
    Switch complete;
    EditText total,publisher,paid,currency;
    String lastEdition,autoTotal="",autoPublisher="";
    final LibraryViews library=new LibraryViews(this);
    int layoutMode,coverSize;
    long page;
    TextView languageButton,editionButton,volumeHeading,nextButton;
    LinearLayout blackBooks;
    String language="",edition="";
    Art.Cover thumb;
    ScrollView form;
    boolean editing,manga=true;
    int filter,sort,status,scrollPos;
    long editId;
    byte[] image;
    String search="";
    LruCache<Long,Bitmap> images=new LruCache<Long,Bitmap>(8192){
        protected int sizeOf(Long id,Bitmap b){return Math.max(1,b.getAllocationByteCount()/1024);}
    };

    @Override public void onCreate(Bundle state){
        int theme=getPreferences(0).getInt("theme",0);
        dark=theme==2||theme==0&&(getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        if(dark){
            setTheme(R.style.BooknestDark);
            PAPER=0xFF101D19;INK=0xFFEAF4EB;MUTED=0xFFADC2B6;GREEN=0xFF88DBAF;
            ON_ACCENT=0xFF0F3328;PALE=0xFF203E33;BASE=0xFF23352E;SURFACE=0xFF192B24;
            LINE=0xFF3B5045;GAP_PAPER=0xFF503420;GAP_INK=0xFFFFCE90;RED=0xFFFFA18D;
        }
        super.onCreate(state);
        layoutMode=getPreferences(0).getInt("layout",0);coverSize=getPreferences(0).getInt("size",1);
        db=new Shelf(this);
        setupCatalog();
        root=column();root.setBackgroundColor(PAPER);
        root.setFocusableInTouchMode(true);
        if(Build.VERSION.SDK_INT>=30){
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((v,insets)->{
                Insets pad=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
                v.setPadding(pad.left,pad.top,pad.right,pad.bottom);
                return insets;
            });
        }
        setContentView(root);
        sort=getPreferences(0).getInt("sort",0);
        if(state!=null){
            filter=state.getInt("filter");search=state.getString("query","");
            scrollPos=state.getInt("scroll");
            if(state.getBoolean("scanning")){
                scan=(ScanReview)getLastNonConfigurationInstance();
                if(scan==null){home();toast("Scan closed. Your shelf is unchanged.");return;}
                if(!state.getBoolean("editing")){scan.show(this);return;}
            }
            if(state.getBoolean("editing")){
                Title t=new Title();t.id=state.getLong("id");t.name=state.getString("name","");
                t.synopsis=state.getString("synopsis","");t.author=state.getString("author","");t.isbn=state.getString("isbn","");
                t.language=state.getString("language","");t.edition=state.getString("edition","");
                t.volumes=state.getString("vol","1");t.status=state.getInt("status");t.complete=state.getBoolean("complete");
                edit(t,state);
                return;
            }
        }
        home();
        if(state!=null){
            long restorePage=state.getLong("page");
            if(restorePage==-1)library.stats();
            else for(Title t:all)if(t.id==restorePage){library.details(t,state.getInt("range"));break;}
        }
    }
    @Override protected void onSaveInstanceState(Bundle out){
        super.onSaveInstanceState(out);
        out.putString("query",search);out.putInt("filter",filter);
        out.putInt("scroll",grid==null||editing?scrollPos:grid.getFirstVisiblePosition());
        out.putLong("page",page);out.putInt("range",library.range);
        out.putBoolean("editing",editing);
        out.putBoolean("scanning",scan!=null);
        if(editing){
            out.putString("synopsis",value(synopsis));out.putLong("id",editId);out.putString("name",value(name));out.putString("author",value(author));
            out.putString("isbn",value(isbn));out.putString("vol",value(volumes));out.putInt("status",status);out.putBoolean("complete",complete.isChecked());
            out.putString("target",value(total));out.putString("publisher",value(publisher));
            out.putString("paid",value(paid));out.putString("currency",value(currency));
            out.putString("autoTotal",autoTotal);out.putString("autoPublisher",autoPublisher);
            out.putString("language",language);out.putString("edition",edition);
            out.putBoolean("manga",manga);out.putByteArray("image",image);out.putInt("formY",form.getScrollY());
        }
    }
    @Override protected void onDestroy(){
        if(lookupPanel!=null)lookupPanel.stop();
        super.onDestroy();
        TASKS.execute(db::close);
    }
    @Override public Object onRetainNonConfigurationInstance(){return scan;}
    @Override public void onBackPressed(){
        if(editing)cancel();
        else if(scan!=null)scan.cancel(this);
        else if(page!=0)home();
        else super.onBackPressed();
    }
    void hideKeyboard(){
        ((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(root.getWindowToken(),0);
        root.requestFocus();
    }
    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    LinearLayout column(){LinearLayout box=new LinearLayout(this);box.setOrientation(VERTICAL);return box;}
    LinearLayout row(){LinearLayout box=new LinearLayout(this);box.setGravity(Gravity.CENTER_VERTICAL);return box;}
    LinearLayout.LayoutParams lp(int width,int height){
        return new LinearLayout.LayoutParams(width>0?dp(width):width,height>0?dp(height):height);
    }
    void add(LinearLayout box,View v,int w,int h,int top){
        LinearLayout.LayoutParams p=lp(w,h);p.topMargin=dp(top);
        if(w==0||h==0)p.weight=1;
        box.addView(v,p);
    }
    void gap(LinearLayout box,int width){add(box,new View(this),width,1,0);}
    TextView text(String str,int size,int color,Typeface font){
        TextView v=new TextView(this);v.setText(str);v.setTextSize(size);v.setTextColor(color);
        v.setTypeface(font);v.setIncludeFontPadding(false);return v;
    }
    TextView caption(String str){return text(str,14,MUTED,Typeface.DEFAULT);}
    GradientDrawable bg(int color,int radius,int border){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));
        if(border!=0)d.setStroke(dp(1),border);return d;
    }
    void touch(View v,int color,int radius,int border,Runnable fn){
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33135340),bg(color,radius,border),bg(ON_ACCENT,radius,0)));
        v.setOnClickListener(x->fn.run());v.setFocusable(true);
        v.setAccessibilityDelegate(new View.AccessibilityDelegate(){
            @Override public void onInitializeAccessibilityNodeInfo(View host,android.view.accessibility.AccessibilityNodeInfo info){
                super.onInitializeAccessibilityNodeInfo(host,info);info.setClassName("android.widget.Button");
            }
        });
    }
    Drawable icon(int res,int color){
        Drawable d=getDrawable(res).mutate();d.setTint(color);return d;
    }
    TextView button(String str,boolean primary,int res,Runnable fn){
        TextView v=text(str,15,primary?ON_ACCENT:GREEN,HEAD);v.setGravity(Gravity.CENTER);
        if(res!=0){v.setCompoundDrawablesRelativeWithIntrinsicBounds(icon(res,primary?ON_ACCENT:GREEN),null,null,null);v.setCompoundDrawablePadding(dp(6));}
        v.setPadding(dp(14),dp(10),dp(14),dp(10));v.setMinHeight(dp(48));
        touch(v,primary?GREEN:SURFACE,15,primary?0:LINE,fn);
        return v;
    }
    ImageView action(int res,String desc,Runnable fn){
        ImageView v=new ImageView(this);v.setImageDrawable(icon(res,INK));v.setContentDescription(desc);
        v.setScaleType(ImageView.ScaleType.CENTER);touch(v,Color.TRANSPARENT,25,0,fn);return v;
    }
    void watch(EditText field,Runnable changed){
        field.addTextChangedListener(new TextWatcher(){
            public void afterTextChanged(Editable s){changed.run();}
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){}
        });
    }
    EditText field(String hint,String current,int max){
        EditText v=new EditText(this);v.setSingleLine(true);v.setHint(hint);v.setContentDescription(hint);
        v.setTextSize(16);v.setTextColor(INK);v.setHintTextColor(dark?MUTED:0xFF758077);
        v.setBackground(bg(SURFACE,14,LINE));v.setPadding(dp(14),dp(11),dp(14),dp(11));
        v.setMinHeight(dp(50));v.setFilters(new InputFilter[]{new InputFilter.LengthFilter(max)});
        v.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        v.setText(current);v.setSelection(v.length());
        return v;
    }
    static String value(EditText v){return v.getText().toString().trim();}
    LinearLayout options(String[] items,int selected,Consumer<Integer> pick){
        LinearLayout box=row();box.setBackground(bg(BASE,16,0));box.setPadding(dp(3),dp(3),dp(3),dp(3));
        for(int i=0;i<items.length;i++){
            int idx=i;
            TextView v=text(items[i],14,INK,HEAD);v.setGravity(Gravity.CENTER);v.setMinHeight(dp(44));
            add(box,v,0,WRAP_CONTENT,0);v.setOnClickListener(x->{choose(box,idx);pick.accept(idx);});
        }
        choose(box,selected);return box;
    }
    void choose(LinearLayout box,int selected){
        for(int j=0;j<box.getChildCount();j++){
            TextView v=(TextView)box.getChildAt(j);v.setSelected(j==selected);
            v.setTextColor(j==selected?ON_ACCENT:MUTED);v.setBackground(bg(j==selected?GREEN:0,13,0));
        }
    }
    void toast(String msg){Toast.makeText(this,msg,Toast.LENGTH_LONG).show();}
    AlertDialog.Builder dialog(String title){return new AlertDialog.Builder(this).setTitle(title);}
    void message(String title,String msg){dialog(title).setMessage(msg).setPositiveButton("OK",null).show();}
    void reset(){
        if(lookupPanel!=null){lookupPanel.stop();lookupPanel=null;}
        page=0;hideKeyboard();root.removeAllViews();
        body=column();body.setPadding(dp(20),dp(5),dp(20),0);
        add(root,body,MATCH_PARENT,MATCH_PARENT,0);
    }
    void home(){
        reset();editing=false;grid=null;scan=null;
        all=db.all();shown=new ArrayList<>();
        LinearLayout bar=row();
        ImageView logo=new ImageView(this);logo.setImageResource(R.drawable.booknest);
        if(getResources().getConfiguration().screenWidthDp>=360||all.isEmpty()){
            add(bar,logo,34,34,0);gap(bar,9);
        }
        add(bar,text("Booknest",24,INK,SERIF),0,WRAP_CONTENT,0);
        add(bar,action(R.drawable.camera,"Scan shelf",this::scanShelf),48,48,0);
        if(!all.isEmpty())add(bar,action(R.drawable.share,"Share collection",this::share),48,48,0);
        add(bar,action(R.drawable.more,"More options",this::menu),48,48,0);
        add(body,bar,MATCH_PARENT,60,0);
        View line=new View(this);line.setBackgroundColor(LINE);add(body,line,MATCH_PARENT,1,1);
        if(all.isEmpty()){
            ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);
            LinearLayout empty=column();empty.setGravity(Gravity.CENTER);
            empty.setPadding(0,dp(22),0,dp(30));scroll.addView(empty);
            add(empty,new Welcome(this),MATCH_PARENT,212,0);
            TextView title=text("Start your shelf",30,INK,SERIF);title.setGravity(Gravity.CENTER);
            add(empty,title,MATCH_PARENT,WRAP_CONTENT,19);
            TextView hint=text("Keep track of your books and manga,\nthen share your collection with a friend.",16,MUTED,Typeface.DEFAULT);
            hint.setGravity(Gravity.CENTER);hint.setLineSpacing(dp(4),1);add(empty,hint,MATCH_PARENT,WRAP_CONTENT,12);
            add(empty,button("Add your first title",true,R.drawable.plus,this::newTitle),WRAP_CONTENT,WRAP_CONTENT,26);
            add(empty,button("Scan shelf",false,R.drawable.camera,this::scanShelf),WRAP_CONTENT,WRAP_CONTENT,9);
            TextView restore=button("Restore a backup",false,0,this::pickBackup);
            touch(restore,0,18,0,this::pickBackup);add(empty,restore,WRAP_CONTENT,WRAP_CONTENT,5);
            add(body,scroll,MATCH_PARENT,0,0);
            return;
        }
        LinearLayout summary=row();LinearLayout numbers=column();
        add(numbers,text("My shelf",31,INK,SERIF),MATCH_PARENT,WRAP_CONTENT,0);
        TextView stats=text(Shelf.stats(all),14,GREEN,HEAD);
        stats.setCompoundDrawablesRelativeWithIntrinsicBounds(icon(R.drawable.chart,GREEN),null,null,null);
        stats.setCompoundDrawablePadding(dp(6));
        add(numbers,stats,MATCH_PARENT,WRAP_CONTENT,4);
        numbers.setContentDescription(Shelf.stats(all)+", view statistics");
        touch(numbers,0,10,0,library::stats);
        add(summary,numbers,0,WRAP_CONTENT,0);gap(summary,4);
        add(summary,button("Add title",true,R.drawable.plus,this::newTitle),WRAP_CONTENT,WRAP_CONTENT,0);
        add(body,summary,MATCH_PARENT,WRAP_CONTENT,16);
        LinearLayout find=row();
        query=field("Search my shelf",search,160);
        query.setInputType(InputType.TYPE_CLASS_TEXT);query.setTextSize(15);
        query.setCompoundDrawablesRelativeWithIntrinsicBounds(icon(R.drawable.search,MUTED),null,null,null);
        query.setCompoundDrawablePadding(dp(8));query.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        query.setOnEditorActionListener((v,k,e)->{hideKeyboard();return true;});
        add(find,query,0,WRAP_CONTENT,0);gap(find,4);
        add(find,action(R.drawable.layout,"Shelf appearance",library::appearance),44,48,0);
        add(find,action(R.drawable.sort,"Sort shelf",this::sortMenu),48,48,0);
        add(body,find,MATCH_PARENT,WRAP_CONTENT,17);
        add(body,options(new String[]{"All","Manga","Books"},filter,i->{filter=i;refresh();hideKeyboard();}),MATCH_PARENT,WRAP_CONTENT,11);
        noMatch=caption("No matches on your shelf.");noMatch.setGravity(Gravity.CENTER);
        add(body,noMatch,MATCH_PARENT,WRAP_CONTENT,20);
        online=button("Find manga online",false,R.drawable.search,()->{
            Title t=new Title();t.name=search.trim();t.volumes=filter==2?"":"1";
            edit(t,null);lookupPanel.explicit();
        });
        add(body,online,MATCH_PARENT,WRAP_CONTENT,10);
        grid=layoutMode==2?new LibraryViews.Bookcase(this):new GridView(this);
        int width=getResources().getConfiguration().screenWidthDp;
        int columns=coverSize==0?Math.max(3,width/115):coverSize==1?Math.max(2,width/174):Math.max(1,width/256);
        grid.setNumColumns(layoutMode==1?1:columns);
        grid.setHorizontalSpacing(dp(layoutMode==2?0:coverSize==0?10:16));
        grid.setVerticalSpacing(dp(layoutMode==2?0:layoutMode==1?10:21));grid.setVerticalScrollBarEnabled(false);
        if(layoutMode!=2)grid.setPadding(0,dp(4),0,dp(32));
        grid.setClipToPadding(false);
        grid.setSelector(new ColorDrawable(0x14000000));grid.setAdapter(new Cards());
        grid.setOnItemClickListener((parent,v,i,id)->library.details(shown.get(i),0));
        grid.setOnItemLongClickListener((parent,v,i,id)->{edit(shown.get(i),null);return true;});
        add(body,grid,MATCH_PARENT,0,15);
        watch(query,()->{search=query.getText().toString();refresh();});
        refresh();grid.setSelection(scrollPos);root.requestFocus();
    }
    void newTitle(){Title t=new Title();t.volumes=filter==2?"":"1";edit(t,null);}
    void refresh(){
        String q=search.trim().toLowerCase(Locale.ROOT);
        shown.clear();
        for(Title t:all){
            if(filter!=0 && filter!=(t.manga()?1:2))continue;
            if(t.matches(q))shown.add(t);
        }
        if(sort==1)shown.sort((a,b)->a.name.compareToIgnoreCase(b.name));
        if(sort==2)shown.sort((a,b)->a.author.compareToIgnoreCase(b.author));
        if(sort==3)shown.sort((a,b)->Integer.compare(a.status==1?-1:a.status,b.status==1?-1:b.status));
        if(sort==4)shown=Shelf.missingFirst(shown);
        if(sort==5)shown.sort((a,b)->a.complete==b.complete
            ?a.name.compareToIgnoreCase(b.name):Boolean.compare(b.complete,a.complete));
        noMatch.setVisibility(shown.isEmpty()?View.VISIBLE:View.GONE);
        online.setText(filter==2?"Find books online":"Find manga online");
        online.setVisibility(shown.isEmpty()&&!q.isEmpty()?View.VISIBLE:View.GONE);
        ((Cards)grid.getAdapter()).notifyDataSetChanged();grid.setSelection(0);
    }
    Bitmap bitmap(byte[] data){return data==null?null:BitmapFactory.decodeByteArray(data,0,data.length);}
    class Cards extends BaseAdapter {
        public int getCount(){return shown.size();}
        public Title getItem(int i){return shown.get(i);}
        public long getItemId(int i){return getItem(i).id;}
        private final android.util.SparseIntArray heights=new android.util.SparseIntArray();
        private LinearLayout sample;
        private int measuredWidth,columns;
        @Override public void notifyDataSetChanged(){
            heights.clear();super.notifyDataSetChanged();
        }
        public View getView(int i,View existing,ViewGroup parent){
            if(layoutMode!=0)return library.alternateCard(getItem(i),existing);
            int width=grid.getColumnWidth(),count=Math.max(1,grid.getNumColumns());
            if(width!=measuredWidth||count!=columns){
                measuredWidth=width;columns=count;heights.clear();
            }
            // GridView positions the next row using the last card. Reserve enough
            // space for the tallest label without loading any extra covers.
            int first=i-i%count;
            int height=heights.get(first);
            if(height==0&&width>0){
                for(int pos=first;pos<Math.min(first+count,getCount());pos++){
                    sample=bind(getItem(pos),sample);
                    sample.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
                    height=Math.max(height,sample.getMeasuredHeight());
                }
                heights.put(first,height);
            }
            Title t=getItem(i);
            LinearLayout card=bind(t,(LinearLayout)existing);
            card.setMinimumHeight(height);
            Bitmap pic=images.get(t.id);
            if(pic==null){pic=bitmap(db.cover(t.id));if(pic!=null)images.put(t.id,pic);}
            ((Cover)card.getChildAt(0)).bind(t.name,pic);
            return card;
        }
        private LinearLayout bind(Title t,LinearLayout existing){
            LinearLayout card;
            if(existing==null){
                card=column();
                add(card,new Cover(MainActivity.this),MATCH_PARENT,WRAP_CONTENT,0);
                TextView title=text("",17,INK,HEAD);title.setSingleLine();title.setEllipsize(TextUtils.TruncateAt.END);
                add(card,title,MATCH_PARENT,WRAP_CONTENT,9);
                TextView by=caption("");by.setSingleLine();by.setEllipsize(TextUtils.TruncateAt.END);
                add(card,by,MATCH_PARENT,WRAP_CONTENT,3);
                TextView print=text("",13,INK,HEAD);
                add(card,print,MATCH_PARENT,WRAP_CONTENT,5);
                TextView owned=text("",13,GREEN,HEAD);
                owned.setMaxLines(2);owned.setEllipsize(TextUtils.TruncateAt.END);
                add(card,owned,MATCH_PARENT,WRAP_CONTENT,5);
                LinearLayout badges=row();
                TextView label=text("",12,GREEN,HEAD);
                label.setMaxLines(3);label.setEllipsize(TextUtils.TruncateAt.END);
                label.setPadding(dp(8),dp(5),dp(8),dp(5));add(badges,label,WRAP_CONTENT,WRAP_CONTENT,0);
                TextView badge=text("",12,GAP_INK,HEAD);
                badge.setMaxLines(2);badge.setEllipsize(TextUtils.TruncateAt.END);
                badge.setPadding(dp(8),dp(5),dp(8),dp(5));
                add(badges,badge,WRAP_CONTENT,WRAP_CONTENT,0);
                add(card,badges,MATCH_PARENT,WRAP_CONTENT,8);
                add(card,new LibraryViews.Meter(MainActivity.this),MATCH_PARENT,WRAP_CONTENT,7);
            }else card=existing;
            ((TextView)card.getChildAt(1)).setText(t.name);
            ((TextView)card.getChildAt(2)).setText(t.author.isEmpty()?t.kind():t.author);
            TextView print=(TextView)card.getChildAt(3);
            print.setText(t.printing());print.setVisibility(t.printing().isEmpty()?View.GONE:View.VISIBLE);
            ((LibraryViews.Meter)card.getChildAt(6)).bind(t);
            String gaps=t.missingLabel();
            String marker=t.complete?"Complete":gaps;
            TextView owned=(TextView)card.getChildAt(4);
            owned.setVisibility(marker.isEmpty()?View.GONE:View.VISIBLE);
            owned.setText(marker.isEmpty()?"":t.label());
            LinearLayout badges=(LinearLayout)card.getChildAt(5);
            TextView label=(TextView)badges.getChildAt(0),badge=(TextView)badges.getChildAt(1);
            badge.setTextColor(t.complete?ON_ACCENT:GAP_INK);
            badge.setBackground(bg(t.complete?GREEN:GAP_PAPER,8,0));
            badge.setText(marker);badge.setVisibility(marker.isEmpty()?View.GONE:View.VISIBLE);
            label.setText((marker.isEmpty()?t.label()+"  ·  ":"")+Shelf.STATES[t.status]);
            boolean stack=!marker.isEmpty()&&label.getPaint().measureText(Shelf.STATES[t.status])
                +badge.getPaint().measureText(marker)+dp(37)>measuredWidth;
            badges.setOrientation(stack?VERTICAL:HORIZONTAL);
            LayoutParams spacing=(LayoutParams)badge.getLayoutParams();
            spacing.setMarginStart(stack?0:dp(5));spacing.topMargin=stack?dp(4):0;
            label.setTextColor(t.manga()?GREEN:dark?GAP_INK:0xFF84452E);
            label.setBackground(bg(t.manga()?PALE:dark?GAP_PAPER:0xFFF8E5D2,8,0));
            card.setContentDescription(t.description()+(gaps.isEmpty()?"":" · "+gaps));return card;
        }
    }
    void sortMenu(){
        dialog("Sort shelf").setSingleChoiceItems(SORT,sort,(d,i)->{
            sort=i;getPreferences(0).edit().putInt("sort",i).apply();refresh();d.dismiss();
        }).show();
    }
    String initial;
    String draft(){
        return value(total)+"\n"+value(publisher)+"\n"+value(paid)+"\n"+value(currency)+"\n"+language+"\n"+edition+"\n"+value(synopsis)+"\n"+value(name)+"\n"+value(author)+"\n"+value(isbn)+"\n"+manga+"\n"+value(volumes)+"\n"+status+"\n"+complete.isChecked()+"\n"+Arrays.hashCode(image);
    }
    void leaveEditor(){if(scan!=null)scan.show(this);else home();}
    void cancel(){
        if(initial.equals(draft())){leaveEditor();return;}
        dialog("Discard changes?").setMessage("Your edits haven’t been saved.")
            .setNegativeButton("Keep editing",null).setPositiveButton("Discard",(d,i)->leaveEditor()).show();
    }
    void label(LinearLayout container,String str){
        add(container,text(str,14,INK,HEAD),MATCH_PARENT,WRAP_CONTENT,17);
    }
    void edit(Title item,Bundle saved){
        if(grid!=null)scrollPos=grid.getFirstVisiblePosition();
        reset();language=item.language;edition=item.edition;editing=true;editId=item.id;status=item.status;
        manga=saved==null?item.manga():saved.getBoolean("manga");
        image=saved==null?(editId==0?null:db.cover(editId)):saved.getByteArray("image");
        LinearLayout bar=row();
        add(bar,action(R.drawable.back,"Back",this::cancel),48,48,0);
        add(bar,text(scan!=null?"Edit details":editId==0?"Add title":"Edit title",24,INK,SERIF),0,WRAP_CONTENT,0);
        add(bar,button(scan!=null?"Done":"Save",true,0,this::save),WRAP_CONTENT,WRAP_CONTENT,0);
        add(body,bar,MATCH_PARENT,62,0);
        form=new ScrollView(this);form.setVerticalScrollBarEnabled(false);
        LinearLayout fields=column();fields.setPadding(0,0,0,dp(34));
        form.addView(fields);add(body,form,MATCH_PARENT,0,0);
        if(scan!=null)add(fields,caption("Done returns to review. Use the search icon to look up this title online."),MATCH_PARENT,WRAP_CONTENT,8);
        add(fields,options(new String[]{"Manga","Book"},manga?0:1,i->{
            if(manga==(i==0))return;
            manga=i==0;
            if(manga&&value(volumes).isEmpty())volumes.setText("1");
            else if(!manga&&editId==0&&scan==null&&value(volumes).equals("1"))volumes.setText("");
            if(!manga&&Shelf.paired(edition))edition="";
            refreshPrinting();
            lookupPanel.changed();
        }),MATCH_PARENT,WRAP_CONTENT,12);
        LinearLayout media=row();thumb=new Cover(this);
        thumb.setContentDescription("Select a cover photo");thumb.setOnClickListener(v->pickPhoto(PICK_COVER));
        add(media,thumb,88,124,0);gap(media,18);
        LinearLayout tools=column();
        add(tools,button("Choose cover",false,0,()->pickPhoto(PICK_COVER)),MATCH_PARENT,WRAP_CONTENT,0);
        removeCover=text("Remove cover",14,RED,HEAD);removeCover.setGravity(Gravity.CENTER);
        touch(removeCover,0,12,0,()->{image=null;updateCover();});
        add(tools,removeCover,MATCH_PARENT,45,2);
        add(media,tools,0,WRAP_CONTENT,0);add(fields,media,MATCH_PARENT,WRAP_CONTENT,18);
        label(fields,"Title");
        LinearLayout titleRow=row();
        name=field("Title",item.name,160);
        name.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        name.setOnEditorActionListener((v,k,e)->{lookupPanel.explicit();return true;});
        add(titleRow,name,0,WRAP_CONTENT,0);gap(titleRow,4);
        add(titleRow,action(R.drawable.search,"Search for title details",()->lookupPanel.explicit()),48,48,0);
        add(fields,titleRow,MATCH_PARENT,WRAP_CONTENT,6);
        LinearLayout matches=column();add(fields,matches,MATCH_PARENT,WRAP_CONTENT,7);
        lookupPanel=new LookupPanel(this,matches);
        watch(name,()->{
            if(image==null)updateCover();
            if(Shelf.BLACK.equals(edition)&&!Shelf.deathNote(value(name))){
                edition="";refreshPrinting();
            }
            if(manga&&edition.isEmpty()&&isBlackTitle(value(name))){
                edition=Shelf.BLACK;refreshPrinting();
            }
            lookupPanel.changed();
        });updateCover();
        label(fields,"Author");
        author=field("Author (optional)",item.author,160);add(fields,author,MATCH_PARENT,WRAP_CONTENT,6);
        LinearLayout choices=row(),languages=column(),editions=column();
        label(languages,"Language");label(editions,"Edition");
        languageButton=picker(this::pickLanguage);editionButton=picker(this::pickEdition);
        add(languages,languageButton,MATCH_PARENT,WRAP_CONTENT,6);
        add(editions,editionButton,MATCH_PARENT,WRAP_CONTENT,6);
        add(choices,languages,0,WRAP_CONTENT,0);gap(choices,10);add(choices,editions,0,WRAP_CONTENT,0);
        add(fields,choices,MATCH_PARENT,WRAP_CONTENT,0);
        LinearLayout block=column(),heading=row();
        volumeHeading=text("Volumes owned",14,INK,HEAD);add(heading,volumeHeading,0,WRAP_CONTENT,0);
        setCount=button("Set count",false,0,this::setBookCount);
        add(heading,setCount,WRAP_CONTENT,WRAP_CONTENT,0);
        add(block,heading,MATCH_PARENT,WRAP_CONTENT,17);
        LinearLayout volRow=row();
        volumes=field("1–4, 6, 9–12",item.numbers(),2000);
        volumes.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        add(volRow,volumes,0,WRAP_CONTENT,0);gap(volRow,8);
        nextButton=button("Next",false,R.drawable.plus,this::nextVolume);
        add(volRow,nextButton,WRAP_CONTENT,WRAP_CONTENT,0);
        add(block,volRow,MATCH_PARENT,WRAP_CONTENT,6);
        blackBooks=row();
        for(int i=1;i<=6;i++){
            int number=i;
            TextView chip=text(String.valueOf(i),16,GREEN,HEAD);
            chip.setGravity(Gravity.CENTER);
            chip.setContentDescription("Book "+i+", original volumes "+(i*2-1)+" and "+(i*2));
            chip.setOnClickListener(v->toggleBook(number));
            if(i>1)gap(blackBooks,5);
            add(blackBooks,chip,0,46,0);
        }
        add(block,blackBooks,MATCH_PARENT,WRAP_CONTENT,8);
        volLabel=caption("");add(block,volLabel,MATCH_PARENT,WRAP_CONTENT,6);
        if(editId==0&&saved==null&&manga&&isBlackTitle(item.name))edition=Shelf.BLACK;
        lastEdition=edition;
        autoTotal=saved==null?"":saved.getString("autoTotal","");
        autoPublisher=saved==null?"":saved.getString("autoPublisher","");
        LinearLayout targetRow=row();
        add(targetRow,text("Total in this edition",14,INK,HEAD),0,WRAP_CONTENT,0);
        total=field("Unknown",saved==null?(item.total==0?"":String.valueOf(item.total)):saved.getString("target",""),5);
        total.setInputType(InputType.TYPE_CLASS_NUMBER);total.setKeyListener(android.text.method.DigitsKeyListener.getInstance("0123456789"));total.setContentDescription("Total in this edition");
        add(targetRow,total,116,WRAP_CONTENT,0);add(block,targetRow,MATCH_PARENT,WRAP_CONTENT,10);
        watch(total,this::showCount);
        watch(volumes,this::showCount);refreshPrinting();
        add(fields,block,MATCH_PARENT,WRAP_CONTENT,0);
        complete=new Switch(this);
        complete.setText("Collection complete");complete.setTextSize(15);
        complete.setTextColor(INK);complete.setTypeface(HEAD);complete.setMinHeight(dp(48));
        complete.setChecked(item.complete);
        add(fields,complete,MATCH_PARENT,WRAP_CONTENT,9);
        add(fields,caption("Turn on when you own the full set."),MATCH_PARENT,WRAP_CONTENT,0);
        label(fields,"Reading status");
        add(fields,options(Shelf.STATES,status,i->status=i),MATCH_PARENT,WRAP_CONTENT,7);
        label(fields,"ISBN (optional)");
        LinearLayout codes=row();
        isbn=field("ISBN-10 or ISBN-13",item.isbn,20);isbn.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        add(codes,isbn,0,WRAP_CONTENT,0);gap(codes,8);
        add(codes,button("Scan",false,R.drawable.scan,this::scanMenu),WRAP_CONTENT,WRAP_CONTENT,0);
        add(fields,codes,MATCH_PARENT,WRAP_CONTENT,6);
        helper=caption("Use an ISBN for a specific printed volume or edition.");
        add(fields,helper,MATCH_PARENT,WRAP_CONTENT,8);
        add(fields,button("Look up ISBN",false,R.drawable.search,this::lookup),MATCH_PARENT,WRAP_CONTENT,10);
        label(fields,"Publisher");
        publisher=field("Publisher (optional)",saved==null?item.publisher:saved.getString("publisher",""),120);
        add(fields,publisher,MATCH_PARENT,WRAP_CONTENT,6);
        label(fields,"Total paid for this title (optional)");
        LinearLayout cost=row();
        paid=field("Amount",saved==null?(item.paid<0?"":java.math.BigDecimal.valueOf(item.paid,2).toPlainString()):saved.getString("paid",""),12);
        paid.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
        String unit=item.currency.isEmpty()?getPreferences(0).getString("currency","EUR"):item.currency;
        currency=field("Currency",saved==null?unit:saved.getString("currency",unit),3);
        currency.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        add(cost,paid,0,WRAP_CONTENT,0);gap(cost,8);add(cost,currency,92,WRAP_CONTENT,0);
        add(fields,cost,MATCH_PARENT,WRAP_CONTENT,6);
        add(fields,caption("Included in backups and statistics only."),MATCH_PARENT,WRAP_CONTENT,5);
        label(fields,"Description");
        synopsis=field("Description (optional)","",12000);
        synopsis.setSingleLine(false);
        synopsis.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        synopsis.setMinLines(3);synopsis.setMaxLines(9);
        synopsis.setGravity(Gravity.TOP|Gravity.START);
        synopsis.setText(item.synopsis);
        synopsis.setVerticalScrollBarEnabled(true);
        synopsis.setOnTouchListener((v,e)->{
            if(e.getActionMasked()==MotionEvent.ACTION_DOWN && (v.canScrollVertically(-1)||v.canScrollVertically(1)))
                v.getParent().requestDisallowInterceptTouchEvent(true);
            return false;
        });
        add(fields,synopsis,MATCH_PARENT,WRAP_CONTENT,6);
        if(editId!=0){
            TextView delete=button("Delete title",false,0,()->dialog("Delete title?").setMessage("Remove “"+item.name+"” from your shelf?")
                .setNegativeButton("Cancel",null).setPositiveButton("Delete",(d,i)->{
                    db.remove(editId);images.remove(editId);search="";filter=0;scrollPos=0;home();
                }).show());
            delete.setTextColor(RED);add(fields,delete,MATCH_PARENT,WRAP_CONTENT,22);
        }
        root.requestFocus();
        initial=saved==null?draft():"";
        if(saved!=null)form.post(()->form.scrollTo(0,saved.getInt("formY")));
    }
    void updateCover(){
        thumb.bind(value(name).isEmpty()?"Booknest":value(name),bitmap(image));
        removeCover.setVisibility(image==null?View.GONE:View.VISIBLE);
    }
    void problem(EditText field,String hint){field.requestFocus();field.setError(hint);}
    static boolean isBlackTitle(String title){
        return Shelf.deathNote(title)&&TitleMatch.normalize(title).contains("black edition");
    }
    TextView picker(Runnable open){
        TextView v=button("",false,0,open);
        v.setCompoundDrawablesRelativeWithIntrinsicBounds(null,null,icon(R.drawable.chevron,GREEN),null);
        v.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        v.setPadding(dp(12),dp(10),dp(9),dp(10));
        return v;
    }
    void refreshPrinting(){
        boolean black=Shelf.BLACK.equals(edition);
        if(!edition.equals(lastEdition)){lastEdition=edition;autoTotal="";total.setText("");}
        total.setEnabled(!black);
        if(black&&!value(total).equals("6"))total.setText("6");
        languageButton.setText(language.isEmpty()?"Not set":language);
        editionButton.setText(edition.isEmpty()?"Standard":edition);
        languageButton.setContentDescription("Language, "+languageButton.getText());
        editionButton.setContentDescription("Edition, "+editionButton.getText());
        setCount.setVisibility(manga?View.GONE:View.VISIBLE);
        volumeHeading.setText(!manga?"Parts owned (optional)":Shelf.paired(edition)?"Physical books owned":"Volumes owned");
        blackBooks.setVisibility(Shelf.BLACK.equals(edition)?View.VISIBLE:View.GONE);
        volumes.setHint(!manga?"1–3, 5":Shelf.BLACK.equals(edition)?"1–6":"1–4, 6, 9–12");
        volumes.setContentDescription(volumeHeading.getText());
        volumes.setError(null);
        showCount();
    }
    void pickLanguage(){
        hideKeyboard();
        String[] choices={"Not set","English","German","Other language…"};
        dialog("Language").setItems(choices,(d,i)->{
            if(i==3){customLabel(true);return;}
            language=i==0?"":choices[i];refreshPrinting();
        }).show();
    }
    void pickEdition(){
        hideKeyboard();
        boolean death=manga&&Shelf.deathNote(value(name));
        String[] items=manga?new String[]{"Standard",death?"Black Edition (2-in-1)":"2-in-1","Other edition…"}
                            :new String[]{"Standard","Hardcover","Paperback","Other edition…"};
        dialog("Edition").setItems(items,(d,i)->{
            if(i==items.length-1){customLabel(false);return;}
            edition=i==0?"":death?Shelf.BLACK:items[i];
            refreshPrinting();
        }).show();
    }
    void customLabel(boolean lang){
        EditText input=field(lang?"Language":"Edition name",lang?language:edition,40);
        input.selectAll();
        LinearLayout box=column();box.setPadding(dp(22),dp(12),dp(22),0);
        add(box,input,MATCH_PARENT,WRAP_CONTENT,0);
        dialog(lang?"Other language":"Other edition").setView(box)
            .setNegativeButton("Cancel",null).setPositiveButton("Apply",(d,i)->{
                String label=value(input);
                if(lang){
                    if(label.equalsIgnoreCase("Deutsch")||label.equalsIgnoreCase("German"))label="German";
                    if(label.equalsIgnoreCase("Englisch")||label.equalsIgnoreCase("English"))label="English";
                    language=label;
                }else{
                    if(manga&&Shelf.deathNote(value(name))&&label.equalsIgnoreCase(Shelf.BLACK))label=Shelf.BLACK;
                    else if(label.equalsIgnoreCase(Shelf.BLACK)||label.equalsIgnoreCase(Shelf.DOUBLE)){
                        toast("Use the edition picker for two-in-one manga.");return;
                    }
                    edition=label.equalsIgnoreCase("Standard")?"":label;
                }
                refreshPrinting();
            }).show();
    }
    void toggleBook(int number){
        BitSet set;
        try{set=Shelf.physical(value(volumes),edition);}
        catch(IllegalArgumentException ex){set=new BitSet();}
        set.flip(number);
        volumes.setError(null);volumes.setText(Shelf.compact(set));volumes.setSelection(volumes.length());
    }
    void setBookCount(){
        LinearLayout box=column();box.setPadding(dp(22),dp(10),dp(22),0);
        add(box,caption("This replaces the list with consecutive parts starting at 1. For gaps, enter the numbers in Parts owned."),MATCH_PARENT,WRAP_CONTENT,0);
        EditText count=field("Number of parts","",5);
        count.setInputType(InputType.TYPE_CLASS_NUMBER);
        add(box,count,MATCH_PARENT,WRAP_CONTENT,10);
        AlertDialog prompt=dialog("Set book count").setView(box).setNegativeButton("Cancel",null)
            .setPositiveButton("Apply",null).show();
        prompt.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v->{
            try{
                int n=Integer.parseInt(value(count));
                if(n<1||n>99999)throw new IllegalArgumentException();
                volumes.setText(n==1?"1":"1–"+n);volumes.setSelection(volumes.length());
                prompt.dismiss();
            }catch(IllegalArgumentException ex){count.setError("Enter a number from 1 to 99999");}
        });
    }
    String volumeError(){
        if(!manga)return "Enter parts like 1–3, 5 or leave blank for one book.";
        if(Shelf.BLACK.equals(edition))return "Select Black Edition books 1–6. Use the numbers on the spines.";
        return Shelf.paired(edition)?"Use physical book numbers starting at 1.":"Enter volumes like 1–4, 6.";
    }
    void showCount(){
        BitSet set=new BitSet();
        boolean black=Shelf.BLACK.equals(edition);
        int target=value(total).isEmpty()?0:Integer.parseInt(value(total));
        if(!manga&&value(volumes).isEmpty()){
            volLabel.setText("Leave blank for one standalone book.");volLabel.setTextColor(MUTED);
            nextButton.setEnabled(true);nextButton.setAlpha(1f);return;
        }
        try{
            set=Shelf.physical(value(volumes),edition);
            int n=set.cardinality();
            String gaps=Shelf.missingLabel(set,edition,target);
            String summary=!manga?n+(n==1?" part":" parts")+"  ·  Enter part numbers or ranges":Shelf.paired(edition)
                ?(black?n+" of 6 books":n+(n==1?" book":" books"))+"  ·  Original volumes "+Shelf.originals(set)
                :n+(n==1?" volume":" volumes")+(gaps.isEmpty()?"  ·  Use ranges like 1–4, 6":"");
            if(target>0)summary=Shelf.regularCount(set)+"/"+target+" owned"+(set.get(0)?" + vol. 0":"")
                +(Shelf.paired(edition)?" · Original volumes "+Shelf.originals(set):"")
                +(value(total).equals(autoTotal)?" · MangaDex, check edition":"");
            volLabel.setText(summary+(gaps.isEmpty()?"":"\n"+gaps));
            volLabel.setTextColor(MUTED);
            if(target>0&&set.length()-1>target){
                volLabel.setText("Increase the total to include the highest number you own.");
                volLabel.setTextColor(RED);
            }
        }catch(IllegalArgumentException ex){
            volLabel.setText(volumeError());volLabel.setTextColor(RED);
        }
        if(black)for(int i=0;i<6;i++){
            TextView chip=(TextView)blackBooks.getChildAt(i*2);
            boolean on=set.get(i+1);
            chip.setSelected(on);chip.setTextColor(on?ON_ACCENT:GREEN);
            chip.setBackground(bg(on?GREEN:SURFACE,12,on?0:LINE));
        }
        boolean canNext=target==0||set.length()<=target;
        nextButton.setEnabled(canNext);nextButton.setAlpha(canNext?1f:.45f);
    }
    void nextVolume(){
        try{
            BitSet set=value(volumes).isEmpty()?new BitSet():Shelf.physical(value(volumes),edition);
            int next=Math.max(1,set.length());
            if(next>(Shelf.BLACK.equals(edition)?6:99999))throw new IllegalArgumentException();
            set.set(next);String updated=Shelf.compact(set);
            if(updated.length()>2000)throw new IllegalArgumentException();
            volumes.setText(updated);volumes.setSelection(volumes.length());
        }catch(IllegalArgumentException ex){problem(volumes,volumeError());}
    }
    String code(){return value(isbn).replaceAll("[\\s-]","").toUpperCase(Locale.ROOT);}
    void save(){
        if(lookupPanel.selecting){toast("Wait for the details or cancel lookup to save manually.");return;}
        if(value(name).isEmpty()){problem(name,"Enter a title");return;}
        Title t=new Title();t.language=language;t.edition=edition;t.name=value(name);t.synopsis=value(synopsis);t.author=value(author);t.isbn=code();t.id=editId;t.status=status;
        if(!t.isbn.isEmpty()&&!Media.valid(t.isbn)){problem(isbn,"Check the ISBN or leave it blank");return;}
        if(manga||!value(volumes).isEmpty())try{
            String numbers=Shelf.compact(Shelf.physical(value(volumes),edition));
            if(numbers.length()>2000)throw new IllegalArgumentException();
            if(manga)t.volumes=numbers;else t.parts=numbers;
        }catch(IllegalArgumentException ex){problem(volumes,volumeError());return;}
        if(!value(total).isEmpty()){
            t.total=Integer.parseInt(value(total));
            if(t.total==0){problem(total,"Enter a positive total or leave blank");return;}
            if(!t.numbered()){problem(volumes,"Enter the part numbers you own");return;}
            if(Shelf.parse(t.numbers()).length()-1>t.total){problem(total,"Total must include the highest owned number");return;}
        }
        t.publisher=value(publisher);
        if(!value(paid).isEmpty()){
            String amount=value(paid).replace(',','.');
            if(!amount.matches("[0-9]{1,9}([.][0-9]{1,2})?")){problem(paid,"Use an amount like 29.90");return;}
            t.paid=new java.math.BigDecimal(amount).movePointRight(2).longValueExact();
            t.currency=value(currency).toUpperCase(Locale.ROOT);
            if(!t.currency.matches("[A-Z]{3}")){problem(currency,"Use a code like EUR or USD");return;}
            getPreferences(0).edit().putString("currency",t.currency).apply();
        }
        t.complete=complete.isChecked();
        if(t.complete&&!t.missingLabel().isEmpty()){
            dialog("There’s a gap in this set").setMessage(t.missingLabel()+". Edit the numbers or turn off Collection complete to save.")
                .setNegativeButton("Keep editing",null)
                .setPositiveButton("Turn off and save",(d,i)->{complete.setChecked(false);save();}).show();
            return;
        }
        if(scan!=null){scan.done(this,t,image);return;}
        for(Title old:db.all()){
            if(old.id!=editId&&old.duplicateOf(t)){
                dialog("Already on your shelf").setMessage(old.description()+"\n\nSave a separate entry?")
                    .setNegativeButton("Cancel",null).setPositiveButton("Save separately",(d,i)->commit(t)).show();
                return;
            }
        }
        commit(t);
    }
    void commit(Title t){
        try{db.save(t,image);}
        catch(Exception ex){message("Couldn’t save","Check available storage and try again.");return;}
        images.remove(t.id);filter=0;search="";home();
        for(int i=0;i<shown.size();i++)if(shown.get(i).id==t.id){grid.setSelection(i);break;}
    }

    <T> void task(String title,String error,Callable<T> work,Consumer<T> success){
        AlertDialog loading=dialog(title).setView(new ProgressBar(this)).setCancelable(false).show();
        TASKS.execute(()->{
            try{
                T result=work.call();
                runOnUiThread(()->{
                    if(isDestroyed()||isFinishing())return;
                    loading.dismiss();success.accept(result);
                });
            }catch(Exception e){
                runOnUiThread(()->{
                    if(isDestroyed()||isFinishing())return;
                    loading.dismiss();message("Couldn’t finish",error);
                });
            }
        });
    }
    void launch(Intent intent,int id){
        try{startActivityForResult(intent,id);}
        catch(ActivityNotFoundException ex){message("No compatible app","Choose a file using another app or enter the details manually.");}
    }
    void pickPhoto(int id){launch(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE),id);}
    void scanMenu(){
        hideKeyboard();
        dialog("Fill the frame with the ISBN barcode").setItems(new String[]{"Take a photo","Choose a photo"},(d,i)->{
            if(i==1){pickPhoto(PICK_BARCODE);return;}
            capture(SCAN);
        }).show();
    }
    void capture(int request){
        new File(getCacheDir(),SharedFiles.CAMERA).delete();
        Uri uri=SharedFiles.uri(SharedFiles.CAMERA);
        Intent camera=new Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT,uri)
            .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION|Intent.FLAG_GRANT_READ_URI_PERMISSION);
        camera.setClipData(ClipData.newRawUri("Photo",uri));launch(camera,request);
    }
    void scanShelf(){
        hideKeyboard();
        LinearLayout box=column();box.setPadding(dp(22),dp(10),dp(22),0);
        add(box,caption("Fill the frame with 4–8 well-lit spines in a single row. Keep the numbers visible."),MATCH_PARENT,WRAP_CONTENT,0);
        Switch online=new Switch(this);
        online.setText("Look up scan results online");online.setChecked(photoLookup());
        add(box,online,MATCH_PARENT,52,10);
        add(box,caption("Your photo stays on this phone. Online lookup sends possible titles, including misread text, to MangaDex, Open Library or Google Books. Review before saving."),MATCH_PARENT,WRAP_CONTENT,2);
        ScrollView scroll=new ScrollView(this);scroll.addView(box);
        dialog("Scan shelf").setView(scroll).setNegativeButton("Cancel",null)
            .setNeutralButton("Choose photo",(d,i)->startPhoto(online.isChecked(),false))
            .setPositiveButton("Take photo",(d,i)->startPhoto(online.isChecked(),true)).show();
    }
    boolean photoLookup(){
        return getPreferences(0).getBoolean("photoLookup",getPreferences(0).getBoolean("autoLookup",true));
    }
    private void startPhoto(boolean online,boolean camera){
        getPreferences(0).edit().putBoolean("photoLookup",online).apply();
        if(camera)capture(TAKE_SHELF);else pickPhoto(PICK_SHELF);
    }
    void lookup(){
        String key=code();
        if(!Media.valid(key)){problem(isbn,"Enter a valid ISBN-10 or ISBN-13");return;}
        lookupPanel.byIsbn(key);
    }
    boolean autoLookup(){return scan==null&&getPreferences(0).getBoolean("autoLookup",true);}
    void setupCatalog(){
        catalog=new Catalog(LookupCache.get(this),getPreferences(0).getString("booksKey",""),new Catalog.Http());
    }
    void lookupSettings(){
        LinearLayout box=column();box.setPadding(dp(22),dp(10),dp(22),0);
        Switch enabled=new Switch(this);enabled.setText("Automatic title search");enabled.setChecked(autoLookup());
        add(box,enabled,MATCH_PARENT,52,0);
        add(box,caption("Manga titles go to MangaDex first. Other titles, ISBNs and unmatched manga use Open Library and Google Books. This controls searches as you type."),MATCH_PARENT,WRAP_CONTENT,4);
        Switch photos=new Switch(this);photos.setText("Look up scan results online");photos.setChecked(photoLookup());
        add(box,photos,MATCH_PARENT,52,10);
        add(box,caption("Send possible titles from shelf scans to the same catalogues. Photos stay on your phone."),MATCH_PARENT,WRAP_CONTENT,4);
        label(box,"Google Books API key (optional)");
        EditText key=field("Use shared quota","",220);
        key.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        key.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        key.setText(getPreferences(0).getString("booksKey",""));
        add(box,key,MATCH_PARENT,WRAP_CONTENT,6);
        add(box,caption("If Google limits requests, enter a key restricted to Books API. It stays in app storage and is used only for Google Books requests."),MATCH_PARENT,WRAP_CONTENT,8);
        ScrollView scroll=new ScrollView(this);scroll.addView(box);
        dialog("Book search").setView(scroll).setNegativeButton("Cancel",null)
            .setNeutralButton("Clear cache",(d,i)->{
                LookupCache.get(this).clear();toast("Search cache cleared. Your shelf is unchanged.");
            }).setPositiveButton("Save",(d,i)->{
                android.content.SharedPreferences.Editor settings=getPreferences(0).edit();
                settings.putBoolean("photoLookup",photos.isChecked());
                settings.putBoolean("autoLookup",enabled.isChecked()).putString("booksKey",value(key)).apply();
                setupCatalog();
            }).show();
    }
    void pickBackup(){launch(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),RESTORE);}
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(result!=RESULT_OK){
            if(request==SCAN||request==TAKE_SHELF)new File(getCacheDir(),SharedFiles.CAMERA).delete();
            return;
        }
        Uri uri=(request==SCAN||request==TAKE_SHELF)?SharedFiles.uri(SharedFiles.CAMERA):data==null?null:data.getData();
        if(uri==null)return;
        ContentResolver resolver=getContentResolver();
        switch(request){
            case TAKE_SHELF:case PICK_SHELF:
                if(grid!=null)scrollPos=grid.getFirstVisiblePosition();
                scan=ScanReview.start(getApplicationContext(),uri,request==TAKE_SHELF);
                scan.show(this);break;
            case PICK_COVER:
                task("Preparing cover…","Choose another cover photo.",()->Media.cover(Media.read(resolver,uri,1280)),
                    bytes->{image=bytes;updateCover();});break;
            case SCAN:case PICK_BARCODE:
                task("Reading barcode…","Try a clear, straight photo of the 978 or 979 barcode, or type the ISBN.",
                    ()->{try{return Media.barcode(Media.read(resolver,uri,2048));}
                         finally{if(request==SCAN)new File(getCacheDir(),SharedFiles.CAMERA).delete();}},
                    key->{isbn.setText(key);toast("ISBN scanned. Tap Look up ISBN for details.");});break;
            case BACKUP:
                task("Saving backup…","Choose a writable location and try again.",
                    ()->{db.backup(resolver.openOutputStream(uri,"wt"));return true;},done->toast("Backup saved"));break;
            case RESTORE:
                dialog("Restore this backup?").setMessage("This replaces your current shelf with the saved collection. Use a Booknest backup you trust.")
                    .setNegativeButton("Cancel",null).setPositiveButton("Restore",(d,i)->
                        task("Restoring…","Choose a valid Booknest backup. Your current shelf is unchanged.",
                             ()->db.restore(resolver.openInputStream(uri)),n->{
                                 images.evictAll();scrollPos=0;filter=0;search="";home();toast("Collection restored");
                             })).show();
                break;
        }
    }
    void pasteList(){
        EditText input=field("One title per line","",12000);
        input.setSingleLine(false);
        input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setGravity(Gravity.TOP|Gravity.START);
        input.setMinLines(4);input.setMaxLines(9);
        input.setHint("Dune\nFrieren | 1-3, 5");
        LinearLayout box=column();box.setPadding(dp(20),dp(10),dp(20),0);
        add(box,caption("Enter one book per line. For manga, add a vertical bar and the volumes you own."),MATCH_PARENT,WRAP_CONTENT,0);
        add(box,input,MATCH_PARENT,WRAP_CONTENT,10);
        ScrollView scroll=new ScrollView(this);scroll.addView(box);
        AlertDialog prompt=dialog("Paste list").setView(scroll).setNegativeButton("Cancel",null)
            .setPositiveButton("Review",null).show();
        prompt.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v->{
            List<SpineReader.Suggestion> rows;
            try{rows=SpineReader.parseList(input.getText().toString());}
            catch(IllegalArgumentException ex){problem(input,ex.getMessage());return;}
            prompt.dismiss();
            if(grid!=null)scrollPos=grid.getFirstVisiblePosition();
            scan=new ScanReview();scan.pasted=true;scan.prepare(rows,db.all());scan.show(this);
        });
    }
    void menu(){
        dialog("Booknest").setItems(new String[]{"Save backup","Restore backup","Book search","Paste list","Statistics","Shelf appearance","About Booknest"},(d,i)->{
            if(i==0){
                if(all.isEmpty()){toast("Add a title before backing up");return;}
                launch(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json")
                    .putExtra(Intent.EXTRA_TITLE,SharedFiles.exportName(LocalDateTime.now())+".json")
                    .addCategory(Intent.CATEGORY_OPENABLE),BACKUP);
            }else if(i==1)pickBackup();
            else if(i==2)lookupSettings();
            else if(i==3)pasteList();
            else if(i==4)library.stats();
            else if(i==5)library.appearance();
            else dialog("Booknest 1.12").setMessage("Your shelf is stored on this device. Save a backup before uninstalling or switching phones.\n\n"+getString(R.string.credits))
                .setPositiveButton("OK",null).setNeutralButton("License",(a,b)->{
                    try(Scanner notices=new Scanner(getResources().openRawResource(R.raw.ocr_notices),"UTF-8");
                        Scanner license=new Scanner(getResources().openRawResource(R.raw.zxing_license),"UTF-8")){
                        message("Open source licenses",notices.useDelimiter("\\A").next()+"\n"+license.useDelimiter("\\A").next());
                    }
                }).show();
        }).show();
    }
    void share(){
        hideKeyboard();
        List<Title> list=new ArrayList<>(all);
        String[] actions={"Send PDF with covers","Send text list","Copy list"};
        dialog("Share full shelf  ·  "+list.size()).setItems(actions,(d,i)->{
            if(i==0){
                task("Creating PDF…","Try sharing the text list instead.",()->Art.pdf(getCacheDir(),db,list),file->{
                    Uri uri=SharedFiles.uri(file.getName());
                    Intent pdf=new Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM,uri)
                         .putExtra(Intent.EXTRA_TITLE,file.getName()).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    pdf.setClipData(ClipData.newRawUri(file.getName(),uri));send(pdf);
                });
                return;
            }
            String text=Shelf.asText(list);
            if(i==1){
                if(text.length()>125000){toast("This list is long. Send a PDF instead.");return;}
                send(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,text));
            }else{
                if(text.length()>125000){toast("This list is long. Send a PDF instead.");return;}
                ((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Booknest",text));
                if(Build.VERSION.SDK_INT<33)toast("List copied");
            }
        }).setNegativeButton("Cancel",null).show();
    }
    void send(Intent content){
        try{startActivity(Intent.createChooser(content,"Share collection"));}
        catch(ActivityNotFoundException e){toast("No compatible app found");}
    }
}

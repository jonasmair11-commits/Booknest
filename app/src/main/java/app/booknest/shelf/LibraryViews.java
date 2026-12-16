package app.booknest.shelf;

import android.graphics.*;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.util.*;
import static android.view.ViewGroup.LayoutParams.*;
import static app.booknest.shelf.Art.*;
import static app.booknest.shelf.Shelf.Title;

/** Shelf presentation, navigation and edition details. */
final class LibraryViews {
    private final MainActivity a;
    int range;
    LibraryViews(MainActivity activity){a=activity;}

    void appearance(){
        a.hideKeyboard();
        LinearLayout box=a.column();box.setPadding(a.dp(18),0,a.dp(18),a.dp(12));
        int[] selected={a.layoutMode,a.coverSize,a.getPreferences(0).getInt("theme",0)};
        String[][] choices={{"Grid","List","Wood"},{"Small","Medium","Large"},{"System","Light","Dark"}};
        String[] names={"Shelf view","Cover size","Theme"};
        for(int i=0;i<names.length;i++){
            int index=i;
            a.label(box,names[i]);
            a.add(box,a.options(choices[i],selected[i],v->selected[index]=v),MATCH_PARENT,WRAP_CONTENT,6);
        }
        ScrollView scroll=new ScrollView(a);scroll.addView(box);
        a.dialog("Shelf appearance").setView(scroll).setNegativeButton("Cancel",null)
            .setPositiveButton("Apply",(d,i)->{
                boolean change=selected[2]!=a.getPreferences(0).getInt("theme",0);
                if(a.grid!=null)a.scrollPos=a.grid.getFirstVisiblePosition();
                a.getPreferences(0).edit().putInt("layout",selected[0]).putInt("size",selected[1])
                    .putInt("theme",selected[2]).apply();
                a.layoutMode=selected[0];a.coverSize=selected[1];
                if(change)a.recreate();else a.home();
            }).show();
    }

    static final class Meter extends LinearLayout {
        final TextView label;
        final Bar track;
        Meter(MainActivity a){
            super(a);setOrientation(VERTICAL);
            label=a.text("",13,a.GREEN,HEAD);
            track=new Bar(a);
            a.add(this,label,MATCH_PARENT,WRAP_CONTENT,0);
            a.add(this,track,MATCH_PARENT,6,5);
        }
        void bind(Title t){
            String progress=t.progress();
            setVisibility(progress.isEmpty()?GONE:VISIBLE);
            label.setText(progress);
            if(!progress.isEmpty())track.set(t.towardsTotal(),t.target());
        }
    }

    static final class Bar extends View {
        private float fraction;
        private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final MainActivity a;
        Bar(MainActivity a){super(a);this.a=a;}
        void set(long n,long total){fraction=total==0?0:Math.min(1,n/(float)total);invalidate();}
        @Override protected void onDraw(Canvas c){
            float h=getHeight(),w=getWidth();
            pen.setColor(a.BASE);c.drawRoundRect(0,0,w,h,h/2,h/2,pen);
            pen.setColor(a.GREEN);c.drawRoundRect(0,0,w*fraction,h,h/2,h/2,pen);
        }
    }

    View alternateCard(Title t,View recycled){
        boolean wood=a.layoutMode==2;
        LinearLayout row=(LinearLayout)recycled;
        if(row==null){
            row=wood?a.column():a.row();
            Art.Cover cover=new Art.Cover(a);
            LinearLayout info=a.column();
            if(wood){
                int inset=a.dp(9);
                row.setPadding(inset,a.dp(19),inset,a.dp(9));
                cover.setElevation(a.dp(5));
                a.add(row,cover,MATCH_PARENT,WRAP_CONTENT,0);
                a.add(row,info,MATCH_PARENT,WRAP_CONTENT,17);
            }else{
                row.setBackground(a.bg(a.SURFACE,15,a.LINE));
                row.setPadding(a.dp(10),a.dp(10),a.dp(10),a.dp(10));
                a.add(row,cover,new int[]{52,70,94}[a.coverSize],WRAP_CONTENT,0);
                info.setPadding(a.dp(13),0,0,0);
                a.add(row,info,0,WRAP_CONTENT,0);
            }
            TextView title=a.text("",wood?13:17,wood?CREAM:a.INK,HEAD);
            title.setMaxLines(wood?1:2);title.setEllipsize(TextUtils.TruncateAt.END);
            TextView by=a.caption("");by.setSingleLine();by.setEllipsize(TextUtils.TruncateAt.END);
            TextView progress=a.text("",13,wood?Color.WHITE:a.GREEN,HEAD);
            progress.setSingleLine();progress.setEllipsize(TextUtils.TruncateAt.END);
            TextView note=a.text("",13,a.MUTED,HEAD);note.setMaxLines(2);note.setEllipsize(TextUtils.TruncateAt.END);
            if(wood){title.setGravity(Gravity.CENTER);progress.setGravity(Gravity.CENTER);}
            a.add(info,title,MATCH_PARENT,WRAP_CONTENT,0);
            a.add(info,by,MATCH_PARENT,WRAP_CONTENT,3);
            a.add(info,progress,MATCH_PARENT,WRAP_CONTENT,3);
            a.add(info,note,MATCH_PARENT,WRAP_CONTENT,4);
        }
        Bitmap pic=a.images.get(t.id);
        if(pic==null){pic=a.bitmap(a.db.cover(t.id));if(pic!=null)a.images.put(t.id,pic);}
        ((Cover)row.getChildAt(0)).bind(t.name,pic);
        LinearLayout info=(LinearLayout)row.getChildAt(1);
        TextView title=(TextView)info.getChildAt(0),by=(TextView)info.getChildAt(1),
            progress=(TextView)info.getChildAt(2),note=(TextView)info.getChildAt(3);
        String missing=t.missingLabel(),amount=t.progress();
        if(amount.isEmpty())amount=t.label();
        title.setText(t.name);by.setText((t.author.isEmpty()?t.kind():t.author)+(t.printing().isEmpty()?"":" · "+t.printing()));
        by.setVisibility(wood?View.GONE:View.VISIBLE);
        if(wood){
            progress.setText((t.complete?"✓ ":!missing.isEmpty()?"• ":"")+amount);
            progress.setTextColor(!missing.isEmpty()?0xFFFFCE83:t.complete?0xFFADF4C2:Color.WHITE);
        }else{
            progress.setText(amount+" · "+Shelf.STATES[t.status]);
        }
        note.setText(t.complete?"Complete":missing);note.setTextColor(t.complete?a.GREEN:a.GAP_INK);
        note.setVisibility(wood||note.length()==0?View.GONE:View.VISIBLE);
        row.setContentDescription(t.description()+(missing.isEmpty()?"":" · "+missing));
        return row;
    }

    // Draw the full plank, including empty spaces in the last row, under the covers.
    static final class Bookcase extends GridView {
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        final MainActivity a;
        Bookcase(MainActivity a){
            super(a);this.a=a;setBackgroundColor(0xFF44271B);
            setClipToOutline(true);setBackground(a.bg(0xFF44271B,12,0));
        }
        void shade(Canvas c,float top,float bottom,int... colors){
            p.setAlpha(255);p.setShader(new LinearGradient(0,top,0,bottom,colors,null,Shader.TileMode.CLAMP));
            c.drawRect(0,top,getWidth(),bottom,p);p.setShader(null);
        }
        @Override protected void dispatchDraw(Canvas c){
            int columns=Math.max(1,getNumColumns());
            for(int i=0;i<getChildCount();i+=columns){
                View row=getChildAt(i);
                float y=row.getTop(),b=row.getBottom();
                float s=y+((ViewGroup)row).getChildAt(0).getBottom();
                float edge=s+a.dp(11);
                shade(c,y,s,0xFF200F0A,0xFF613523,0xFF78462E,0xFF603320,0xFF3B1B11);
                p.setColor(0x25FFCE91);
                for(int x=0;x<getWidth();x+=a.dp(76))c.drawLine(x,y,x,s,p);
                shade(c,s,edge,0xFFC48A53,0xFFF5C289,0xFFB27142,0xFF874823,0xFF4A2512);
                shade(c,edge,b,0xFF361A10,0xFF532A18,0xFF462113,0xFF32180F);
                for(int j=i;j<Math.min(i+columns,getChildCount());j++){
                    View cell=getChildAt(j);
                    float left=cell.getLeft()+cell.getPaddingLeft(),right=cell.getRight()-cell.getPaddingRight();
                    p.setColor(0x670F0603);
                    c.drawOval(left-a.dp(4),s-a.dp(3),right+a.dp(4),s+a.dp(3),p);
                    c.drawRoundRect(left+a.dp(3),y+cell.getPaddingTop()-a.dp(2),right+a.dp(5),s,a.dp(4),a.dp(4),p);
                    p.setColor(0xFFC6AE86);
                    c.drawRoundRect(left+a.dp(1),y+cell.getPaddingTop()-a.dp(2),right+a.dp(2),s,a.dp(4),a.dp(4),p);
                }
                p.setColor(0x62411F10);
                for(int j=0;j<4;j++){
                    float y0=s+a.dp(3+j*2);
                    for(int x=0;x<getWidth();x+=a.dp(3))
                        c.drawLine(x,y0+(float)Math.sin(x*.014+j)*a.dp(1),x+a.dp(3),
                            y0+(float)Math.sin((x+a.dp(3))*.014+j)*a.dp(1),p);
                }
            }
            super.dispatchDraw(c);
        }
    }

    LinearLayout page(String heading,long id,Title t){
        if(a.grid!=null){a.scrollPos=a.grid.getFirstVisiblePosition();a.grid=null;}
        a.reset();a.page=id;
        LinearLayout top=a.row();
        a.add(top,a.action(R.drawable.back,"Back to shelf",a::home),48,48,0);
        a.add(top,a.text(heading,24,a.INK,SERIF),0,WRAP_CONTENT,0);
        if(t!=null)a.add(top,a.button("Edit",true,0,()->a.edit(t,null)),WRAP_CONTENT,WRAP_CONTENT,0);
        a.add(a.body,top,MATCH_PARENT,62,0);
        LinearLayout box=a.column();box.setPadding(0,a.dp(8),0,a.dp(32));
        ScrollView scroll=new ScrollView(a);scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(box);a.add(a.body,scroll,MATCH_PARENT,0,0);
        return box;
    }
    void details(Title t,int start){
        LinearLayout box=page(t.numbered()?"Series":"Book",t.id,t);
        LinearLayout head=a.row(),intro=a.column();
        Cover cover=new Cover(a);cover.bind(t.name,a.bitmap(a.db.cover(t.id)));
        a.add(head,cover,102,144,0);a.gap(head,16);
        a.add(intro,a.text(t.name,23,a.INK,SERIF),MATCH_PARENT,WRAP_CONTENT,0);
        if(!t.author.isEmpty())a.add(intro,a.caption(t.author),MATCH_PARENT,WRAP_CONTENT,5);
        if(!t.printing().isEmpty())a.add(intro,a.caption(t.printing()),MATCH_PARENT,WRAP_CONTENT,4);
        a.add(intro,a.text(Shelf.STATES[t.status]+(t.complete?" · Complete":""),14,a.GREEN,HEAD),MATCH_PARENT,WRAP_CONTENT,9);
        a.add(head,intro,0,WRAP_CONTENT,0);
        a.add(box,head,MATCH_PARENT,WRAP_CONTENT,6);
        if(t.numbered()){
            LinearLayout panel=a.column();panel.setBackground(a.bg(a.SURFACE,16,a.LINE));
            panel.setPadding(a.dp(15),a.dp(14),a.dp(15),a.dp(15));
            String amount=t.progress().isEmpty()?t.count()+" owned":t.progress();
            a.add(panel,a.text(amount,22,a.GREEN,HEAD),MATCH_PARENT,WRAP_CONTENT,0);
            if(t.target()>0){
                Bar bar=new Bar(a);bar.set(t.towardsTotal(),t.target());a.add(panel,bar,MATCH_PARENT,8,10);
            }
            a.add(panel,a.caption(t.label()),MATCH_PARENT,WRAP_CONTENT,9);
            String missing=t.missingLabel();
            if(!missing.isEmpty())a.add(panel,a.text(missing,15,a.GAP_INK,HEAD),MATCH_PARENT,WRAP_CONTENT,5);
            a.add(box,panel,MATCH_PARENT,WRAP_CONTENT,18);
            String type=!t.manga()?"Parts":Shelf.paired(t.edition)?"Physical books":"Volumes";
            a.add(box,a.text(type,21,a.INK,SERIF),MATCH_PARENT,WRAP_CONTENT,19);
            a.add(box,a.caption("Grey numbers are missing. Tap a number to edit ownership."),MATCH_PARENT,WRAP_CONTENT,5);
            LinearLayout matrix=a.column();a.add(box,matrix,MATCH_PARENT,WRAP_CONTENT,6);
            numbers(matrix,t,start);
            if(t.target()==0)a.add(box,a.caption("Set the total in Edit to see the full series."),MATCH_PARENT,WRAP_CONTENT,9);
        }
        if(!t.publisher.isEmpty()){a.label(box,"Publisher");a.add(box,a.caption(t.publisher),MATCH_PARENT,WRAP_CONTENT,5);}
        if(!t.isbn.isEmpty()){a.label(box,"ISBN");a.add(box,a.caption(t.isbn),MATCH_PARENT,WRAP_CONTENT,5);}
        if(!t.synopsis.isEmpty()){
            a.label(box,"Description");TextView text=a.text(t.synopsis,16,a.INK,Typeface.DEFAULT);
            text.setLineSpacing(a.dp(4),1);a.add(box,text,MATCH_PARENT,WRAP_CONTENT,6);
        }
    }
    private void numbers(LinearLayout box,Title t,int offset){
        box.removeAllViews();
        BitSet owned=Shelf.parse(t.numbers());
        int lo=t.target()>0&&!owned.get(0)?1:owned.nextSetBit(0);
        int hi=Math.max(t.target(),owned.length()-1);
        int cols=Math.max(3,Math.min(8,(a.getResources().getConfiguration().screenWidthDp-40)/55)),size=cols*5;
        range=Math.max(0,Math.min(offset,hi-lo));
        final int current=range;
        int first=lo+range,last=Math.min(hi,first+size-1);
        for(int n=first;n<=last;n+=cols){
            LinearLayout row=a.row();
            for(int j=0;j<cols;j++){
                if(j>0)a.gap(row,6);
                int number=n+j;
                if(number>last){a.add(row,new Space(a),0,48,0);continue;}
                boolean have=owned.get(number);
                TextView cell=a.text(String.valueOf(number),number>=1000?12:15,have?a.ON_ACCENT:a.dark?0xFFB4BCB8:0xFF646969,HEAD);
                cell.setGravity(Gravity.CENTER);
                cell.setContentDescription("Number "+number+(have?", owned":", missing"));
                a.touch(cell,have?a.GREEN:a.dark?0xFF303A38:0xFFE5E7E6,10,0,()->{
                    BitSet changed=(BitSet)owned.clone();changed.flip(number);
                    String list=Shelf.compact(changed);
                    if(list.length()>2000){a.toast("Edit the number list to shorten it first.");return;}
                    a.edit(t,null);a.volumes.setText(list);a.volumes.requestFocus();
                    a.form.post(()->{
                        Rect rect=new Rect();a.volumes.getDrawingRect(rect);
                        a.form.offsetDescendantRectToMyCoords(a.volumes,rect);
                        a.form.scrollTo(0,Math.max(0,rect.top-a.dp(60)));
                    });
                });
                a.add(row,cell,0,48,0);
            }
            a.add(box,row,MATCH_PARENT,WRAP_CONTENT,6);
        }
        if(hi-lo+1>size){
            LinearLayout nav=a.row();
            TextView prev=a.button("Prev",false,0,()->numbers(box,t,current-size));
            TextView next=a.button("Next",false,0,()->numbers(box,t,current+size));
            prev.setEnabled(first>lo);next.setEnabled(last<hi);
            prev.setAlpha(first>lo?1:.4f);next.setAlpha(last<hi?1:.4f);
            TextView label=a.caption(first+"–"+last);label.setGravity(Gravity.CENTER);
            a.add(nav,prev,WRAP_CONTENT,WRAP_CONTENT,0);a.add(nav,label,0,WRAP_CONTENT,0);
            a.add(nav,next,WRAP_CONTENT,WRAP_CONTENT,0);a.add(box,nav,MATCH_PARENT,WRAP_CONTENT,10);
        }
    }
    void stats(){new Statistics(a.all).show(a,page("Statistics",-1,null));}
}

package app.booknest.shelf;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import android.text.*;
import java.util.List;
import java.io.*;
import java.util.UUID;

final class Art {
    static final int PAPER=0xFFFAF8F1,INK=0xFF19372E,GREEN=0xFF155842,PALE=0xFFE2EEE5,
      MUTED=0xFF586960,ORANGE=0xFFDE6C48,GOLD=0xFFF2B950,CREAM=0xFFFFF0CF;
    static final int GAP_INK=0xFF86400D,GAP_PAPER=0xFFFFE8C6;
    static final Typeface SERIF=Typeface.create("serif",Typeface.BOLD);
    static final Typeface HEAD=Typeface.create("sans-serif-medium",Typeface.NORMAL);

    static final class Welcome extends View {
        Welcome(Context context){super(context);}
        protected void onDraw(Canvas c) {
            float s=Math.min(getWidth()/320f,getHeight()/212f);
            c.translate((getWidth()-320*s)/2,0);c.scale(s,s);
            Paint p=new Paint(3);
            p.setColor(0xFFF8E9CC);c.drawCircle(159,108,97,p);
            p.setColor(0xFFE5DFCF);c.drawOval(22,183,300,202,p);
            star(c,p,56,70,12,GOLD);star(c,p,265,50,10,ORANGE);
            star(c,p,42,99,5,ORANGE);star(c,p,286,73,4,GREEN);
            // Three hardbacks with page edges and a ribbon.
            book(c,p,63,164,258,193,GREEN,true);book(c,p,53,136,237,164,GOLD,false);
            book(c,p,72,109,263,136,0xFFC9583B,true);
            path(c,p,ORANGE,"M92 150H108V177L100 171L92 177Z");
            int fur=0xFFF29853,dark=0xFFCC6336;
            // Curled tail resting over the spines.
            path(c,p,fur,"M138 93Q147 34 202 40Q248 43 244 94Q243 115 207 112L150 113Z");
            path(c,p,dark,"M192 40Q200 67 204 40M211 42Q216 65 222 46");
            p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeWidth(17);
            p.setColor(fur);Path tail=new Path();tail.moveTo(222,83);tail.cubicTo(289,80,224,153,269,154);
            c.drawPath(tail,p);p.setColor(CREAM);c.drawLine(260,152,269,154,p);
            p.setStyle(Paint.Style.FILL);
            path(c,p,fur,"M81 79L84 34Q85 30 89 33L111 49Q128 44 144 50L164 30Q169 27 169 34L173 80Q178 114 130 114Q76 114 81 79");
            path(c,p,0xFFE06B51,"M89 60L90 41L105 53ZM150 53L163 39L164 60Z");
            path(c,p,dark,"M119 48Q125 76 129 47M107 50Q113 67 115 48M134 48Q137 67 142 49");
            p.setColor(CREAM);c.drawOval(106,77,145,106,p);
            p.setColor(0xFFE57750);c.drawOval(90,83,104,89,p);c.drawOval(147,83,161,89,p);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2.6f);
            path(c,p,INK,"M95 75Q102 83 110 75M140 75Q148 83 155 75M118 89Q122 94 126 88Q130 94 134 89M126 85V88");
            path(c,p,INK,"M89 87L69 83M91 93L72 96M160 87L180 83M159 93L179 96");
            p.setStyle(Paint.Style.FILL);path(c,p,INK,"M121 82L131 82L126 87Z");
            p.setColor(CREAM);c.drawRoundRect(81,99,113,117,10,10,p);c.drawRoundRect(141,99,172,117,10,10,p);
            p.setColor(0xFFC86C40);p.setStrokeWidth(1.5f);
            for(int x:new int[]{91,98,152,159})c.drawLine(x,111,x,116,p);
            p.setColor(GREEN);p.setTypeface(HEAD);p.setTextSize(15);c.drawText("z",185,32,p);
            p.setTextSize(21);c.drawText("z",199,23,p);
        }
        private void book(Canvas c,Paint p,int l,int t,int r,int b,int color,boolean left){
            p.setColor(color);c.drawRoundRect(l,t,r,b,7,7,p);
            p.setColor(0xFFFFF5DD);c.drawRoundRect(left?l+7:l,t+4,left?r:r-7,b-4,5,5,p);
            p.setColor(0xFFE0CDA9);p.setStrokeWidth(1.4f);
            c.drawLine(l+18,t+10,r-20,t+10,p);c.drawLine(l+55,t+16,r-40,t+16,p);
        }
    }

    static void path(Canvas c,Paint p,int color,String data){
        p.setColor(color);
        // Absolute commands used in the fixed illustrations above.
        Path shape=new Path();
        String[] parts=data.replaceAll("([A-Z])"," $1 ").trim().split(" +");
        float x=0,y=0;
        for(int i=0;i<parts.length;){
            switch(parts[i++]){
                case "M":shape.moveTo(x=Float.parseFloat(parts[i++]),y=Float.parseFloat(parts[i++]));break;
                case "L":shape.lineTo(x=Float.parseFloat(parts[i++]),y=Float.parseFloat(parts[i++]));break;
                case "H":shape.lineTo(x=Float.parseFloat(parts[i++]),y);break;
                case "V":shape.lineTo(x,y=Float.parseFloat(parts[i++]));break;
                case "Q":shape.quadTo(Float.parseFloat(parts[i++]),Float.parseFloat(parts[i++]),
                    x=Float.parseFloat(parts[i++]),y=Float.parseFloat(parts[i++]));break;
                case "Z":shape.close();break;
                default:throw new IllegalArgumentException(data);
            }
        }
        c.drawPath(shape,p);
    }
    static void star(Canvas c,Paint p,float x,float y,float s,int color){
        c.save();c.translate(x,y);c.scale(s,s);
        Path shape=new Path();shape.moveTo(0,-1);shape.quadTo(.08f,-.08f,1,0);
        shape.quadTo(.08f,.08f,0,1);shape.quadTo(-.08f,.08f,-1,0);shape.quadTo(-.08f,-.08f,0,-1);
        p.setColor(color);c.drawPath(shape,p);c.restore();
    }

    static class Cover extends View {
        String title="";Bitmap bitmap;
        Cover(Context context){super(context);}
        void bind(String name,Bitmap data){title=name;bitmap=data;invalidate();}
        @Override protected void onMeasure(int w,int h){
            int width=MeasureSpec.getSize(w);
            setMeasuredDimension(width,resolveSize(Math.round(width*1.41f),h));
        }
        @Override protected void onDraw(Canvas c){drawCover(c,0,0,getWidth(),getHeight(),title,bitmap);}
    }

    static void drawCover(Canvas c,float x,float y,float w,float h,String title,Bitmap image){
        c.save();c.translate(x,y);c.scale(w/200,h/282);
        Path clip=new Path();clip.addRoundRect(0,0,200,282,9,9,Path.Direction.CW);c.clipPath(clip);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        if(image!=null){
            float scale=Math.max(200f/image.getWidth(),282f/image.getHeight());
            float dx=(200-scale*image.getWidth())/2,dy=(282-scale*image.getHeight())/2;
            c.drawBitmap(image,null,new RectF(dx,dy,200-dx,282-dy),p);
        }else{
            int[] colors={GREEN,0xFF9A4431,0xFF324B6B,0xFF753A55,0xFF345D66,0xFF5C4B72};
            int seed=title.hashCode()&0x7FFFFFFF;
            c.drawColor(colors[seed%colors.length]);
            if(seed%4<2){c.translate(200,0);c.scale(-1,1);}
            p.setColor(GOLD);c.drawCircle(125,190,39,p);
            path(c,p,0xFFE88B5C,"M0 220Q42 170 110 203Q178 236 200 180V282H0Z");
            path(c,p,0xFFFFE6B9,"M0 233Q70 252 144 208Q184 183 200 196V282H0Z");
            path(c,p,0xFF193B37,"M0 211Q32 218 85 242Q136 271 200 218V282H0Z");
            star(c,p,48,162,9,CREAM);star(c,p,65,146,4,CREAM);star(c,p,162,137,6,CREAM);
            if(seed%4<2){c.scale(-1,1);c.translate(-200,0);}
            TextPaint pen=new TextPaint(3);pen.setColor(CREAM);pen.setTypeface(SERIF);
            pen.setTextSize(title.length()<18?26:20);
            StaticLayout lines=StaticLayout.Builder.obtain(title,0,title.length(),pen,162)
                .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false).setMaxLines(4)
                .setEllipsize(TextUtils.TruncateAt.END).build();
            c.save();c.translate(19,77-lines.getHeight()/2f);lines.draw(c);c.restore();
        }
        p.setShader(new LinearGradient(0,0,15,0,new int[]{0x40000000,0x15FFFFFF,0x35000000,0x00000000},
                  new float[]{0,.38f,.58f,1},Shader.TileMode.CLAMP));
        c.drawRect(0,0,15,282,p);c.restore();
    }

    static StaticLayout block(String value,int size,int color,Typeface font){
        TextPaint p=new TextPaint(Paint.ANTI_ALIAS_FLAG);p.setTextSize(size);p.setColor(color);p.setTypeface(font);
        return StaticLayout.Builder.obtain(value,0,value.length(),p,300).setIncludePad(false).build();
    }
    static StaticLayout[] pdfLines(Shelf.Title t){
        StaticLayout title=block(t.name,16,INK,SERIF);
        StaticLayout author=block(t.author.isEmpty()?t.kind():t.author,12,MUTED,Typeface.DEFAULT);
        StaticLayout info=block(t.details(),12,GREEN,HEAD);
        String gaps=t.missingLabel();
        if(gaps.isEmpty())return new StaticLayout[]{title,author,info};
        return new StaticLayout[]{title,author,info,block(gaps,12,GAP_INK,HEAD)};
    }
    static Canvas page(Snapshot doc,int n,String stats,String date)throws IOException{
        Canvas c=doc.next();
        c.drawColor(PAPER);
        Paint p=new Paint(3);
        p.setColor(GREEN);p.setTypeface(SERIF);p.setTextSize(24);c.drawText("My collection",22,38,p);
        p.setTextSize(12);p.setTypeface(HEAD);c.drawText(stats,23,60,p);
        p.setColor(MUTED);p.setTextAlign(Paint.Align.RIGHT);c.drawText(date,398,60,p);
        c.drawText("Booknest   /   "+n,398,644,p);
        return c;
    }
    static File pdf(File dir,Shelf db,List<Shelf.Title> list) throws IOException {
        File[] cache=dir.listFiles();
        if(cache!=null)for(File f:cache)if(f.getName().startsWith("Booknest-")&&f.getName().endsWith(".pdf")
            &&f.lastModified()<System.currentTimeMillis()-86400000L) f.delete();
        File file=new File(dir,"Booknest-"+UUID.randomUUID()+".pdf");
        String date=Shelf.date(),stats=Shelf.stats(list);
        try(Snapshot doc=new Snapshot(file)){
            int number=1, y=77;
            Canvas canvas=page(doc,number,stats,date);
            Paint rule=new Paint();rule.setColor(0xFFD8DFD5);
            Paint badge=new Paint(Paint.ANTI_ALIAS_FLAG);badge.setColor(GAP_PAPER);
            for(Shelf.Title t:list){
                StaticLayout[] lines=pdfLines(t);
                int content=5*(lines.length-1);
                for(StaticLayout line:lines)content+=line.getHeight();
                int needed=Math.max(90,content+14);
                if(y>77 && y+needed>628){
                    canvas=page(doc,++number,stats,date);y=77;
                }
                byte[] cover=db.cover(t.id);
                drawCover(canvas,22,y+7,53,74,t.name,cover==null?null:BitmapFactory.decodeByteArray(cover,0,cover.length));
                int bottom=y+90;
                y+=(needed-content)/2;
                for(int part=0;part<lines.length;part++){
                    StaticLayout layout=lines[part];
                    boolean missing=part==3;
                    int first=0;
                    while(first<layout.getLineCount()){
                        int end=first;
                        while(end<layout.getLineCount()&&y+layout.getLineBottom(end)-layout.getLineTop(first)<=625)end++;
                        if(end!=first){
                            int height=layout.getLineTop(end)-layout.getLineTop(first);
                            if(missing){
                                float width=0;
                                for(int i=first;i<end;i++)width=Math.max(width,layout.getLineWidth(i));
                                canvas.drawRoundRect(85,y-2,95+width,y+height+2,4,4,badge);
                            }
                            canvas.save();canvas.clipRect(85,y,398,y+height);
                            canvas.translate(90,y-layout.getLineTop(first));layout.draw(canvas);canvas.restore();
                            y+=height;
                        }
                        if(end<layout.getLineCount()){
                            canvas=page(doc,++number,stats,date);
                            // A very long list can span pages. Identify the series on each one.
                            TextPaint pen=new TextPaint(Paint.ANTI_ALIAS_FLAG);
                            pen.setTextSize(12);pen.setTypeface(HEAD);pen.setColor(INK);
                            String suffix=missing&&end>0?" · Missing (continued)":" · Continued";
                            String name=TextUtils.ellipsize(t.name,pen,376-pen.measureText(suffix),TextUtils.TruncateAt.END).toString();
                            canvas.drawText(name+suffix,22,88,pen);y=100;bottom=100;
                        }
                        first=end;
                    }
                    y+=5;
                }
                y=Math.max(bottom,y+2);
                canvas.drawLine(22,y,398,y,rule);
            }
            doc.finish();
        }
        return file;
    }
}

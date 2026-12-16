package app.booknest.shelf;

import android.content.Context;
import android.graphics.*;
import android.net.Uri;
import com.googlecode.tesseract.android.*;
import java.util.*;
import java.io.*;

final class ShelfOcr {
    // Tesseract needs ordinary files. Only copy the bundled models once.
    static File models(Context context)throws IOException{
        File root=new File(context.getNoBackupFilesDir(),"ocr-v1");
        File data=new File(root,"tessdata");
        if(!data.isDirectory()&&!data.mkdirs())throw new IOException();
        for(String lang:new String[]{"eng","deu"}){
            String name=lang+".traineddata";
            File target=new File(data,name);
            if(target.length()>0)continue;
            File temp=new File(data,name+".tmp");
            try(InputStream in=context.getAssets().open("tessdata/"+name);OutputStream out=new FileOutputStream(temp)){
                byte[] buf=new byte[32768];
                int n;
                while((n=in.read(buf))!=-1)out.write(buf,0,n);
            }
            if(!temp.renameTo(target))throw new IOException();
        }
        return root;
    }

    static Rect original(Rect b,int degrees,int width,int height){
        if(degrees==90)return new Rect(b.top,height-b.right,b.bottom,height-b.left);
        if(degrees==-90)return new Rect(width-b.bottom,b.left,width-b.top,b.right);
        return new Rect(b);
    }

    static List<SpineReader.Suggestion> read(Context context,Uri uri,java.util.function.BooleanSupplier cancelled)throws IOException{
        if(cancelled.getAsBoolean())return Collections.emptyList();
        Bitmap image=Media.read(context.getContentResolver(),uri,2400);
        List<SpineReader.Line> lines=new ArrayList<>();
        try{
            TessBaseAPI api=new TessBaseAPI();
            try{
                if(!api.init(models(context).getAbsolutePath(),"eng+deu"))throw new IOException();
                int w=image.getWidth(),h=image.getHeight();
                for(int angle:new int[]{90,-90,0}){
                    if(cancelled.getAsBoolean())break;
                    Matrix rotation=new Matrix();rotation.setRotate(angle);
                    Bitmap view=angle==0?image:Bitmap.createBitmap(image,0,0,w,h,rotation,false);
                    try{
                        api.setPageSegMode(angle==0?TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT:TessBaseAPI.PageSegMode.PSM_AUTO);
                        api.setImage(view);
                        String text=api.getUTF8Text();
                        if(text==null||text.isEmpty())continue;
                        ResultIterator it=api.getResultIterator();
                        if(it==null)continue;
                        try{
                            it.begin();
                            int level=TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE;
                            do{
                                String s=it.getUTF8Text(level);
                                if(s==null||s.trim().isEmpty())continue;
                                Rect box=original(it.getBoundingRect(level),angle,w,h);
                                lines.add(new SpineReader.Line(s,it.confidence(level),box));
                            }while(it.next(level));
                        }finally{it.delete();}
                    }finally{
                        api.clear();
                        if(view!=image)view.recycle();
                    }
                }
            }finally{api.recycle();}
        }catch(LinkageError err){throw new IOException("OCR engine unavailable",err);}
        finally{image.recycle();}
        return SpineReader.suggest(lines);
    }
}

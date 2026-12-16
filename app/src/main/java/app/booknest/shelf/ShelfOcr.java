package app.booknest.shelf;

import android.content.Context;
import android.graphics.*;
import android.net.Uri;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.io.*;
import java.nio.file.Files;

final class ShelfOcr {
    static File models(Context context)throws IOException{
        File data=new File(context.getNoBackupFilesDir(),"spines-v1");
        if(!data.isDirectory()&&!data.mkdirs())throw new IOException();
        for(String name:new String[]{"detect.onnx","latin.onnx","alphabet.txt"}){
            File target=new File(data,name);
            if(target.length()>0)continue;
            File temp=new File(data,name+".tmp");
            try(InputStream in=context.getAssets().open("spines/"+name);OutputStream out=new FileOutputStream(temp)){
                byte[] buf=new byte[32768];
                int n;
                while((n=in.read(buf))!=-1)out.write(buf,0,n);
            }
            if(!temp.renameTo(target))throw new IOException();
        }
        return data;
    }

    static List<SpineReader.Suggestion> read(Context context,Uri uri,BooleanSupplier cancelled)throws Exception{
        if(cancelled.getAsBoolean())return Collections.emptyList();
        Bitmap image=Media.read(context.getContentResolver(),uri,2400);
        int w=image.getWidth(),h=image.getHeight();
        int[] pixels;
        try{
            if(w<32||h<32)throw new IOException();
            pixels=new int[w*h];
            image.getPixels(pixels,0,w,0,0,w,h);
        }finally{image.recycle();}
        if(cancelled.getAsBoolean())return Collections.emptyList();
        File dir=models(context);
        String[] alphabet=Files.readAllLines(new File(dir,"alphabet.txt").toPath()).toArray(new String[0]);
        try{
            SceneText reader=new SceneText(pixels,w,h,cancelled);
            List<SceneText.Hit> hits=reader.read(new File(dir,"detect.onnx").getPath(),
                new File(dir,"latin.onnx").getPath(),alphabet);
            List<SpineReader.Suggestion> rows=SpineReader.fromPhoto(hits,reader);
            for(SpineReader.Suggestion row:rows){
                if(row.source==null)continue;
                int[] strip=reader.preview(row.source);
                row.preview=Bitmap.createBitmap(strip,strip.length/48,48,Bitmap.Config.ARGB_8888);
                row.source=null;
            }
            return rows;
        }catch(LinkageError err){throw new IOException("OCR engine unavailable",err);}
    }
}

package app.booknest.shelf;

import android.content.ContentResolver;
import android.graphics.*;
import android.media.ExifInterface;
import android.net.Uri;
import com.google.zxing.*;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.oned.EAN13Reader;
import java.io.*;
import java.util.*;

final class Media {
    static Bitmap read(ContentResolver resolver,Uri uri,int max) throws IOException {
        int angle=0;
        try(InputStream in=resolver.openInputStream(uri)){
            int orientation=new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION,1);
            if(orientation==6)angle=90;
            else if(orientation==8)angle=270;
            else if(orientation==3)angle=180;
        }catch(IOException ignored){}
        BitmapFactory.Options opts=new BitmapFactory.Options();
        opts.inJustDecodeBounds=true;
        try(InputStream in=resolver.openInputStream(uri)){BitmapFactory.decodeStream(in,null,opts);}
        sample(opts,max);
        try(InputStream in=resolver.openInputStream(uri)){
            Bitmap image=BitmapFactory.decodeStream(in,null,opts);
            if(image==null)throw new IOException();
            if(angle==0)return image;
            Matrix m=new Matrix();m.postRotate(angle);
            return Bitmap.createBitmap(image,0,0,image.getWidth(),image.getHeight(),m,true);
        }
    }
    private static void sample(BitmapFactory.Options opts,int max) throws IOException {
        if(opts.outHeight<=0||opts.outWidth<=0)throw new IOException();
        opts.inJustDecodeBounds=false;
        opts.inSampleSize=1;
        while(Math.max(opts.outHeight,opts.outWidth)/opts.inSampleSize>max) opts.inSampleSize*=2;
    }
    static byte[] cover(Bitmap image) throws IOException {
        if(image==null||image.getWidth()<2||image.getHeight()<2) throw new IOException();
        float f=Math.min(1f,Math.min(420f/image.getWidth(),600f/image.getHeight()));
        Bitmap small=Bitmap.createScaledBitmap(image,Math.max(1,Math.round(image.getWidth()*f)),
            Math.max(1,Math.round(image.getHeight()*f)),true);
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        if(!small.compress(Bitmap.CompressFormat.JPEG,84,out))throw new IOException();
        return out.toByteArray();
    }
    static String barcode(Bitmap image) throws IOException {
        Map<DecodeHintType,Object> hints=Collections.singletonMap(DecodeHintType.TRY_HARDER,true);
        int w=image.getWidth(),h=image.getHeight();
        int[] pixels=new int[w*h];
        image.getPixels(pixels,0,w,0,0,w,h);
        for(int pass=0;pass<2;pass++){
            if(pass==1) {
                int[] rotated=new int[w*h];
                for(int y=0;y<h;y++)for(int x=0;x<w;x++)rotated[x*h+h-1-y]=pixels[y*w+x];
                pixels=rotated;int tmp=w;w=h;h=tmp;
            }
            BinaryBitmap data=new BinaryBitmap(new HybridBinarizer(new RGBLuminanceSource(w,h,pixels)));
            try{
                String value=new EAN13Reader().decode(data,hints).getText();
                if(valid(value))return value;
            }catch(ReaderException ignored){}
        }
        throw new IOException("No ISBN found");
    }
    static boolean valid(String isbn){
        if(!isbn.matches("97[89][0-9]{10}|[0-9]{9}[0-9X]"))return false;
        int sum=0;
        for(int i=0;i<isbn.length();i++){
            int digit=isbn.charAt(i)=='X'?10:isbn.charAt(i)-'0';
            sum+=digit*(isbn.length()==10?10-i:(i%2==0?1:3));
        }
        return sum%(isbn.length()==10?11:10)==0;
    }
    static byte[] remoteCover(byte[] raw) throws IOException {
        BitmapFactory.Options opts=new BitmapFactory.Options();
        opts.inJustDecodeBounds=true;
        BitmapFactory.decodeByteArray(raw,0,raw.length,opts);
        sample(opts,1200);
        return cover(BitmapFactory.decodeByteArray(raw,0,raw.length,opts));
    }
}

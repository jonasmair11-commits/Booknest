package app.booknest.shelf;

import android.graphics.*;
import java.util.ArrayList;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

// One JPEG per page. Stream each page directly to disk and reuse the pixel buffer.
// Drawing with Android's own fonts also preserves titles in non-Latin scripts.
final class Snapshot implements Closeable {
    private final RandomAccessFile file;
    private final ArrayList<Long> offsets=new ArrayList<>();
    private final Bitmap pixels=Bitmap.createBitmap(1260,1980,Bitmap.Config.ARGB_8888);
    private int pages;

    Snapshot(File dest)throws IOException{
        file=new RandomAccessFile(dest,"rw");
        file.setLength(0);
        write("%PDF-1.4\n%âãÏÓ\n");
        object(1);write("<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");
    }
    private void write(String str)throws IOException{file.write(str.getBytes(StandardCharsets.ISO_8859_1));}
    private void object(int id)throws IOException{
        while(offsets.size()<=id)offsets.add(0L);
        offsets.set(id,file.getFilePointer());
        write(id+" 0 obj\n");
    }
    Canvas next()throws IOException{
        if(pages>0)flushPage();
        pages++;
        Canvas c=new Canvas(pixels);c.scale(3,3);return c;
    }
    private void flushPage()throws IOException{
        ByteArrayOutputStream data=new ByteArrayOutputStream();
        if(!pixels.compress(Bitmap.CompressFormat.JPEG,92,data))throw new IOException();
        int id=3*pages;
        object(id);
        write("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 420 660] /Resources << /XObject << /Shelf "
            +(id+1)+" 0 R >> >> /Contents "+(id+2)+" 0 R >>\nendobj\n");
        object(id+1);
        write("<< /Type /XObject /Subtype /Image /Width 1260 /Height 1980 /ColorSpace /DeviceRGB "+
            "/BitsPerComponent 8 /Filter /DCTDecode /Length "+data.size()+" >>\nstream\n");
        file.write(data.toByteArray());write("\nendstream\nendobj\n");
        object(id+2);
        String draw="q\n420 0 0 660 0 0 cm\n/Shelf Do\nQ\n";
        write("<< /Length "+draw.length()+" >>\nstream\n"+draw+"endstream\nendobj\n");
    }
    void finish()throws IOException{
        if(pages==0)throw new IOException();
        flushPage();
        object(2);write("<< /Type /Pages /Count "+pages+" /Kids [");
        for(int i=1;i<=pages;i++)write((3*i)+" 0 R ");
        write("] >>\nendobj\n");
        long table=file.getFilePointer();
        write("xref\n0 "+offsets.size()+"\n0000000000 65535 f \n");
        for(int i=1;i<offsets.size();i++)write(String.format(Locale.US,"%010d 00000 n \n",offsets.get(i)));
        write("trailer\n<< /Size "+offsets.size()+" /Root 1 0 R >>\nstartxref\n"+table+"\n%%EOF\n");
    }
    public void close()throws IOException{pixels.recycle();file.close();}
}

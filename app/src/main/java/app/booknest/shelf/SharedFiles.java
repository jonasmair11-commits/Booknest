package app.booknest.shelf;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.regex.Pattern;

// Only the camera and the selected share target receive temporary grants.
public class SharedFiles extends ContentProvider {
    static final String CAMERA="scan.jpg";
    private static final DateTimeFormatter STAMP=DateTimeFormatter.ofPattern("uuuu-MM-dd - HH-mm",Locale.ROOT);
    // Keep previously shared PDFs readable until the usual cache cleanup.
    private static final Pattern PDF=Pattern.compile(
        "Booknest(?:-[a-zA-Z0-9-]+| - [0-9]{4}-[0-9]{2}-[0-9]{2} - [0-9]{2}-[0-9]{2}(?: \\([0-9]+\\))?)\\.pdf");
    static boolean isPdf(String name){return PDF.matcher(name).matches();}
    static String exportName(LocalDateTime time){return "Booknest - "+STAMP.format(time);}
    static File newPdf(File dir,LocalDateTime time)throws IOException{
        String base=exportName(time);
        // Reserve the path atomically so a second share cannot replace an earlier snapshot.
        for(int copy=1;;copy++){
            File file=new File(dir,base+(copy==1?"":" ("+copy+")")+".pdf");
            if(file.createNewFile())return file;
        }
    }
    static Uri uri(String name){
        return new Uri.Builder().scheme("content").authority("app.booknest.shelf.files").appendPath(name).build();
    }
    private File resolve(Uri uri){
        String name=uri.getLastPathSegment();
        if(name==null || !(name.equals(CAMERA)||isPdf(name)))
            throw new IllegalArgumentException();
        return new File(getContext().getCacheDir(),name);
    }
    public boolean onCreate(){return true;}
    public String getType(Uri uri){return CAMERA.equals(resolve(uri).getName())?"image/jpeg":"application/pdf";}
    public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException{
        File file=resolve(uri);
        if(!CAMERA.equals(file.getName()) && !"r".equals(mode))throw new SecurityException();
        return ParcelFileDescriptor.open(file,ParcelFileDescriptor.parseMode(mode));
    }
    public Cursor query(Uri uri,String[] keys,String where,String[] args,String order){
        File file=resolve(uri);
        if(keys==null) keys=new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE};
        MatrixCursor data=new MatrixCursor(keys);
        MatrixCursor.RowBuilder row=data.newRow();
        for(String key:keys){
            if(key.equals(OpenableColumns.SIZE))row.add(file.length());
            else if(key.equals(OpenableColumns.DISPLAY_NAME))row.add(file.getName());
            else row.add(null);
        }
        return data;
    }
    public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
    public int delete(Uri u,String s,String[] args){throw new UnsupportedOperationException();}
    public int update(Uri u,ContentValues v,String s,String[] args){throw new UnsupportedOperationException();}
}

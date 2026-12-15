package app.booknest.shelf;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import android.graphics.BitmapFactory;
import android.util.*;
import java.util.*;
import java.io.*;
import java.text.DateFormat;

final class Shelf extends SQLiteOpenHelper {
    static final String[] STATES = {"Unread","Reading","Finished"};

    static class Title {
        long id;
        String name="",author="",volumes="",isbn="",synopsis="";
        int status;
        boolean manga() { return !volumes.isEmpty(); }
        String kind() { return manga() ? "Manga" : "Book"; }
        String label() { return manga() ? "Vol. "+volumes : "Book"; }
        int count() { return manga() ? parse(volumes).cardinality() : 1; }
        String description() {
            return name+(author.isEmpty()?"":" — "+author)+" · "+label()+" · "+STATES[status];
        }
    }

    static BitSet parse(String text) {
        BitSet set=new BitSet();
        for(String part:text.replace('–','-').replace('—','-').split(",", -1)) {
            if(!part.trim().matches("[0-9]{1,5}(\\s*-\\s*[0-9]{1,5})?")) throw new IllegalArgumentException();
            String[] pair=part.trim().split("\\s*-\\s*");
            int lo=Integer.parseInt(pair[0]), hi=Integer.parseInt(pair[pair.length-1]);
            if(hi<lo) throw new IllegalArgumentException();
            set.set(lo,hi+1);
        }
        return set;
    }
    static String compact(BitSet set) {
        StringJoiner out=new StringJoiner(", ");
        for(int i=set.nextSetBit(0); i>=0;) {
            int end=set.nextClearBit(i)-1;
            out.add(i==end ? String.valueOf(i) : i+"–"+end);
            i=set.nextSetBit(end+1);
        }
        return out.toString();
    }
    static String stats(List<Title> titles) {
        long copies=0;
        for(Title t:titles) copies+=t.count();
        return titles.size()+(titles.size()==1?" title":" titles")+"  ·  "+copies+(copies==1?" copy":" copies");
    }
    static String date() {return DateFormat.getDateInstance(DateFormat.MEDIUM).format(new Date());}
    static String asText(List<Title> titles) {
        StringBuilder text=new StringBuilder("My collection · "+date()+"\n"+stats(titles)+"\n");
        for(Title t:titles) text.append("\n• ").append(t.description());
        return text.toString();
    }

    Shelf(Context c){super(c.getApplicationContext(),"shelf.db",null,2);}
    public void onCreate(SQLiteDatabase db){
        db.execSQL("CREATE TABLE titles(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT,author TEXT,volumes TEXT,isbn TEXT,status INTEGER,cover BLOB,synopsis TEXT NOT NULL DEFAULT '')");
    }
    public void onUpgrade(SQLiteDatabase db,int before,int after){
        if(before<2) db.execSQL("ALTER TABLE titles ADD COLUMN synopsis TEXT NOT NULL DEFAULT ''");
    }
    List<Title> all() {
        List<Title> titles=new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT id,name,author,volumes,isbn,status,synopsis FROM titles ORDER BY id DESC",null)){
            while(c.moveToNext()){
                Title t=new Title();
                t.id=c.getLong(0);t.name=c.getString(1);t.author=c.getString(2);
                t.volumes=c.getString(3);t.isbn=c.getString(4);t.status=c.getInt(5);t.synopsis=c.getString(6);
                titles.add(t);
            }
        }
        return titles;
    }
    byte[] cover(long id) {
        try(Cursor c=getReadableDatabase().rawQuery("SELECT cover FROM titles WHERE id=?",new String[]{Long.toString(id)})){
            return c.moveToFirst() ? c.getBlob(0) : null;
        }
    }
    void save(Title t,byte[] image){
        ContentValues values=new ContentValues();
        values.put("name",t.name);values.put("author",t.author);values.put("isbn",t.isbn);
        values.put("volumes",t.volumes);values.put("status",t.status);values.put("cover",image);
        values.put("synopsis",t.synopsis);
        SQLiteDatabase db=getWritableDatabase();
        if(t.id==0) t.id=db.insertOrThrow("titles",null,values);
        else if(db.update("titles",values,"id=?",new String[]{Long.toString(t.id)})!=1)
            throw new IllegalStateException();
    }
    void remove(long id){getWritableDatabase().delete("titles","id=?",new String[]{Long.toString(id)});}

    // Stream one record at a time so memory use doesn't depend on the number of covers.
    void backup(OutputStream stream) throws IOException {
        try(JsonWriter out=new JsonWriter(new OutputStreamWriter(stream,"UTF-8"))){
            out.beginObject().name("booknest").value(1).name("titles").beginArray();
            List<Title> titles=all();
            Collections.reverse(titles);
            for(Title t:titles){
                out.beginObject().name("title").value(t.name).name("author").value(t.author)
                   .name("volumes").value(t.volumes).name("isbn").value(t.isbn).name("status").value(t.status).name("description").value(t.synopsis);
                byte[] image=cover(t.id);
                if(image!=null) out.name("image").value(android.util.Base64.encodeToString(image,android.util.Base64.NO_WRAP));
                out.endObject();
            }
            out.endArray().endObject();
        }
    }
    int restore(InputStream stream) throws IOException {
        SQLiteDatabase db=getWritableDatabase();
        db.beginTransaction();
        try(JsonReader in=new JsonReader(new InputStreamReader(stream,"UTF-8"))){
            in.beginObject();
            if(!"booknest".equals(in.nextName())||in.nextInt()!=1||!"titles".equals(in.nextName()))throw new IOException();
            in.beginArray();
            db.delete("titles",null,null);
            int count=0;
            while(in.hasNext()){
                in.beginObject();
                Title t=new Title();byte[] image=null;
                while(in.hasNext()){
                    switch(in.nextName()){
                        case "title":t.name=in.nextString().trim();break;
                        case "author":t.author=in.nextString();break;
                        case "volumes":t.volumes=in.nextString();break;
                        case "status":t.status=in.nextInt();break;
                        case "isbn":t.isbn=in.nextString();break;
                        case "description":t.synopsis=in.nextString();break;
                        case "image":
                            image=android.util.Base64.decode(in.nextString(),android.util.Base64.DEFAULT);
                            BitmapFactory.Options opts=new BitmapFactory.Options();
                            opts.inJustDecodeBounds=true;
                            BitmapFactory.decodeByteArray(image,0,image.length,opts);
                            if(image.length>600000||opts.outHeight<1||opts.outHeight>900||opts.outWidth<1||opts.outWidth>900)
                                throw new IOException();
                            break;
                        default:in.skipValue();
                    }
                }
                in.endObject();
                if(t.name.isEmpty()||t.name.length()>160||t.author.length()>160||t.volumes.length()>2000||
                   t.isbn.length()>20||t.synopsis.length()>12000||t.status<0||t.status>=STATES.length) throw new IOException();
                if(t.manga()) t.volumes=compact(parse(t.volumes));
                save(t,image);count++;
            }
            in.endArray();in.endObject();
            if(in.peek()!=JsonToken.END_DOCUMENT || count==0) throw new IOException();
            db.setTransactionSuccessful();
            return count;
        } finally {db.endTransaction();}
    }
}

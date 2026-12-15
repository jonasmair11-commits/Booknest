package app.booknest.shelf;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.database.sqlite.SQLiteException;

// Disposable data in a separate database. A cache miss or eviction never removes a saved book.
final class LookupCache extends SQLiteOpenHelper {
    private static LookupCache shared;
    static synchronized LookupCache get(Context context) {
        if(shared==null)shared=new LookupCache(context.getApplicationContext());
        return shared;
    }
    LookupCache(Context context) {super(context,"catalog.db",null,1);}
    @Override public void onCreate(SQLiteDatabase db){
        db.execSQL("CREATE TABLE responses(url TEXT PRIMARY KEY, expires INTEGER, data BLOB)");
    }
    @Override public void onUpgrade(SQLiteDatabase db,int before,int after){
        db.execSQL("DROP TABLE responses");
        onCreate(db);
    }
    byte[] read(String url){
        try(Cursor row=getReadableDatabase().rawQuery(
                "SELECT data FROM responses WHERE url=? AND expires>?",
                new String[]{url,Long.toString(System.currentTimeMillis())})){
            return row.moveToFirst()?row.getBlob(0):null;
        }catch(SQLiteException ignored){return null;}
    }
    void put(String url,byte[] data,long lifetime){
        if(data.length>800000)return;
        long now=System.currentTimeMillis();
        ContentValues record=new ContentValues();
        record.put("url",url);record.put("expires",now+lifetime);record.put("data",data);
        try{
            SQLiteDatabase db=getWritableDatabase();
            db.insertWithOnConflict("responses",null,record,SQLiteDatabase.CONFLICT_REPLACE);
            db.delete("responses","expires<=?",new String[]{Long.toString(now)});
            db.execSQL("DELETE FROM responses WHERE rowid IN (SELECT rowid FROM responses ORDER BY rowid DESC LIMIT -1 OFFSET 180)");
            // Retain at most 18 MiB, even if a provider returns unusually large documents.
            try(Cursor c=db.rawQuery("SELECT rowid,length(data) FROM responses ORDER BY rowid DESC",null)){
                int size=0;
                while(c.moveToNext()){
                    size+=c.getInt(1);
                    if(size>18*1024*1024){
                        db.delete("responses","rowid<=?",new String[]{c.getString(0)});
                        break;
                    }
                }
            }
        }catch(SQLiteException ignored){/* A full cache must not prevent a lookup. */}
    }
    void clear(){getWritableDatabase().delete("responses",null,null);}
}

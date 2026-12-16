package app.booknest.shelf;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import android.graphics.BitmapFactory;
import android.util.*;
import java.util.*;
import java.io.*;
import java.text.DateFormat;
import java.time.YearMonth;

final class Shelf extends SQLiteOpenHelper {
    static final String[] STATES = {"Unread","Reading","Finished"};

    static final String BLACK="Black Edition", DOUBLE="2-in-1";
    private static final String DEATH_NOTE="(deathnote|デスノート|desunoto)(blackedition)?((vol|band|volume)?[0-9]+)?";
    static boolean deathNote(String name){
        return TitleMatch.normalize(name).replace(" ","").matches(DEATH_NOTE);
    }

    static boolean paired(String edition){return BLACK.equals(edition)||DOUBLE.equals(edition);}

    static BitSet physical(String numbers,String edition){
        BitSet set=parse(numbers);
        if(paired(edition)&&set.get(0))throw new IllegalArgumentException();
        if(BLACK.equals(edition)&&set.length()>7)throw new IllegalArgumentException();
        return set;
    }
    static int regularCount(BitSet set){return set.cardinality()-(set.get(0)?1:0);}
    static BitSet missingNumbers(BitSet owned,int total){
        BitSet gaps=new BitSet();
        if(total>0)gaps.set(1,total+1);
        else if(!owned.isEmpty())gaps.set(owned.nextSetBit(0),owned.length());
        gaps.andNot(owned);
        return gaps;
    }
    static String missing(BitSet owned){return compact(missingNumbers(owned,0));}
    static String missingLabel(BitSet owned,String edition){return missingLabel(owned,edition,0);}
    static String missingLabel(BitSet owned,String edition,int total){
        String gaps=compact(missingNumbers(owned,total));
        if(gaps.isEmpty())return "";
        if(!paired(edition))return "Missing "+gaps;
        return (gaps.matches("[0-9]+")?"Missing book ":"Missing books ")+gaps;
    }

    static String originals(BitSet books){
        BitSet originals=new BitSet();
        for(int i=books.nextSetBit(1);i>=0;i=books.nextSetBit(i+1))
            originals.set(2*i-1,2*i+1);
        return compact(originals);
    }

    static class Title {
        long id;
        String name="",author="",volumes="",parts="",isbn="",synopsis="",language="",edition="";
        int status;
        boolean complete;
        int total;
        String publisher="",added="",currency="";
        long paid=-1;
        int target(){return BLACK.equals(edition)?6:total;}
        // A volume zero is an extra, outside the 1..total run.
        int towardsTotal(){return numbered()?regularCount(parse(numbers())):0;}
        String progress(){
            if(!numbered()||target()==0)return "";
            BitSet set=parse(numbers());
            return regularCount(set)+"/"+target()+" owned"+(set.get(0)?" + vol. 0":"");
        }
        BitSet gaps(){return numbered()?missingNumbers(parse(numbers()),target()):new BitSet();}
        void checkTotal(){
            if(total<0||total>99999||total>0&&(!numbered()||parse(numbers()).length()-1>target()))
                throw new IllegalArgumentException("Invalid series total");
        }
        // A shelf scan compares many candidates against each saved title.
        private String cachedName,cachedKey;
        String nameKey(){
            if(!name.equals(cachedName)){
                cachedName=name;
                cachedKey=TitleMatch.normalize(name).replace(" ","");
                if(cachedKey.matches(DEATH_NOTE))cachedKey="deathnote";
            }
            return cachedKey;
        }
        boolean manga() { return !volumes.isEmpty(); }
        // Old shelves use an empty manga volume list to identify books.
        // Store book parts separately so filters and catalogue routing stay intact.
        String numbers(){return manga()?volumes:parts;}
        boolean numbered(){return !numbers().isEmpty();}
        String kind() { return manga() ? "Manga" : "Book"; }
        String printing(){
            return language+(edition.isEmpty()?"":(language.isEmpty()?"":" · ")+edition);
        }
        String label(){
            if(!manga()){
                if(parts.isEmpty())return "Book";
                int n=count();
                return n==1?"Part "+parts:n+" parts ("+parts+")";
            }
            if(!paired(edition))return "Vol. "+volumes;
            BitSet books=physical(volumes,edition);
            return (books.cardinality()==1?"Book ":"Books ")+volumes+" · Original vol. "+originals(books);
        }
        String missingLabel(){
            return numbered()?Shelf.missingLabel(parse(numbers()),edition,target()):"";
        }
        String details(){
            String amount=progress();
            return (printing().isEmpty()?"":printing()+" · ")+label()+(amount.isEmpty()?"":" · "+amount)+" · "+STATES[status]+(complete?" · Collection complete":"");
        }
        boolean duplicateOf(Title other){
            if(Catalog.equivalent(isbn,other.isbn))return true;
            return name.equalsIgnoreCase(other.name)&&manga()==other.manga()
                &&language.equalsIgnoreCase(other.language)&&edition.equals(other.edition);
        }
        boolean matches(String query){
            if(query.isEmpty())return true;
            String alias=language.equals("German")?"Deutsch":language.equals("English")?"Englisch":"";
            String haystack=(name+" "+author+" "+isbn+" "+printing()+" "+alias+" "+nameKey()).toLowerCase(Locale.ROOT);
            for(String token:query.split("\\s+"))if(!haystack.contains(token))return false;
            return true;
        }
        int count() { return numbered() ? parse(numbers()).cardinality() : 1; }
        String description() {
            return name+(author.isEmpty()?"":" — "+author)+" · "+details();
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
    // Keep the original collection in insertion order. Check each title once,
    // using the same physical numbers as the shelf and PDF badges.
    static List<Title> missingFirst(List<Title> titles){
        List<Title> ordered=new ArrayList<>(titles.size());
        List<Title> rest=new ArrayList<>();
        for(Title t:titles){
            if(t.missingLabel().isEmpty())rest.add(t);
            else ordered.add(t);
        }
        Comparator<Title> byName=(a,b)->a.name.compareToIgnoreCase(b.name);
        ordered.sort(byName);
        rest.sort(byName);
        ordered.addAll(rest);
        return ordered;
    }
    static String stats(List<Title> titles) {
        long copies=0;
        for(Title t:titles) copies+=t.count();
        return titles.size()+(titles.size()==1?" title":" titles")+"  ·  "+copies+(copies==1?" copy":" copies");
    }
    static String date() {return DateFormat.getDateInstance(DateFormat.MEDIUM).format(new Date());}
    static String asText(List<Title> titles) {
        StringBuilder text=new StringBuilder("My collection · "+date()+"\n"+stats(titles)+"\n");
        for(Title t:missingFirst(titles)){
            text.append("\n• ").append(t.description());
            String gaps=t.missingLabel();
            if(!gaps.isEmpty())text.append(" · ").append(gaps);
        }
        return text.toString();
    }

    Shelf(Context c){super(c.getApplicationContext(),"shelf.db",null,6);}
    private static final String[] SERIES_COLUMNS={"total INTEGER NOT NULL DEFAULT 0","publisher TEXT NOT NULL DEFAULT ''",
        "paid INTEGER NOT NULL DEFAULT -1","currency TEXT NOT NULL DEFAULT ''","added TEXT NOT NULL DEFAULT ''"};
    public void onCreate(SQLiteDatabase db){
        db.execSQL("CREATE TABLE titles(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT,author TEXT,volumes TEXT,isbn TEXT,status INTEGER,cover BLOB,synopsis TEXT NOT NULL DEFAULT '',language TEXT NOT NULL DEFAULT '',edition TEXT NOT NULL DEFAULT '',parts TEXT NOT NULL DEFAULT '',complete INTEGER NOT NULL DEFAULT 0,"+String.join(",",SERIES_COLUMNS)+")");
    }
    public void onUpgrade(SQLiteDatabase db,int before,int after){
        if(before<2) db.execSQL("ALTER TABLE titles ADD COLUMN synopsis TEXT NOT NULL DEFAULT ''");
        if(before<3){
            db.execSQL("ALTER TABLE titles ADD COLUMN language TEXT NOT NULL DEFAULT ''");
            db.execSQL("ALTER TABLE titles ADD COLUMN edition TEXT NOT NULL DEFAULT ''");
        }
        if(before<4)db.execSQL("ALTER TABLE titles ADD COLUMN parts TEXT NOT NULL DEFAULT ''");
        if(before<5)db.execSQL("ALTER TABLE titles ADD COLUMN complete INTEGER NOT NULL DEFAULT 0");
        if(before<6)for(String column:SERIES_COLUMNS)db.execSQL("ALTER TABLE titles ADD COLUMN "+column);
    }
    List<Title> all() {
        List<Title> titles=new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT id,name,author,volumes,isbn,status,synopsis,language,edition,parts,complete,total,publisher,paid,currency,added FROM titles ORDER BY id DESC",null)){
            while(c.moveToNext()){
                Title t=new Title();
                t.id=c.getLong(0);t.name=c.getString(1);t.author=c.getString(2);
                t.volumes=c.getString(3);t.isbn=c.getString(4);t.status=c.getInt(5);t.synopsis=c.getString(6);
                t.language=c.getString(7);t.edition=c.getString(8);t.parts=c.getString(9);t.complete=c.getInt(10)!=0;
                t.total=c.getInt(11);t.publisher=c.getString(12);t.paid=c.getLong(13);t.currency=c.getString(14);t.added=c.getString(15);
                if(t.complete&&BLACK.equals(t.edition)&&t.count()<6)t.complete=false;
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
    void save(Title t,byte[] image){write(t,image,false);}
    private void write(Title t,byte[] image,boolean restoring){
        t.checkTotal();
        ContentValues values=new ContentValues();
        values.put("name",t.name);values.put("author",t.author);values.put("isbn",t.isbn);
        values.put("volumes",t.volumes);values.put("parts",t.parts);values.put("status",t.status);values.put("cover",image);
        if(t.id==0)values.put("added",restoring?t.added:YearMonth.now().toString());
        values.put("total",t.total);values.put("publisher",t.publisher);
        values.put("paid",t.paid);values.put("currency",t.currency);
        values.put("complete",t.complete&&t.missingLabel().isEmpty());
        values.put("synopsis",t.synopsis);
        values.put("language",t.language);values.put("edition",t.edition);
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
                   .name("volumes").value(t.volumes).name("isbn").value(t.isbn).name("status").value(t.status).name("description").value(t.synopsis)
                   .name("language").value(t.language).name("edition").value(t.edition);
                if(t.total>0)out.name("total").value(t.total);
                if(!t.publisher.isEmpty())out.name("publisher").value(t.publisher);
                if(t.paid>=0)out.name("paid").value(t.paid).name("currency").value(t.currency);
                if(!t.added.isEmpty())out.name("added").value(t.added);
                if(t.complete)out.name("complete").value(true);
                if(!t.parts.isEmpty())out.name("parts").value(t.parts);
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
                        case "total":t.total=in.nextInt();break;
                        case "publisher":t.publisher=in.nextString().trim();break;
                        case "paid":t.paid=in.nextLong();break;
                        case "currency":t.currency=in.nextString();break;
                        case "added":t.added=in.nextString();break;
                        case "complete":t.complete=in.nextBoolean();break;
                        case "parts":t.parts=in.nextString();break;
                        case "status":t.status=in.nextInt();break;
                        case "isbn":t.isbn=in.nextString();break;
                        case "description":t.synopsis=in.nextString();break;
                        case "language":t.language=in.nextString().trim();break;
                        case "edition":t.edition=in.nextString();break;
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
                if(t.language.length()>40||t.language.contains("\n")||t.language.contains("\r"))throw new IOException();
                if(t.edition.length()>40||t.edition.contains("\n")||t.edition.contains("\r")||
                   (!t.manga()&&paired(t.edition)))throw new IOException();
                if(t.parts.length()>2000||(t.manga()&&!t.parts.isEmpty()))throw new IOException();
                if(t.manga())t.volumes=compact(physical(t.volumes,t.edition));
                else if(t.numbered())t.parts=compact(parse(t.parts));
                if(t.numbers().length()>2000)throw new IOException();
                if(t.publisher.length()>120||t.paid< -1||t.paid>99999999999L||
                   !(t.paid<0?t.currency.isEmpty():t.currency.matches("[A-Z]{3}"))||
                   !t.added.matches("([0-9]{4}-(0[1-9]|1[0-2]))?"))throw new IOException();
                try{write(t,image,true);}catch(IllegalArgumentException ex){throw new IOException(ex);}
                count++;
            }
            in.endArray();in.endObject();
            if(in.peek()!=JsonToken.END_DOCUMENT || count==0) throw new IOException();
            db.setTransactionSuccessful();
            return count;
        } finally {db.endTransaction();}
    }
}

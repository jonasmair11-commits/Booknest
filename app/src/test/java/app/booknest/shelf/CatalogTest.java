package app.booknest.shelf;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.*;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.BooleanSupplier;
import java.io.*;
import java.nio.charset.StandardCharsets;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={26,35},qualifiers="w393dp-h850dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class CatalogTest {
    Context context;
    LookupCache db;
    byte[] cover;
    final String hobbit="{title:'The Hobbit',key:'/works/OL27482W',author_name:['J.R.R. Tolkien'],isbn:['9780441172719'],"
        +"editions:{docs:[{key:'/books/OL18291983M',isbn:['0618968636','9780618968633'],cover_i:9261044,publisher:['Houghton Mifflin'],publish_date:['2012']}]}}";
    final String other="{title:'The Hobbit',key:'/works/OL219602W',author_name:['Charles Dixon'],"
        +"editions:{docs:[{isbn:['9780345445605'],cover_i:8406778,publisher:['Ballantine Books'],publish_date:['2001']}]}}";
    static byte[] bytes(String data){return data.replace((char)39,(char)34).getBytes(StandardCharsets.UTF_8);}
    @Before public void init()throws Exception{
        context=RuntimeEnvironment.getApplication();
        db=new LookupCache(context);db.clear();
        Bitmap bitmap=Bitmap.createBitmap(100,145,Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(Art.GREEN);cover=Media.cover(bitmap);
    }
    @After public void close(){db.close();}
    byte[] fixtures(String url,int max)throws IOException{
        if(url.startsWith("https://covers.openlibrary.org/b/id/"))return cover;
        if(url.contains("OL27482W.json"))return bytes("{description:{type:'/type/text',value:'A journey to the Lonely Mountain.'}}");
        if(url.contains("OL219602W.json"))return bytes("{description:'The illustrated adaptation.'}");
        throw new IOException("Unexpected request");
    }
    @Test public void metadataAndCacheSurviveReopening(){
        AtomicInteger calls=new AtomicInteger();
        Catalog catalog=new Catalog(db,"",(url,max)->{
            calls.incrementAndGet();
            if(url.contains("title=the+hobbit"))return bytes("{docs:["+hobbit+"]}");
            return fixtures(url,max);
        });
        Catalog.Results out=catalog.search("The Hobbit",false);
        assertTrue(out.certain());
        Catalog.Book result=catalog.complete(out.books.get(0));
        assertEquals("The Hobbit",result.title);assertEquals("J.R.R. Tolkien",result.author);
        assertEquals("9780618968633",result.isbn);
        assertEquals("Houghton Mifflin · 2012",result.detail);
        assertTrue(result.description.contains("Mountain"));assertNotNull(result.image);
        assertEquals(3,calls.get());
        db.close();db=new LookupCache(context);
        Catalog offline=new Catalog(db,"",(url,max)->{throw new AssertionError("Cache miss");});
        Catalog.Book again=offline.complete(offline.search(" THE  hóbbit! ",false).books.get(0));
        assertArrayEquals(result.image,again.image);
        assertEquals(result.description,again.description);
        db.put("old",cover,-100);assertNull(db.read("old"));
    }
    @Test public void fuzzySearchAndLowConfidence(){
        assertEquals(1,TitleMatch.distance("dune","dnue"));
        assertTrue(TitleMatch.score("Harri Pottr","Harry Potter and the Chamber of Secrets")>.60);
        assertTrue(TitleMatch.score("The Hobitt","The Hobbit")>.56);
        assertTrue(TitleMatch.score("Harry Pott","Harry Potter and the Chamber of Secrets")>.80);
        assertEquals(1,TitleMatch.score("風の谷","風の谷"),0);
        assertEquals(1,TitleMatch.score("L’Étranger","L'etranger"),0);
        Catalog catalog=new Catalog(db,"",(url,max)->{
            if(url.contains("q=title%3Ahob"))return bytes("{docs:[{title:'Other book'},"+hobbit+"]}");
            if(url.startsWith(Catalog.GOOGLE))throw new Catalog.HttpError(429);
            return bytes("{docs:[]}");
        });
        Catalog.Results out=catalog.search("the hobitt",false);
        assertFalse(out.certain());assertEquals(1,out.books.size());
        assertEquals("The Hobbit",out.books.get(0).title);
        assertTrue(out.limited);
    }
    @Test public void googleFallbackOnTimeoutAndNoMatch(){
        for(boolean timeout:new boolean[]{false,true}){
            db.clear();
            Catalog c=new Catalog(db,"test-key",(url,max)->{
                if(url.startsWith(Catalog.OPEN)){
                    if(timeout)throw new IOException();
                    return bytes("{docs:[]}");
                }
                if(url.startsWith(Catalog.GOOGLE)){
                    assertTrue(url.endsWith("&key=test-key"));
                    return bytes("{items:[{volumeInfo:{title:'Dune',authors:['Frank Herbert'],description:'<b>Arrakis</b>',"
                        +"industryIdentifiers:[{type:'ISBN_13',identifier:'9780441172719'}],"
                        +"imageLinks:{thumbnail:'http://books.google.com/books/content?id=dune'}}}]}");
                }
                assertEquals("https://books.google.com/books/content?id=dune",url);
                return cover;
            });
            Catalog.Results result=c.search("dune",false);assertTrue(result.certain());
            Catalog.Book b=c.complete(result.books.get(0));
            assertEquals("Arrakis",b.description);assertEquals("Frank Herbert",b.author);
            assertEquals("9780441172719",b.isbn);assertNotNull(b.image);
            assertEquals(0,android.database.DatabaseUtils.longForQuery(db.getReadableDatabase(),
                    "SELECT count(*) FROM responses WHERE instr(url,'test-key')>0",null));
        }
    }
    @Test public void incompleteGoogleResultsAndRateLimits(){
        AtomicInteger googleCalls=new AtomicInteger();
        Catalog c=new Catalog(db,"userkey",(url,max)->{
            if(url.startsWith(Catalog.OPEN))return bytes("{docs:[]}");
            if(url.contains("books.google.com/"))return cover;
            googleCalls.incrementAndGet();
            if(url.startsWith(Catalog.GOOGLE))
                return bytes("{items:[{id:'dune01',volumeInfo:{title:'Dune',authors:['Frank Herbert']}}]}");
            assertEquals(Catalog.VOLUMES+"/dune01?key=userkey",url);
            return bytes("{id:'dune01',volumeInfo:{title:'Dune',description:'Desert planet',imageLinks:{thumbnail:'https://books.google.com/books/dune'},industryIdentifiers:[{type:'ISBN_13',identifier:'9780441172719'}]}}");
        });
        for(int i=0;i<2;i++){
            Catalog.Book result=c.complete(c.search("Dune",false).books.get(0));
            assertEquals("Desert planet",result.description);assertNotNull(result.image);
            assertEquals("9780441172719",result.isbn);
        }
        assertEquals(2,googleCalls.get());
        Catalog limited=new Catalog(db,"",(url,max)->{
            if(url.startsWith(Catalog.OPEN))return bytes("{docs:[]}");
            googleCalls.incrementAndGet();throw new Catalog.HttpError(429);
        });
        assertTrue(limited.search("Sapiens",false).limited);
        assertTrue(limited.search("another title",false).limited);
        assertEquals(3,googleCalls.get());
    }
    @Test public void supplementalDetailsRequireEditionMatch(){
        Catalog c=new Catalog(db,"",(url,max)->{
            if(url.startsWith(Catalog.GOOGLE))return bytes("{items:[{volumeInfo:{title:'Dune',description:'Wrong edition',industryIdentifiers:[{type:'ISBN_13',identifier:'9780441172719'}]}},"
                +"{volumeInfo:{title:'The Hobbit',description:'Right edition',industryIdentifiers:[{type:'ISBN_10',identifier:'0618968636'}]}}]}");
            if(url.contains("search.json"))return bytes("{docs:["+hobbit+"]}");
            if(url.contains("covers."))return cover;
            throw new IOException();
        });
        Catalog.Book b=c.complete(c.search("9780618968633",true).books.get(0));
        assertEquals("Right edition",b.description);
        assertEquals("9780618968633",b.isbn);
    }
    @Test public void upgradeThenBackup()throws Exception{
        context.deleteDatabase("shelf.db");
        try(SQLiteDatabase old=context.openOrCreateDatabase("shelf.db",0,null)){
            old.execSQL("CREATE TABLE titles(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT,author TEXT,volumes TEXT,isbn TEXT,status INTEGER,cover BLOB)");
            old.execSQL("INSERT INTO titles(name,author,volumes,isbn,status,cover) VALUES('Frieren','Kanehito Yamada','1–4, 6','',1,?)",new Object[]{cover});
            old.setVersion(1);
        }
        try(Shelf shelf=new Shelf(context)){
            Shelf.Title title=shelf.all().get(0);
            assertEquals("",title.synopsis);assertEquals(5,title.count());assertEquals(1,title.status);
            assertArrayEquals(cover,shelf.cover(title.id));
            title.synopsis="Saved synopsis";shelf.save(title,cover);
            ByteArrayOutputStream out=new ByteArrayOutputStream();shelf.backup(out);
            shelf.restore(new ByteArrayInputStream(out.toByteArray()));
            assertEquals(title.synopsis,shelf.all().get(0).synopsis);
            assertFalse(Shelf.asText(shelf.all()).contains("Saved synopsis"));
            shelf.restore(new ByteArrayInputStream(bytes("{'booknest':1,'titles':[{'title':'Legacy','author':'A','volumes':'','isbn':'','status':0}]}")));
            assertEquals("",shelf.all().get(0).synopsis);
        }
    }
    static void idle(long ms){Shadows.shadowOf(Looper.getMainLooper()).idleFor(ms,TimeUnit.MILLISECONDS);}
    static void until(BooleanSupplier done)throws Exception{
        for(int i=0;i<200&&!done.getAsBoolean();i++){Thread.sleep(10);idle(10);}
        assertTrue(done.getAsBoolean());
    }
    static TextView find(View v,String label){
        if(v instanceof TextView&&label.contentEquals(((TextView)v).getText()))return (TextView)v;
        if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++){
                TextView match=find(group.getChildAt(i),label);
                if(match!=null)return match;
            }
        }
        return null;
    }
    @Test public void multipleMatchesAndEditorPersistence()throws Exception{
        ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a=controller.get();
        AtomicInteger calls=new AtomicInteger();
        a.catalog=new Catalog(db,"",(url,max)->{
            if(url.contains("search.json")){
                calls.incrementAndGet();
                return bytes("{docs:["+hobbit+","+other+"]}");
            }
            return fixtures(url,max);
        });
        a.filter=2;a.newTitle();a.name.setText("The Hob");idle(300);a.name.setText("The Hobbit");idle(500);
        assertEquals(0,calls.get());idle(300);
        until(()->find(a.root,"Charles Dixon")!=null);
        assertEquals("",MainActivity.value(a.author));assertEquals(1,calls.get());
        ShelfTest screen=new ShelfTest();screen.a=a;screen.snap("choices");
        View row=(View)find(a.root,"Charles Dixon").getParent().getParent();row.performClick();
        until(()->!a.lookupPanel.selecting);
        assertEquals("Charles Dixon",MainActivity.value(a.author));
        assertEquals("9780345445605",a.code());assertNotNull(a.image);
        assertEquals("The illustrated adaptation.",MainActivity.value(a.synopsis));
        a.save();assertEquals("The illustrated adaptation.",a.db.all().get(0).synopsis);
        a.edit(a.db.all().get(0),null);idle(2000);assertEquals(1,calls.get());
        assertEquals("The illustrated adaptation.",MainActivity.value(a.synopsis));
        controller.pause().stop().destroy();
    }
    @Test public void staleResponseAndExactAutofill()throws Exception{
        ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a=controller.get();
        CountDownLatch sent=new CountDownLatch(1),release=new CountDownLatch(1);
        a.catalog=new Catalog(db,"",(url,max)->{
            if(url.contains("title=wrong")){
                sent.countDown();
                try{release.await(3,TimeUnit.SECONDS);}catch(InterruptedException ignored){}
                return bytes("{docs:["+other+"]}");
            }
            if(url.contains("title=the+hobbit"))return bytes("{docs:["+hobbit+"]}");
            return fixtures(url,max);
        });
        a.filter=2;a.newTitle();a.name.setText("Wrong");idle(800);assertTrue(sent.await(3,TimeUnit.SECONDS));
        a.name.setText("the hobbit");release.countDown();idle(800);
        until(()->a.code().equals("9780618968633"));
        assertEquals("The Hobbit",MainActivity.value(a.name));assertNotNull(a.image);
        assertEquals("J.R.R. Tolkien",MainActivity.value(a.author));
        assertTrue(MainActivity.value(a.synopsis).contains("Mountain"));
        a.author.setText("My correction");a.name.setText("Another");
        assertEquals("",a.code());assertNull(a.image);
        assertEquals("My correction",MainActivity.value(a.author));
        controller.pause().stop().destroy();
    }
}

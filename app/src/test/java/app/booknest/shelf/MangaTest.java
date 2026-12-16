package app.booknest.shelf;

import android.graphics.Bitmap;
import android.widget.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.io.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import static org.junit.Assert.*;
import static app.booknest.shelf.CatalogTest.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={26,35},qualifiers="w393dp-h850dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class MangaTest {
    static final String QUERY="eminence in the shadows";
    static final String TITLE="The Eminence in Shadow";
    static final String ID="77bee52c-d2d6-44ad-a33a-1734c1fe696a";
    static final String COVER="6079dd31-838b-4d61-87c4-121f3ad19158.jpg";
    static final String SERIES="{id:'"+ID+"',type:'manga',attributes:{title:{'ja-ro':'Kage no Jitsuryokusha ni Naritakute!'},"
        +"altTitles:[{en:'The Eminence in Shadow'},{ja:'陰の実力者になりたくて！'}],year:2018,description:{en:'Story of Shadow.'}},"
        +"relationships:[{type:'author',attributes:{name:'Sakano Anri'}},{type:'author',attributes:{name:'Aizawa Daisuke'}},"
        +"{type:'cover_art',attributes:{fileName:'"+COVER+"'}}]}";
    static final String SPIN=SERIES.replace(ID,"91d928a1-7237-4d03-abc3-4b1440cc7d55")
            .replace(TITLE,TITLE+": Master of Garden").replace("Naritakute!","Naritakute! Master of Garden")
            .replace("たくて！","たくて！ Master of Garden");
    static final String OTHER="{id:'adaa939c-c164-4aec-9b10-5cbccfae681d',type:'manga',attributes:{title:{en:'Queen in the Shadows'}}}";
    static final String DATA="{result:'ok',data:["+OTHER+","+SPIN+","+SERIES+"]}";
    LookupCache db;
    byte[] cover;
    @Before public void setup()throws Exception{
        db=new LookupCache(RuntimeEnvironment.getApplication());db.clear();
        cover=Media.cover(Bitmap.createBitmap(100,145,Bitmap.Config.ARGB_8888));
    }
    @After public void close(){db.close();}
    @Test public void ranksSeriesBeforeSpinOffsAndCachesIt(){
        AtomicInteger calls=new AtomicInteger();
        Catalog catalog=new Catalog(db,"never-forward-this",(url,max)->{
            calls.incrementAndGet();
            if(url.startsWith(Manga.API)){
                assertEquals(Manga.url(QUERY),url);
                return bytes(DATA);
            }
            assertEquals(Manga.COVERS+ID+"/"+COVER+".256.jpg",url);
            return cover;
        });
        for(int i=0;i<2;i++){
            Catalog.Results results=catalog.searchManga(QUERY);
            assertFalse(results.certain());assertEquals(2,results.books.size());
            Catalog.Book first=catalog.complete(results.books.get(0));
            assertEquals(TITLE,first.title);assertEquals("MangaDex",first.source());
            assertEquals("Sakano Anri, Aizawa Daisuke",first.author);
            assertEquals("Story of Shadow.",first.description);
            assertTrue(first.alternate.startsWith("Kage no"));
            assertNotNull(first.image);assertEquals("",first.isbn);assertFalse(first.missing());
        }
        assertEquals(2,calls.get());
    }
    @Test public void exactSeriesBeyondFirstPageOfSuggestionsIsRankedFirst()throws Exception{
        StringBuilder data=new StringBuilder("{result:'ok',data:[");
        for(int i=1;i<=17;i++){
            data.append("{id:'00000000-0000-0000-0000-")
                .append(String.format(java.util.Locale.ROOT,"%012d",i))
                .append("',type:'manga',attributes:{title:{en:'Monster Story ").append(i).append("'}}},");
        }
        data.append("{id:'d9e30523-9d65-469e-92a2-302995770950',type:'manga',")
            .append("attributes:{title:{'ja-ro':'Monster'},year:1994},")
            .append("relationships:[{type:'author',attributes:{name:'Urasawa Naoki'}}]}]}");
        Catalog catalog=new Catalog(db,"",(url,max)->{
            assertTrue(url.contains("&limit=50&"));
            return bytes(data.toString());
        });
        Catalog.Results out=catalog.searchManga("MONSTER");
        assertEquals(18,out.books.size());
        assertEquals("Monster",out.books.get(0).title);
        assertEquals("Urasawa Naoki",out.books.get(0).author);
        assertTrue(PhotoLookup.clear(out,true));
        ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a=controller.get();
        try{
            a.catalog=catalog;a.newTitle();a.lookupPanel.reviewMatches(out);
            assertNotNull(find(a.root,"Urasawa Naoki"));
            find(a.root,"Show more · 3 of 18").performClick();
            assertNotNull(find(a.root,out.books.get(10).title));
            find(a.root,"Show all 18 matches").performClick();
            assertNotNull(find(a.root,out.books.get(17).title));
        }finally{controller.pause().stop().destroy();}
    }
    @Test public void aliasesAndIncompleteInput(){
        Catalog catalog=new Catalog(db,"",(url,max)->bytes(DATA));
        for(String q:new String[]{"the eminence in shadow","eminence","Kage no Jitsuryokusha ni Naritakute!",
                "陰の実力者になりたくて！","eminence in shadows","The Eminence in Shadow Vol. 4"}){
            Catalog.Results out=catalog.searchManga(q);
            assertEquals(q,"mangadex:"+ID,out.books.get(0).work);
        }
        assertTrue(Manga.similarity("spy x family","SPY×FAMILY")>.9);
    }
    @Test public void retriesWithShortPrefixAndFiltersUnrelatedHits(){
        String one="{id:'a1c7c817-4e59-43b7-9365-09675a149a6f',type:'manga',attributes:{title:{en:'One Piece'}}}";
        Catalog catalog=new Catalog(db,"",(url,max)->{
            if(url.equals(Manga.url("one p"))||url.equals(Manga.url("one")))
                return bytes("{result:'ok',data:["+OTHER+","+one+"]}");
            return bytes("{result:'ok',data:[]}");
        });
        for(String q:new String[]{"one peice","onepiece"}){
            Catalog.Results out=catalog.searchManga(q);
            assertFalse(out.certain());assertEquals("One Piece",out.books.get(0).title);
        }
    }
    @Test public void unavailableMangaSourceDoesNotDisablePrintLookup(){
        AtomicInteger mangaCalls=new AtomicInteger();
        Catalog catalog=new Catalog(db,"",(url,max)->{
            if(url.startsWith(Manga.API)){mangaCalls.incrementAndGet();throw new Catalog.HttpError(429);}
            assertTrue(url.startsWith(Catalog.OPEN));
            return bytes("{docs:[{title:'The Eminence in Shadow, Vol. 2 (manga)'},{title:'Queen in the Shadows'}]}");
        });
        Catalog.Results out=catalog.searchManga(QUERY);
        assertEquals(1,out.books.size());assertEquals("Open Library",out.books.get(0).source());
        catalog.search("9780441172719",true);catalog.search("the eminence in shadow",false);
        assertEquals(1,mangaCalls.get());
    }
    @Test public void editorAndShelfSearch(){
        ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a=controller.get();
        try{
            a.catalog=new Catalog(db,"",(url,max)->url.startsWith(Manga.COVERS)?cover:bytes(DATA));
            Shelf.Title seed=new Shelf.Title();seed.name="Dune";a.db.save(seed,null);a.home();
            a.query.setText(QUERY);
            a.online.performClick();assertTrue(a.manga);assertEquals(QUERY,MainActivity.value(a.name));
            a.volumes.setText("1-4, 7");a.isbn.setText("9781975325206");
            until(()->find(a.root,TITLE)!=null);
            ((LinearLayout)find(a.root,TITLE).getParent().getParent()).performClick();
            until(()->!a.lookupPanel.selecting);
            assertEquals("9781975325206",a.code());a.save();
            Shelf.Title stored=a.db.all().get(0);
            assertEquals(TITLE,stored.name);assertEquals(5,stored.count());assertEquals("Story of Shadow.",stored.synopsis);
            assertNotNull(a.db.cover(stored.id));
        }catch(Exception ex){throw new AssertionError(ex);}
        finally{controller.pause().stop().destroy();}
    }
}

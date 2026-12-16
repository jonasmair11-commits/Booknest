package app.booknest.shelf;

import android.content.DialogInterface;
import android.widget.Switch;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;
import static app.booknest.shelf.CatalogTest.*;
import static app.booknest.shelf.SpineReader.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={26,35},qualifiers="w393dp-h850dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class PhotoLookupTest {
    final CatalogTest fixtures=new CatalogTest();
    final AtomicInteger calls=new AtomicInteger();
    ActivityController<MainActivity> controller;
    MainActivity a;
    @Before public void setup()throws Exception{
        fixtures.init();
        controller=Robolectric.buildActivity(MainActivity.class).setup();
        a=controller.get();
        a.catalog=new Catalog(fixtures.db,"",(url,max)->{
            calls.incrementAndGet();
            if(url.startsWith(Manga.API))return bytes(MangaTest.DATA);
            if(url.startsWith(Manga.COVERS))return fixtures.cover;
            if(url.contains("title=the+hobbit&"))return bytes("{docs:["+fixtures.hobbit+"]}");
            if(url.contains("title=tolkien&"))return bytes("{docs:[{title:'Tolkien',author_name:['John Garth']}]}");
            if(url.contains("search.json"))return bytes("{docs:[]}");
            if(url.startsWith(Catalog.GOOGLE))return bytes("{totalItems:0}");
            return fixtures.fixtures(url,max);
        });
    }
    @After public void close(){
        controller.pause().stop().destroy();
        fixtures.close();
    }
    Suggestion read(String name){
        return suggest(Collections.singletonList(new ScanTest().spine(name,0,99))).get(0);
    }
    void scan(Suggestion... rows)throws Exception{
        a.scan=new ScanReview();a.scan.finishPhoto(a,Arrays.asList(rows));
        until(()->find(a.root,"Review scan")!=null);
    }

    @Test public void looksUpWithoutTapAndCachesBeforeSave()throws Exception{
        Suggestion title=read("THE HOBBIT"),credit=read("J. R. R. Tolkien"),noise=read("Zangquorr");
        scan(title,credit,noise);
        assertEquals("The Hobbit",title.title.name);
        assertEquals("J.R.R. Tolkien",title.title.author);
        assertEquals("9780618968633",title.title.isbn);
        assertTrue(title.title.synopsis.contains("Lonely Mountain"));
        assertNotNull(title.cover);assertTrue(title.checked);
        assertFalse(credit.checked);assertTrue(credit.lookupNote.startsWith("Possible author"));
        assertFalse(noise.checked);assertTrue(noise.unconfirmed);
        assertNotNull(find(a.root,"Needs review"));assertTrue(a.db.all().isEmpty());
        ShelfTest screen=new ShelfTest();screen.a=a;screen.snap("auto");
        int before=calls.get();
        scan(read("The Hobbit"));
        assertEquals(before,calls.get());
        a.scan.save(a);assertEquals(1,a.db.all().size());
        scan(read("The Hobbit"));assertEquals(before,calls.get());
        assertFalse(a.scan.rows.get(0).checked);
    }

    @Test public void repeatedMangaKeepsCountAndChecksAuthorInReverseOrder()throws Exception{
        ScanTest spines=new ScanTest();
        Suggestion series=suggest(Arrays.asList(spines.spine(MangaTest.TITLE,0,98),
            spines.spine(MangaTest.TITLE,1,99))).get(0);
        Suggestion author=read("Daisuke Aizawa");
        scan(author,series);
        assertEquals(2,calls.get());
        assertTrue(author.lookupNote.startsWith("Possible author"));assertFalse(author.checked);
        assertEquals("1–2",series.title.volumes);assertTrue(series.estimated);
        assertFalse(series.checked);assertEquals("Story of Shadow.",series.title.synopsis);
        assertNotNull(series.cover);assertEquals("MangaDex",series.lookupNote);
        assertSame(series,a.scan.rows.get(0));
    }

    @Test public void singleUnnumberedMangaCanBeIdentifiedWithoutInventingVolumeOne()throws Exception{
        Suggestion series=read(MangaTest.TITLE);
        scan(series);
        assertTrue(series.needsVolumes);assertFalse(series.checked);
        a.scan.edit(a,0);
        assertEquals("",MainActivity.value(a.volumes));assertTrue(a.manga);
        assertEquals("Story of Shadow.",MainActivity.value(a.synopsis));
        assertTrue(MainActivity.value(a.author).contains("Aizawa"));
    }

    @Test public void weakPrintedBookDoesNotHideASeries()throws Exception{
        a.catalog=new Catalog(fixtures.db,"",(url,max)->{
            if(url.startsWith(Manga.API))return bytes(MangaTest.DATA);
            if(url.startsWith(Manga.COVERS))return fixtures.cover;
            if(url.startsWith(Catalog.GOOGLE))return bytes("{totalItems:0}");
            return bytes("{docs:[{title:'Guide to The Eminence in Shadow'}]}");
        });
        Suggestion series=read(MangaTest.TITLE);
        scan(series);
        assertEquals("MangaDex",series.lookupNote);
        assertTrue(series.needsVolumes);assertFalse(series.checked);
    }

    @Test public void googleFallbackForAnOrdinaryBook()throws Exception{
        a.catalog=new Catalog(fixtures.db,"",(url,max)->{
            if(url.startsWith(Catalog.GOOGLE))return bytes("{items:[{volumeInfo:{title:'Dune',authors:['Frank Herbert'],"
                +"description:'Arrakis',industryIdentifiers:[{type:'ISBN_13',identifier:'9780441172719'}]}}]}");
            return bytes("{docs:[]}");
        });
        Suggestion title=read("DUNE");
        scan(title);
        assertEquals("Google Books",title.lookupNote);
        assertEquals("Frank Herbert",title.title.author);
        assertEquals("9780441172719",title.title.isbn);
        assertTrue(title.checked);
    }

    @Test public void competingEditionsNeedChoiceAndFailuresStayUnselected()throws Exception{
        a.catalog=new Catalog(fixtures.db,"",(url,max)->{
            if(url.contains("title=the+hobbit&"))return bytes("{docs:["+fixtures.hobbit+","+fixtures.other+"]}");
            throw new IOException("offline");
        });
        Suggestion title=read("The Hobbit"),unknown=read("Baffling");
        scan(unknown,title);
        assertFalse(title.checked);assertEquals(2,title.alternatives.books.size());
        assertFalse(unknown.checked);assertTrue(unknown.lookupNote.contains("unavailable"));
        a.scan.edit(a,0);
        assertNotNull(find(a.root,"Choose a match"));
        assertEquals("",MainActivity.value(a.author));
    }

    @Test public void disablingScanLookupAndPastingDoNotSendTitles()throws Exception{
        a.scanShelf();
        android.app.AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();
        Switch option=(Switch)find(dialog.getWindow().getDecorView(),"Look up scan results online");
        assertTrue(option.isChecked());option.setChecked(false);
        dialog.getButton(DialogInterface.BUTTON_NEUTRAL).performClick();idle(10);
        assertFalse(a.photoLookup());scan(read("The Hobbit"));
        assertEquals(0,calls.get());
        a.getPreferences(0).edit().putBoolean("photoLookup",true).apply();
        a.scan=new ScanReview();a.scan.pasted=true;a.scan.finishPhoto(a,parseList("The Hobbit"));
        assertEquals(0,calls.get());
    }

    @Test public void authorSurnameEvenWithAnExactBiographyHitIsHeldForReview()throws Exception{
        Suggestion surname=read("Tolkien"),title=read("The Hobbit");
        scan(surname,title);
        assertTrue(title.checked);assertFalse(surname.checked);
        assertEquals("",surname.title.author);assertNull(surname.cover);
        assertEquals("Possible author of “The Hobbit”",surname.lookupNote);
        a.scan.save(a);
        assertEquals(1,a.db.all().size());assertEquals("The Hobbit",a.db.all().get(0).name);
    }

    @Test public void sameLineCreditNeedsAuthorAgreement()throws Exception{
        Suggestion spine=read("The Hobbit by J.R.R. Tolkien");
        scan(spine);
        assertTrue(spine.checked);assertEquals("The Hobbit",spine.title.name);
        assertEquals("J.R.R. Tolkien",spine.title.author);
        Suggestion other=read("The Hobbit by Another Writer");
        scan(other);assertFalse(other.checked);assertEquals("",other.title.author);
    }

    @Test public void fuzzySeriesShowsACandidateWithoutReplacingTheSpine()throws Exception{
        Suggestion row=read("Eminence in the Shadows 2");
        scan(row);
        assertNotNull(row.alternatives);assertFalse(row.checked);
        assertEquals("Eminence in the Shadows",row.title.name);
        assertEquals(MangaTest.TITLE,row.alternatives.books.get(0).title);
        assertEquals("2",row.title.volumes);
    }

    @Test public void rotationDoesNotRestartAnActiveSearch()throws Exception{
        CountDownLatch started=new CountDownLatch(1),release=new CountDownLatch(1);
        a.catalog=new Catalog(fixtures.db,"",(url,max)->{
            if(url.contains("title=the+hobbit&")){
                calls.incrementAndGet();started.countDown();
                try{release.await(5,TimeUnit.SECONDS);}
                catch(InterruptedException ex){throw new CancellationException();}
                return bytes("{docs:["+fixtures.hobbit+"]}");
            }
            return fixtures.fixtures(url,max);
        });
        Suggestion row=read("The Hobbit");
        try{
            a.scan=new ScanReview();a.scan.finishPhoto(a,Arrays.asList(row));
            assertTrue(started.await(2,TimeUnit.SECONDS));
            controller.recreate();a=controller.get();
        }finally{release.countDown();}
        until(()->find(a.root,"Review scan")!=null);
        assertEquals(1,calls.get());assertEquals("J.R.R. Tolkien",row.title.author);
    }

    @Test public void stopLeavesUnsearchedLinesUnchecked()throws Exception{
        CountDownLatch started=new CountDownLatch(1),release=new CountDownLatch(1);
        a.catalog=new Catalog(fixtures.db,"",(url,max)->{
            started.countDown();
            try{release.await(3,TimeUnit.SECONDS);}
            catch(InterruptedException ex){throw new CancellationException();}
            return bytes("{}");
        });
        Suggestion row=read("A New Book");
        try{
            a.scan=new ScanReview();a.scan.finishPhoto(a,Arrays.asList(row));
            assertTrue(started.await(2,TimeUnit.SECONDS));
            find(a.root,"Stop and review").performClick();idle(10);
            assertFalse(row.checked);assertNotNull(find(a.root,"Review scan"));
            assertEquals("Not searched",row.lookupNote);
        }finally{release.countDown();}
    }
}

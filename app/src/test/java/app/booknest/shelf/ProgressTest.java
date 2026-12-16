package app.booknest.shelf;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.time.YearMonth;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;
import static app.booknest.shelf.CatalogTest.*;
import static app.booknest.shelf.Shelf.Title;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={26,35},qualifiers="w393dp-h850dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ProgressTest {
    ActivityController<MainActivity> controller;
    MainActivity a;
    @Before public void setup(){
        controller=Robolectric.buildActivity(MainActivity.class).setup();
        a=controller.get();a.getPreferences(0).edit().putBoolean("autoLookup",false).apply();
    }
    @After public void close(){controller.pause().stop().destroy();}
    void snap(String name)throws Exception{ShelfTest screen=new ShelfTest();screen.a=a;screen.snap("progress-"+name);}
    Title add(String name,String author,String vols,int total){
        Title t=new Title();t.name=name;t.author=author;t.volumes=vols;t.total=total;
        a.db.save(t,null);return t;
    }
    @Test public void knownAndUnknownTotals(){
        Title t=add("Monster","Naoki Urasawa","2–8, 10",12);
        assertEquals("8/12 owned",t.progress());assertEquals("Missing 1, 9, 11–12",t.missingLabel());
        assertTrue(Shelf.asText(a.db.all()).contains(t.progress()));
        assertTrue(Art.pdfLines(t)[2].getText().toString().contains(t.progress()));
        t.total=0;assertEquals("Missing 9",t.missingLabel());assertEquals("",t.progress());
        t.edition=Shelf.BLACK;t.volumes="1–6";assertEquals("6/6 owned",t.progress());
        t.volumes="2–5";assertEquals("Missing books 1, 6",t.missingLabel());
        t.edition="";t.volumes="0–2";t.total=3;
        assertEquals("2/3 owned + vol. 0",t.progress());assertEquals("Missing 3",t.missingLabel());
    }
    @Test public void editionLookup()throws Exception{
        LookupCache cache=new LookupCache(a);cache.clear();
        try{
            String response=MangaTest.DATA.replace("year:2018","year:2018,status:'completed',lastVolume:'12'");
            a.catalog=new Catalog(cache,"",(url,max)->url.startsWith(Manga.COVERS)?new byte[0]:bytes(response));
            a.newTitle();a.name.setText(MangaTest.QUERY);a.lookupPanel.explicit();
            until(()->find(a.root,MangaTest.TITLE)!=null);
            ((LinearLayout)find(a.root,MangaTest.TITLE).getParent().getParent()).performClick();
            until(()->!a.lookupPanel.selecting);
            assertEquals("12",MainActivity.value(a.total));
            a.edition=Shelf.DOUBLE;a.refreshPrinting();assertEquals("",MainActivity.value(a.total));
            a.total.setText("6");a.volumes.setText("1-4");a.save();
            assertEquals("4/6 owned",a.all.get(0).progress());
        }finally{cache.close();}
    }
    @Test public void editAndBackup()throws Exception{
        a.newTitle();find(a.root,"Book").performClick();a.name.setText("The Expanse");
        a.volumes.setText("1-8");a.total.setText("7");a.save();assertTrue(a.editing);
        a.total.setText("9");a.publisher.setText("Orbit");a.paid.setText("72.50");a.currency.setText("EUR");
        controller.recreate();a=controller.get();
        assertTrue(a.volLabel.getText().toString().contains("Missing 9"));
        a.form.scrollTo(0,a.dp(218));snap("editor");a.save();
        Title t=a.all.get(0);assertEquals("8/9 owned",t.progress());assertEquals(7250,t.paid);
        assertEquals(YearMonth.now().toString(),t.added);
        ByteArrayOutputStream data=new ByteArrayOutputStream();a.db.backup(data);
        a.db.restore(new ByteArrayInputStream(data.toByteArray()));
        t=a.db.all().get(0);assertEquals("Orbit",t.publisher);assertEquals(9,t.total);
        assertEquals(7250,t.paid);assertEquals("EUR",t.currency);
        assertFalse(Shelf.asText(a.db.all()).contains("72.50"));
        assertFalse(Art.pdfLines(t)[2].getText().toString().contains("EUR"));
        ScanReview scan=new ScanReview();scan.prepare(SpineReader.parseList("The Expanse | 9"),a.db.all());
        ScanReview.apply(a.db,scan.rows);assertEquals("9/9 owned",a.db.all().get(0).progress());
        scan.prepare(SpineReader.parseList("The Expanse | 10"),a.db.all());
        ScanReview.apply(a.db,scan.rows);assertEquals(0,a.db.all().get(0).total);
    }
    @Test public void layoutsAndStats()throws Exception{
        add("Dune","Frank Herbert","",0);
        add("Monster","Naoki Urasawa","1–11",18);
        add("Witch Hat Atelier","Kamome Shirahama","1–15",0);
        Title series=add("The Expanse","James S. A. Corey","",0);
        series.parts="1–6";series.total=9;series.paid=5499;series.currency="USD";series.publisher="Orbit";
        a.db.save(series,null);
        Title black=add("Death Note","Tsugumi Ohba","1–6",0);
        black.edition=Shelf.BLACK;black.language="German";black.complete=true;black.status=2;
        black.paid=8000;black.currency="EUR";black.publisher="Tokyopop";a.db.save(black,null);
        Title t=add("Fullmetal Alchemist","Hiromu Arakawa","1–5, 7–9",12);
        t.status=1;t.language="English";a.db.save(t,null);
        a.home();snap("grid");
        a.grid.performItemClick(a.grid.getChildAt(0),0,t.id);assertEquals(t.id,a.page);
        snap("details");assertNotNull(find(a.root,"8/12 owned"));
        controller.recreate();a=controller.get();assertEquals(t.id,a.page);
        find(a.root,"6").performClick();assertTrue(a.editing);assertEquals("1–9",MainActivity.value(a.volumes));
        a.home();a.library.stats();snap("statistics");
        Statistics stats=new Statistics(a.all);
        assertEquals(6,stats.titles);assertEquals(5,stats.series);assertEquals(47,stats.copies);
        assertEquals(14,stats.missing);assertEquals(3,stats.reading.length);
        assertEquals(1,stats.fullSets);assertEquals(1,stats.complete);assertEquals(4,stats.known);
        assertEquals(6L,(long)stats.publishers.get("Orbit"));assertEquals(8000L,(long)stats.spend.get("EUR"));
        assertEquals(5499L,(long)stats.spend.get("USD"));assertEquals(6L,(long)stats.months.get(YearMonth.now().toString()));
        a.onBackPressed();a.library.appearance();
        AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();
        find(dialog.getWindow().getDecorView(),"Small").performClick();
        find(dialog.getWindow().getDecorView(),"Wood").performClick();
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        snap("wood");assertEquals(2,a.layoutMode);assertEquals(3,a.grid.getNumColumns());
        a.getPreferences(0).edit().putInt("theme",2).putInt("layout",1).apply();
        controller.recreate();a=controller.get();assertTrue(a.dark);assertEquals(1,a.layoutMode);
        snap("list");a.library.details(a.all.get(1),0);snap("night");
    }
}

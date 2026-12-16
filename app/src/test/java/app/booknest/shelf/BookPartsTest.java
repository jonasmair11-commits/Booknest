package app.booknest.shelf;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.database.sqlite.SQLiteDatabase;
import android.view.View;
import android.widget.EditText;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;
import static app.booknest.shelf.Shelf.Title;
import static app.booknest.shelf.CatalogTest.find;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={26,35},qualifiers="w393dp-h850dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class BookPartsTest {
    @Test public void editCountAndGapsWithoutChangingCategory()throws Exception{
        ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a=controller.get();
        try{
            a.getPreferences(0).edit().putBoolean("autoLookup",false).apply();
            a.newTitle();find(a.root,"Book").performClick();
            assertFalse(a.manga);assertEquals("",MainActivity.value(a.volumes));
            a.name.setText("The Expanse");a.author.setText("James S. A. Corey");
            a.setCount.performClick();
            AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();
            ArrayList<View> numbers=new ArrayList<>();
            dialog.getWindow().getDecorView().findViewsWithText(numbers,"Number of parts",View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
            EditText input=(EditText)numbers.get(0);
            input.setText("0");dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            assertTrue(dialog.isShowing());assertNotNull(input.getError());
            input.setText("4");dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            assertEquals("1–4",MainActivity.value(a.volumes));
            a.nextVolume();assertEquals("1–5",MainActivity.value(a.volumes));
            a.volumes.setText("1-2, 4-5");controller.recreate();a=controller.get();
            assertFalse(a.manga);assertTrue(a.volLabel.getText().toString().contains("Missing 3"));
            ShelfTest screen=new ShelfTest();screen.a=a;a.form.scrollTo(0,a.dp(210));screen.snap("parts-editor");
            a.save();a.filter=1;a.refresh();assertTrue(a.shown.isEmpty());
            a.filter=2;a.refresh();assertEquals(1,a.shown.size());
            Title t=a.shown.get(0);
            assertFalse(t.manga());assertEquals("1–2, 4–5",t.parts);assertEquals(4,t.count());
            assertEquals("1 title  ·  4 copies",Shelf.stats(a.all));
            assertTrue(Shelf.asText(a.all).contains("4 parts (1–2, 4–5)"));
            View card=a.grid.getAdapter().getView(0,null,a.grid);
            assertNotNull(find(card,"Missing 3"));assertNotNull(find(card,"4 parts (1–2, 4–5)"));
            screen.snap("parts-card");
            a.edit(t,null);assertFalse(a.manga);assertEquals(t.parts,MainActivity.value(a.volumes));
            a.volumes.setText("");a.save();
            assertEquals(1,a.all.get(0).count());assertEquals("Book",a.all.get(0).label());
        }finally{controller.pause().stop().destroy();}
    }

    @Test public void oldShelfAndBackupRemainCompatible()throws Exception{
        Context ctx=RuntimeEnvironment.getApplication();ctx.deleteDatabase("shelf.db");
        try(SQLiteDatabase db=ctx.openOrCreateDatabase("shelf.db",0,null)){
            db.execSQL("CREATE TABLE titles(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT,author TEXT,volumes TEXT,isbn TEXT,status INTEGER,cover BLOB,synopsis TEXT,language TEXT,edition TEXT)");
            db.execSQL("INSERT INTO titles VALUES(1,'Dune','Frank Herbert','','',0,null,'','English','Paperback'),(2,'Monster','','1–5','',1,null,'','German','')");
            db.setVersion(3);
        }
        try(Shelf shelf=new Shelf(ctx)){
            List<Title> old=shelf.all();
            assertTrue(old.get(0).manga());assertEquals(5,old.get(0).count());
            assertEquals("Book",old.get(1).label());assertEquals(1,old.get(1).count());
            Title book=old.get(1);book.parts="1–2, 4";shelf.save(book,null);
            ByteArrayOutputStream data=new ByteArrayOutputStream();shelf.backup(data);
            assertEquals(2,shelf.restore(new ByteArrayInputStream(data.toByteArray())));
            Title restored=shelf.all().get(1);
            assertEquals("1–2, 4",restored.parts);assertFalse(restored.manga());
            assertEquals("English · Paperback",restored.printing());
            assertEquals("Missing 3",restored.missingLabel());
            assertEquals(1,shelf.restore(new ByteArrayInputStream(CatalogTest.bytes("{'booknest':1,'titles':[{'title':'Legacy','volumes':''}]}"))));
            assertEquals("Book",shelf.all().get(0).label());
        }
    }

    @Test public void scannedPartsMergeIntoExistingBooks()throws Exception{
        try(Shelf shelf=new Shelf(RuntimeEnvironment.getApplication())){
            Title t=new Title();t.name="My Series";t.parts="1–2, 4";t.status=2;t.language="German";
            shelf.save(t,null);
            ScanReview scan=new ScanReview();scan.prepare(SpineReader.parseList("My Series | 2–3"),shelf.all());
            SpineReader.Suggestion row=scan.rows.get(0);
            assertFalse(row.checked);assertFalse(row.title.manga());
            assertEquals("1–4",ScanReview.check(row.title,shelf.all()).combined);
            ScanReview.apply(shelf,scan.rows);
            assertEquals(1,shelf.all().size());
            Title updated=shelf.all().get(0);
            assertEquals("1–4",updated.parts);assertEquals(2,updated.status);
            assertFalse(updated.manga());assertEquals("",updated.missingLabel());
        }
    }

    @Test public void pdfIncludesOnlyRealGapsAndWrapsVeryLongLists()throws Exception{
        Context ctx=RuntimeEnvironment.getApplication();
        try(Shelf shelf=new Shelf(ctx)){
            Title monster=new Title();monster.name="Monster";monster.author="Naoki Urasawa";monster.volumes="1–2, 4–5";
            Title series=new Title();series.name="The Expanse";series.author="James S. A. Corey";
            series.parts="1–3, 5, 8–9";series.status=1;series.language="English";
            Title black=new Title();black.name="Death Note";black.author="Tsugumi Ohba";black.language="German";
            black.edition=Shelf.BLACK;black.volumes="1, 3–6";
            Title novel=new Title();novel.name="The Hobbit";novel.author="J.R.R. Tolkien";novel.status=2;
            Title run=new Title();run.name="One Piece";run.author="Eiichiro Oda";run.volumes="4–7";
            assertEquals("Missing 3",Art.pdfLines(monster)[3].getText().toString());
            assertEquals("Missing 4, 6–7",Art.pdfLines(series)[3].getText().toString());
            assertEquals("Missing book 2",Art.pdfLines(black)[3].getText().toString());
            assertEquals(3,Art.pdfLines(novel).length);assertEquals(3,Art.pdfLines(run).length);
            Files.createDirectories(Paths.get("build"));
            File sample=Art.pdf(ctx.getCacheDir(),shelf,Arrays.asList(black,monster,run,series,novel));
            Files.copy(sample.toPath(),Paths.get("build/parts.pdf"),StandardCopyOption.REPLACE_EXISTING);
            Title longSeries=new Title();longSeries.name="Long series";
            BitSet sparse=new BitSet();
            for(int i=1;i<=1751;i+=5)sparse.set(i);
            longSeries.parts=Shelf.compact(sparse);
            assertTrue(longSeries.parts.length()<=2000);
            assertTrue(Art.pdfLines(longSeries)[3].getHeight()>550);
            File pages=Art.pdf(ctx.getCacheDir(),shelf,Arrays.asList(monster,longSeries,novel));
            Files.copy(pages.toPath(),Paths.get("build/parts-long.pdf"),StandardCopyOption.REPLACE_EXISTING);
        }
    }
}

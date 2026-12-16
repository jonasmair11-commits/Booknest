package app.booknest.shelf;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.database.sqlite.SQLiteDatabase;
import android.view.View;
import android.widget.ListView;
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
public class CompleteTest {
    @Test public void markSortShareAndUnmark()throws Exception{
        ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a=controller.get();
        try{
            a.getPreferences(0).edit().putBoolean("autoLookup",false).apply();
            a.newTitle();a.name.setText("Death Note");a.author.setText("Tsugumi Ohba");
            a.edition=Shelf.BLACK;a.language="German";a.refreshPrinting();a.volumes.setText("1-6");
            assertFalse(a.complete.isChecked());a.complete.performClick();
            controller.recreate();a=controller.get();assertTrue(a.complete.isChecked());
            ShelfTest screen=new ShelfTest();screen.a=a;
            a.form.scrollTo(0,a.dp(235));screen.snap("complete-editor");
            a.save();assertTrue(a.all.get(0).complete);assertEquals(0,a.all.get(0).status);
            a.newTitle();find(a.root,"Book").performClick();a.name.setText("The Expanse");
            a.author.setText("James S. A. Corey");a.volumes.setText("1-9");a.status=1;
            a.complete.performClick();a.save();
            a.newTitle();a.name.setText("Monster");a.volumes.setText("1-2,4-5");a.save();
            a.newTitle();find(a.root,"Book").performClick();a.name.setText("Dune");a.status=2;a.save();
            assertFalse(a.all.get(0).complete);
            a.sortMenu();ListView choices=ShadowAlertDialog.getLatestAlertDialog().getListView();
            int index=Arrays.asList(MainActivity.SORT).indexOf("Complete first");
            assertTrue(index>=0);choices.performItemClick(null,index,index);
            controller.recreate();a=controller.get();screen.a=a;
            assertEquals(index,a.sort);
            assertEquals("Death Note",a.shown.get(0).name);
            assertEquals("The Expanse",a.shown.get(1).name);assertEquals(1,a.shown.get(1).status);
            assertEquals("Dune",a.shown.get(2).name);
            screen.snap("complete");
            View card=a.grid.getAdapter().getView(0,null,a.grid);
            assertNotNull(find(card,"Complete"));assertNotNull(find(card,"Unread"));
            assertTrue(card.getContentDescription().toString().contains("Collection complete"));
            card=a.grid.getAdapter().getView(3,card,a.grid);
            assertNull(find(card,"Complete"));assertNotNull(find(card,"Missing 3"));
            String list=Shelf.asText(a.all);
            assertTrue(list.indexOf("Monster")<list.indexOf("Death Note"));
            assertEquals(2,list.split("Collection complete",-1).length-1);
            assertTrue(Art.pdfLines(a.shown.get(1))[2].getText().toString().contains("Collection complete"));
            File pdf=Art.pdf(a.getCacheDir(),a.db,a.all);
            Files.copy(pdf.toPath(),Paths.get("build/complete.pdf"),StandardCopyOption.REPLACE_EXISTING);
            a.edit(a.shown.get(1),null);assertTrue(a.complete.isChecked());
            assertEquals(a.initial,a.draft());a.complete.performClick();assertNotEquals(a.initial,a.draft());
            a.save();assertFalse(a.shown.get(3).complete);assertEquals("The Expanse",a.shown.get(3).name);
            assertEquals("1–9",a.shown.get(3).parts);
        }finally{controller.pause().stop().destroy();}
    }

    @Test public void savingAGapRequiresResolvingCompletion(){
        ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a=controller.get();
        try{
            a.getPreferences(0).edit().putBoolean("autoLookup",false).apply();
            a.newTitle();a.name.setText("Monster");a.volumes.setText("1,3");
            a.complete.performClick();a.save();
            AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();
            assertTrue(dialog.isShowing());assertTrue(a.db.all().isEmpty());
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertFalse(a.all.get(0).complete);assertEquals("Missing 2",a.all.get(0).missingLabel());
        }finally{controller.pause().stop().destroy();}
    }

    @Test public void scansRespectCompletionUntilAGapAppears(){
        try(Shelf shelf=new Shelf(RuntimeEnvironment.getApplication())){
            Title t=new Title();t.name="My Series";t.parts="1–2";t.complete=true;shelf.save(t,null);
            for(String part:Arrays.asList("3","5","4")){
                ScanReview scan=new ScanReview();scan.prepare(SpineReader.parseList("My Series | "+part),shelf.all());
                ScanReview.apply(shelf,scan.rows);
                assertEquals(1,shelf.all().size());
                assertEquals(part.equals("3"),shelf.all().get(0).complete);
            }
            assertEquals("1–5",shelf.all().get(0).parts);
        }
    }

    @Test public void migrationAndBackups()throws Exception{
        Context ctx=RuntimeEnvironment.getApplication();ctx.deleteDatabase("shelf.db");
        try(SQLiteDatabase db=ctx.openOrCreateDatabase("shelf.db",0,null)){
            db.execSQL("CREATE TABLE titles(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT,author TEXT,volumes TEXT,isbn TEXT,status INTEGER,cover BLOB,synopsis TEXT,language TEXT,edition TEXT,parts TEXT)");
            db.execSQL("INSERT INTO titles VALUES(1,'Dune','Frank Herbert','','',2,null,'','English','Paperback','')");
            db.setVersion(4);
        }
        try(Shelf shelf=new Shelf(ctx)){
            Title t=shelf.all().get(0);assertFalse(t.complete);assertEquals(2,t.status);
            t.complete=true;shelf.save(t,null);
            ByteArrayOutputStream data=new ByteArrayOutputStream();shelf.backup(data);
            assertEquals(1,shelf.restore(new ByteArrayInputStream(data.toByteArray())));
            Title restored=shelf.all().get(0);assertTrue(restored.complete);assertEquals(2,restored.status);
            assertEquals("Book",restored.label());
            assertEquals(1,shelf.restore(new ByteArrayInputStream(CatalogTest.bytes("{'booknest':1,'titles':[{'title':'Legacy','volumes':'1-3'}]}"))));
            assertFalse(shelf.all().get(0).complete);
        }
    }
}

package app.booknest.shelf;
import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowAlertDialog;
import org.junit.*;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={26,35},qualifiers="w393dp-h850dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class EditionTest {
    @Test public void numbering(){
        assertEquals("death note",Manga.query("Deathnote"));
        assertEquals("death note",Manga.query("Death Note Black Edition"));
        assertEquals("1–2, 5–6, 11–12",Shelf.originals(Shelf.physical("1,3,6",Shelf.BLACK)));
        for(String invalid:new String[]{"0","7","1-12"}){
            try{Shelf.physical(invalid,Shelf.BLACK);fail();}catch(IllegalArgumentException expected){}
        }
        assertEquals("1–14",Shelf.originals(Shelf.physical("1-7",Shelf.DOUBLE)));
    }
    @Test public void editionEditor()throws Exception{
        ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a=controller.get();
        a.getPreferences(0).edit().putBoolean("autoLookup",false).apply();
        a.newTitle();a.name.setText("Death Note");a.author.setText("Tsugumi Ohba");
        a.languageButton.performClick();
        ShadowAlertDialog.getLatestAlertDialog().getListView().performItemClick(null,2,2);
        a.editionButton.performClick();
        ShadowAlertDialog.getLatestAlertDialog().getListView().performItemClick(null,1,1);
        assertEquals(Shelf.BLACK,a.edition);assertEquals("German",a.language);
        for(int i=1;i<6;i++)a.blackBooks.getChildAt(i*2).performClick();
        assertEquals("1–6",MainActivity.value(a.volumes));
        assertFalse(a.nextButton.isEnabled());
        assertTrue(a.volLabel.getText().toString().contains("1–12"));
        controller.recreate();a=controller.get();
        assertEquals(Shelf.BLACK,a.edition);assertEquals("German",a.language);
        ShelfTest screen=new ShelfTest();screen.a=a;screen.snap("printing");
        a.save();a.query.setText("deutsch black");assertEquals(1,a.shown.size());
        assertEquals("1 title  ·  6 copies",Shelf.stats(a.all));
        assertTrue(Shelf.asText(a.all).contains("German · Black Edition · Books 1–6 · Original vol. 1–12"));
        screen.snap("black");
        a.query.setText("deathnote german");assertEquals(1,a.shown.size());
        File pdf=Art.pdf(a.getCacheDir(),a.db,a.all);
        Files.copy(pdf.toPath(),new File("build/black.pdf").toPath(),StandardCopyOption.REPLACE_EXISTING);
        a.edit(a.all.get(0),null);a.toggleBook(2);a.save();
        assertEquals("1, 3–6",a.all.get(0).volumes);assertEquals("German",a.all.get(0).language);
        ByteArrayOutputStream data=new ByteArrayOutputStream();
        a.db.backup(data);a.db.restore(new ByteArrayInputStream(data.toByteArray()));
        assertEquals(Shelf.asText(a.all),Shelf.asText(a.db.all()));
        controller.pause().stop().destroy();
    }
    @Test public void upgradeFromVersion12(){
        Context c=RuntimeEnvironment.getApplication();c.deleteDatabase("shelf.db");
        try(SQLiteDatabase db=c.openOrCreateDatabase("shelf.db",0,null)){
            db.execSQL("CREATE TABLE titles(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT,author TEXT,volumes TEXT,isbn TEXT,status INTEGER,cover BLOB,synopsis TEXT NOT NULL DEFAULT '')");
            db.execSQL("INSERT INTO titles(name,author,volumes,isbn,status,synopsis) VALUES('Death Note','Ohba','1–12','',1,'Original')");
            db.setVersion(2);
        }
        try(Shelf shelf=new Shelf(c)){
            Shelf.Title t=shelf.all().get(0);
            assertEquals("1–12",t.volumes);assertEquals("",t.edition);assertEquals("",t.language);
            assertEquals("Original",t.synopsis);assertEquals(1,t.status);
        }
    }
}

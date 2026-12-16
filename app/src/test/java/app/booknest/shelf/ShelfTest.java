package app.booknest.shelf;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import java.time.LocalDateTime;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.io.*;
import java.nio.file.*;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.junit.*;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import com.google.zxing.oned.EAN13Writer;
import com.google.zxing.BarcodeFormat;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={26,35},qualifiers="w393dp-h850dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ShelfTest {
    MainActivity a;
    Bitmap fixture(){
        Bitmap picture=Bitmap.createBitmap(260,380,Bitmap.Config.ARGB_8888);
        picture.eraseColor(Art.GREEN);
        return picture;
    }
    void snap(String file)throws Exception{
        new File("build").mkdirs();
        int w=a.dp(393),h=a.dp(810);
        a.root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
        a.root.layout(0,0,w,h);
        Bitmap b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        a.root.draw(new Canvas(b));
        try(FileOutputStream s=new FileOutputStream("build/"+file+".png")){b.compress(Bitmap.CompressFormat.PNG,100,s);}
    }
    @Test public void shelf()throws Exception{
        ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup();
        a=controller.get();
        snap("start");
        a.getPreferences(0).edit().putBoolean("autoLookup",false).apply();a.newTitle();a.name.setText("Frieren");a.author.setText("Kanehito Yamada");a.volumes.setText("1-4, 3, 6");a.nextVolume();
        assertEquals("1–4, 6–7",a.volumes.getText().toString());
        snap("form");a.save();
        assertEquals("1 title  ·  6 copies",Shelf.stats(a.db.all()));
        a.edit(a.all.get(0),null);a.status=1;
        a.image=Media.cover(fixture());a.save();
        controller.recreate();a=controller.get();assertEquals(1,a.all.get(0).status);
        String[][] items={{"Akira","Katsuhiro Otomo","1–6","9781421520544"},{"The Hobbit","J.R.R. Tolkien","","9780547928227"},{"Dune","Frank Herbert","","9780441172719"},{"Chainsaw Man","Tatsuki Fujimoto","1–8","9781974709939"},{"The Left Hand of Darkness","Ursula K. Le Guin","",""}};
        for(String[] data:items){
            Shelf.Title t=new Shelf.Title();t.name=data[0];t.author=data[1];t.volumes=data[2];t.isbn=data[3];
            t.status=t.name.equals("Dune")?2:t.name.equals("Chainsaw Man")?1:0;
            a.db.save(t,t.isbn.isEmpty()?null:Media.cover(fixture()));
        }
        a.home();snap("shelf");
        a.query.setText("herbert");assertEquals(1,a.shown.size());
        a.query.setText("");a.filter=1;a.refresh();assertEquals(3,a.shown.size());
        List<Shelf.Title> list=a.db.all();
        assertTrue(Shelf.asText(list).contains("Vol. 1–4, 6–7"));
        File pdf=Art.pdf(a.getCacheDir(),a.db,list);
        assertTrue(pdf.length()>1000);
        Files.copy(pdf.toPath(),new File("build/shelf.pdf").toPath(),StandardCopyOption.REPLACE_EXISTING);
        try(InputStream in=a.getContentResolver().openInputStream(SharedFiles.uri(pdf.getName()))){assertEquals('%',in.read());}
        a.share();assertNotNull(org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog());
        ByteArrayOutputStream backup=new ByteArrayOutputStream();a.db.backup(backup);
        a.db.remove(list.get(0).id);assertEquals(5,a.db.all().size());
        try{a.db.restore(new ByteArrayInputStream(Arrays.copyOf(backup.toByteArray(),300)));fail();}catch(Exception expected){}
        assertEquals(5,a.db.all().size());
        assertEquals(6,a.db.restore(new ByteArrayInputStream(backup.toByteArray())));
        assertEquals(Shelf.asText(list),Shelf.asText(a.db.all()));
        assertNotNull(a.db.cover(a.db.all().get(1).id));

        controller.pause().stop().destroy();
    }
    @Test public void gapsAreBoundedByOwnedNumbers(){
        assertEquals("3",Shelf.missing(Shelf.parse("1–2, 4–5")));
        assertEquals("3, 5–7",Shelf.missing(Shelf.parse("8, 2, 4, 8")));
        assertEquals("",Shelf.missing(Shelf.parse("4–7")));
        assertEquals("",Shelf.missing(Shelf.parse("42")));
        assertEquals("1",Shelf.missing(Shelf.parse("0, 2")));
        assertEquals("2–99998",Shelf.missing(Shelf.parse("1, 99999")));
        BitSet physical=Shelf.physical("1, 3",Shelf.BLACK);
        assertEquals("Missing book 2",Shelf.missingLabel(physical,Shelf.BLACK));
        assertEquals("1, 3",Shelf.compact(physical));
        assertEquals("Missing books 2–3",Shelf.missingLabel(Shelf.parse("1, 4"),Shelf.DOUBLE));
    }
    @Test public void shelfGapsUpdateAfterEditsAndDoNotLeakAcrossCards()throws Exception{
        ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup();
        a=controller.get();
        try{
            for(String[] data:new String[][]{
                {"Dune","Frank Herbert","",""},
                {"Death Note","Tsugumi Ohba","1, 3",Shelf.BLACK},
                {"Frieren","Kanehito Yamada","1–2, 4, 8–9",""},
                {"Monster","Naoki Urasawa","1–2, 4–5",""}}){
                Shelf.Title t=new Shelf.Title();t.name=data[0];t.author=data[1];
                t.volumes=data[2];t.edition=data[3];
                if(t.name.equals("Frieren"))t.status=1;
                a.db.save(t,null);
            }
            a.home();snap("gaps");
            View card=a.grid.getAdapter().getView(0,null,a.grid);
            assertNotNull(CatalogTest.find(card,"Missing 3"));
            assertNotNull(CatalogTest.find(card,"Unread"));
            assertTrue(card.getContentDescription().toString().contains("Missing 3"));
            card=a.grid.getAdapter().getView(1,card,a.grid);
            assertNotNull(CatalogTest.find(card,"Missing 3, 5–7"));
            assertNotNull(CatalogTest.find(card,"Reading"));
            card=a.grid.getAdapter().getView(2,card,a.grid);
            assertNotNull(CatalogTest.find(card,"Missing books 2, 4–6"));
            card=a.grid.getAdapter().getView(3,card,a.grid);
            assertNull(CatalogTest.find(card,"Missing books 2, 4–6"));
            assertFalse(card.getContentDescription().toString().contains("Missing"));
            a.edit(a.shown.get(0),null);
            assertTrue(a.volLabel.getText().toString().contains("Missing 3"));
            a.volumes.setText("1-5");assertFalse(a.volLabel.getText().toString().contains("Missing"));
            a.save();
            assertFalse(a.grid.getAdapter().getView(0,null,a.grid).getContentDescription().toString().contains("Missing"));
            snap("gaps-filled");
            a.sort=1;a.refresh();snap("gaps-mixed");
            // Death Note has a wrapped edition label, Dune on its right does not.
            assertTrue(a.grid.getChildAt(0).getBottom()<a.grid.getChildAt(2).getTop());
            a.filter=1;a.refresh();a.query.setText("Death Note");snap("gaps-paired");
        }finally{controller.pause().stop().destroy();}
    }
    @Test public void isbn() throws Exception{
        String isbn="9780441172719";
        assertTrue(Media.valid(isbn));assertTrue(Media.valid("0441172717"));assertFalse(Media.valid("9780441172718"));
        com.google.zxing.common.BitMatrix m=new EAN13Writer().encode(isbn,BarcodeFormat.EAN_13,640,240);
        Bitmap b=Bitmap.createBitmap(640,240,Bitmap.Config.ARGB_8888);
        for(int y=0;y<240;y++)for(int x=0;x<640;x++)b.setPixel(x,y,m.get(x,y)?Color.BLACK:Color.WHITE);
        assertEquals(isbn,Media.barcode(b));
        Matrix matrix=new Matrix();matrix.postRotate(90);assertEquals(isbn,Media.barcode(Bitmap.createBitmap(b,0,0,640,240,matrix,true)));
    }
    @Test public void sameMinuteExportsKeepBothSnapshots()throws Exception{
        Context context=RuntimeEnvironment.getApplication();
        LocalDateTime time=LocalDateTime.of(2026,1,7,9,5);
        File first=SharedFiles.newPdf(context.getCacheDir(),time);
        assertEquals("Booknest - 2026-01-07 - 09-05.pdf",first.getName());
        Files.write(first.toPath(),new byte[]{42});
        File second=SharedFiles.newPdf(context.getCacheDir(),time);
        assertEquals("Booknest - 2026-01-07 - 09-05 (2).pdf",second.getName());
        assertEquals(1,first.length());
        assertEquals("application/pdf",context.getContentResolver().getType(SharedFiles.uri(second.getName())));
        assertTrue(SharedFiles.isPdf("Booknest-dc6b-39ad.pdf"));
        assertFalse(SharedFiles.isPdf("../"+first.getName()));
        assertFalse(SharedFiles.isPdf(first.getName()+".json"));
    }

    @Test public void sharingReportsTheFilenameToOtherApps()throws Exception{
        ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup();
        a=controller.get();
        try{
            Shelf.Title t=new Shelf.Title();t.name="Monster";t.volumes="1–2, 4";
            a.db.save(t,null);a.home();a.share();
            android.app.AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
            dialog.getListView().performItemClick(null,0,0);
            CatalogTest.until(()->Shadows.shadowOf(a).peekNextStartedActivity()!=null);
            Intent chooser=Shadows.shadowOf(a).getNextStartedActivity();
            Intent send=chooser.getParcelableExtra(Intent.EXTRA_INTENT);
            Uri uri=send.getParcelableExtra(Intent.EXTRA_STREAM);
            String filename=send.getStringExtra(Intent.EXTRA_TITLE);
            assertTrue(filename.matches("Booknest - [0-9]{4}-[0-9]{2}-[0-9]{2} - [0-9]{2}-[0-9]{2}\\.pdf"));
            assertEquals(filename,uri.getLastPathSegment());
            assertFalse(uri.toString().contains(" "));
            assertEquals(filename,send.getClipData().getDescription().getLabel().toString());
            try(Cursor c=a.getContentResolver().query(uri,null,null,null,null)){
                assertTrue(c.moveToFirst());
                assertEquals(filename,c.getString(c.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)));
                assertTrue(c.getLong(c.getColumnIndexOrThrow(OpenableColumns.SIZE))>1000);
            }
            try(InputStream in=a.getContentResolver().openInputStream(uri)){assertEquals('%',in.read());}
            a.menu();
            org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog().getListView().performItemClick(null,0,0);
            Intent backup=Shadows.shadowOf(a).getNextStartedActivity();
            assertEquals(Intent.ACTION_CREATE_DOCUMENT,backup.getAction());
            assertTrue(backup.getStringExtra(Intent.EXTRA_TITLE).matches("Booknest - [0-9]{4}-[0-9]{2}-[0-9]{2} - [0-9]{2}-[0-9]{2}\\.json"));
        }finally{controller.pause().stop().destroy();}
    }
    @Test public void missingFirstPersistsAndRespondsToFiltersAndEdits()throws Exception{
        ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup();
        a=controller.get();
        try{
            Shelf.Title series=new Shelf.Title();series.name="The Expanse";series.parts="1–2, 4";
            Shelf.Title manga=new Shelf.Title();manga.name="Monster";manga.volumes="1, 3";
            Shelf.Title black=new Shelf.Title();black.name="Death Note";black.edition=Shelf.BLACK;black.volumes="1, 3";
            Shelf.Title run=new Shelf.Title();run.name="Akira";run.volumes="4–6";
            Shelf.Title book=new Shelf.Title();book.name="Dune";
            for(Shelf.Title t:Arrays.asList(black,series,manga,run,book))a.db.save(t,null);
            a.home();a.sortMenu();
            ListView choices=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog().getListView();
            int index=Arrays.asList(MainActivity.SORT).indexOf("Missing first");
            assertTrue(index>=0);choices.performItemClick(null,index,index);
            assertEquals("Death Note",a.shown.get(0).name);
            controller.recreate();a=controller.get();
            assertEquals(index,a.sort);
            assertEquals("Dune",a.all.get(0).name);
            String[] order={"Death Note","Monster","The Expanse","Akira","Dune"};
            for(int i=0;i<order.length;i++)assertEquals(order[i],a.shown.get(i).name);
            snap("missing-first");
            a.filter=2;a.refresh();assertEquals(2,a.shown.size());
            assertEquals("The Expanse",a.shown.get(0).name);
            a.filter=1;a.refresh();assertEquals(3,a.shown.size());
            a.query.setText("mOnStEr");assertEquals(1,a.shown.size());
            a.edit(a.shown.get(0),null);a.volumes.setText("1-3");a.save();
            assertEquals("The Expanse",a.shown.get(1).name);
            assertEquals("Monster",a.shown.get(4).name);
        }finally{controller.pause().stop().destroy();}
    }

    @Test public void sharingPutsGapsFirstEvenOnAFilteredAlphabeticalShelf()throws Exception{
        ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup();
        a=controller.get();
        try{
            Shelf.Title manga=new Shelf.Title();manga.name="Monster";manga.volumes="1–2, 4–5";manga.author="Naoki Urasawa";
            Shelf.Title book=new Shelf.Title();book.name="Dune";book.author="Frank Herbert";
            Shelf.Title run=new Shelf.Title();run.name="Akira";run.volumes="4–6";run.author="Katsuhiro Otomo";
            Shelf.Title parts=new Shelf.Title();parts.name="The Expanse";parts.parts="1–3, 5";parts.author="James S. A. Corey";
            for(Shelf.Title t:Arrays.asList(manga,book,parts,run))a.db.save(t,null);
            a.sort=1;a.home();a.query.setText("Akira");assertEquals(1,a.shown.size());
            a.share();
            org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog().getListView().performItemClick(null,1,1);
            Intent send=Shadows.shadowOf(a).getNextStartedActivity().getParcelableExtra(Intent.EXTRA_INTENT);
            String text=send.getStringExtra(Intent.EXTRA_TEXT);
            assertTrue(text.contains("Missing 3"));assertTrue(text.contains("Missing 4"));
            assertTrue(text.indexOf("Monster")<text.indexOf("The Expanse"));
            assertTrue(text.indexOf("The Expanse")<text.indexOf("Akira"));
            assertTrue(text.indexOf("Akira")<text.indexOf("Dune"));
            a.share();
            org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog().getListView().performItemClick(null,0,0);
            CatalogTest.until(()->Shadows.shadowOf(a).peekNextStartedActivity()!=null);
            Intent pdf=Shadows.shadowOf(a).getNextStartedActivity().getParcelableExtra(Intent.EXTRA_INTENT);
            Uri uri=pdf.getParcelableExtra(Intent.EXTRA_STREAM);
            Files.createDirectories(Paths.get("build"));
            try(InputStream in=a.getContentResolver().openInputStream(uri)){
                Files.copy(in,Paths.get("build/missing-first.pdf"),StandardCopyOption.REPLACE_EXISTING);
            }
            assertEquals("Akira",a.all.get(0).name);assertEquals(1,a.shown.size());
            assertEquals(1,a.sort);
        }finally{controller.pause().stop().destroy();}
    }
    @Test public void paginationAndSharing()throws Exception{
        ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup();
        a=controller.get();
        for(int i=1;i<=13;i++){
            Shelf.Title t=new Shelf.Title();t.name="Title "+i;
            if(i%2==1)t.volumes="1–3, 5, 8–10";
            a.db.save(t,null);
        }
        a.home();a.share();
        android.app.AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        dialog.getListView().performItemClick(null,1,1);
        Intent chooser=Shadows.shadowOf(a).getNextStartedActivity();
        assertEquals(Intent.ACTION_CHOOSER,chooser.getAction());
        Intent send=chooser.getParcelableExtra(Intent.EXTRA_INTENT);
        assertEquals(Intent.ACTION_SEND,send.getAction());
        assertTrue(send.getStringExtra(Intent.EXTRA_TEXT).contains("Title 13"));
        File pdf=Art.pdf(a.getCacheDir(),a.db,a.all);
        new File("build").mkdirs();
        Files.copy(pdf.toPath(),new File("build/long.pdf").toPath(),StandardCopyOption.REPLACE_EXISTING);
        controller.pause().stop().destroy();
    }
}

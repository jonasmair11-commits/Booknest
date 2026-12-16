package app.booknest.shelf;
import android.content.*;
import android.graphics.Rect;
import android.provider.MediaStore;
import android.app.Activity;
import java.io.*;
import java.util.*;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowAlertDialog;
import org.junit.*;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import static app.booknest.shelf.SpineReader.*;
import static app.booknest.shelf.Shelf.Title;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={26,35},qualifiers="w393dp-h850dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ScanTest {
    Line spine(String text,int pos,int score){
        return new Line(text,score,new Rect(pos*80+10,100,pos*80+65,560));
    }
    List<Suggestion> sample(){
        return suggest(Arrays.asList(spine("Death Note Black Edition 1",0,95),spine("Deathnote Black Edition 2",1,94),
            spine("Dune",2,95),spine("ANAg",2,67),spine("Frieren Band 3",3,98),spine("VIZ Media",4,90),
            spine("Der Herr der Ringe",5,94),spine("Unclear",6,86),spine("bad noise",7,20)));
    }
    @Test public void mixedDirections(){
        List<Suggestion> rows=sample();
        assertEquals(5,rows.size());assertEquals(Shelf.BLACK,rows.get(0).title.edition);
        assertEquals("1–2",rows.get(0).title.volumes);assertFalse(rows.get(1).title.manga());
        assertEquals("Frieren",rows.get(2).title.name);assertEquals("3",rows.get(2).title.volumes);
        assertFalse(rows.get(4).checked);
        rows=suggest(Arrays.asList(spine("1984",0,96),spine("Fahrenheit 451",1,94),spine("20th Century Boys Vol. 12",2,95),
            spine("One Piece",3,96),new Line("15",90,new Rect(250,625,300,662))));
        assertFalse(rows.get(0).title.manga());assertFalse(rows.get(1).title.manga());
        assertEquals("20th Century Boys",rows.get(2).title.name);
        assertEquals("12",rows.get(2).title.volumes);assertEquals("15",rows.get(3).title.volumes);
        assertFalse(rows.get(3).checked);
    }
    @Test public void captureAndChoose()throws Exception{
        ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a=c.get();
        File models=ShelfOcr.models(a);
        for(String model:new String[]{"detect.onnx","latin.onnx"})
            assertTrue(new File(models,model).length()>1000000);
        assertEquals(502,java.nio.file.Files.readAllLines(new File(models,"alphabet.txt").toPath()).size());
        a.scanShelf();
        ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        Intent camera=Shadows.shadowOf(a).getNextStartedActivity();
        assertEquals(MediaStore.ACTION_IMAGE_CAPTURE,camera.getAction());
        assertEquals(SharedFiles.uri(SharedFiles.CAMERA),camera.getParcelableExtra(MediaStore.EXTRA_OUTPUT));
        File file=new File(a.getCacheDir(),SharedFiles.CAMERA);file.createNewFile();
        a.onActivityResult(MainActivity.TAKE_SHELF,Activity.RESULT_CANCELED,null);
        assertFalse(file.exists());assertTrue(a.db.all().isEmpty());
        a.scanShelf();
        ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_NEUTRAL).performClick();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertEquals(Intent.ACTION_OPEN_DOCUMENT,Shadows.shadowOf(a).getNextStartedActivity().getAction());
        c.pause().stop().destroy();
    }
    @Test public void reviewAndSave()throws Exception{
        ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a=c.get();Title dune=new Title();dune.name="Dune";dune.author="Frank Herbert";a.db.save(dune,null);
        Title frieren=new Title();frieren.name="Frieren";frieren.language="German";frieren.volumes="1–2";
        frieren.status=1;frieren.synopsis="Saved";frieren.author="Kanehito Yamada";
        byte[] image=Media.cover(new ShelfTest().fixture());a.db.save(frieren,image);
        ScanReview review=new ScanReview();review.prepare(sample(),a.db.all());
        a.scan=review;review.show(a);
        assertFalse(review.rows.get(1).checked);assertEquals("German",review.rows.get(2).title.language);
        assertNotNull(CatalogTest.find(a.root,"Save 3"));
        assertNotNull(CatalogTest.find(a.root,"Add vol. 3 to your series"));
        ShelfTest screen=new ShelfTest();screen.a=a;screen.snap("review");
        review.edit(a,0);assertFalse(a.autoLookup());a.language="English";a.save();
        assertEquals(2,a.db.all().size());
        c.recreate();a=c.get();assertNotNull(a.scan);
        assertEquals("English",a.scan.rows.get(0).title.language);
        a.scan.edit(a,a.scan.rows.size());a.name.setText("The Hobbit");a.save();
        assertEquals(2,a.db.all().size());
        CatalogTest.find(a.root,"Save 4").performClick();
        assertEquals(5,a.db.all().size());assertNull(a.scan);
        Title saved=a.db.all().get(3);
        assertEquals("1–3",saved.volumes);assertEquals("German",saved.language);
        assertEquals(1,saved.status);assertEquals("Saved",saved.synopsis);
        assertArrayEquals(image,a.db.cover(saved.id));
        assertTrue(Shelf.asText(a.all).contains("English · Black Edition · Books 1–2 · Original vol. 1–4"));
        screen.a=a;screen.snap("scanned");
        c.pause().stop().destroy();
    }
    @Test public void existingMangaWithoutNumberNeedsConfirmation(){
        Title saved=new Title();saved.name="Frieren";saved.volumes="1–4";saved.language="German";
        ScanReview review=new ScanReview();
        review.prepare(suggest(Arrays.asList(spine("FRIEREN",0,95))),Collections.singletonList(saved));
        Suggestion item=review.rows.get(0);
        assertTrue(item.needsVolumes);assertFalse(item.checked);
        assertEquals("German",item.title.language);
    }
    @Test public void rollbackAndDuplicates(){
        try(Shelf db=new Shelf(RuntimeEnvironment.getApplication())){
            List<Suggestion> sample=sample();
            db.save(sample.get(1).title,null);
            try{ScanReview.apply(db,sample);fail();}catch(IllegalArgumentException expected){}
            assertEquals(1,db.all().size());
            assertEquals(0,sample.get(0).title.id);
            Title old=new Title();old.name="Death Note";old.volumes="1–4";old.edition=Shelf.BLACK;
            db.save(old,null);
            assertTrue(ScanReview.check(sample.get(0).title,db.all()).blocked);
            assertFalse(ScanReview.check(sample.get(2).title,db.all()).blocked);
        }
    }
    @Test public void metadataOnlyForSelectedTitles()throws Exception{
        ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a=controller.get();
        CatalogTest fixtures=new CatalogTest();fixtures.init();
        try{
            java.util.concurrent.atomic.AtomicInteger calls=new java.util.concurrent.atomic.AtomicInteger();
            a.catalog=new Catalog(fixtures.db,"",(url,max)->{
                calls.incrementAndGet();
                if(url.contains("title=the+hobbit"))return CatalogTest.bytes("{docs:["+fixtures.hobbit+"]}");
                if(url.contains("title=dune"))fail("Sent unchecked title");
                return fixtures.fixtures(url,max);
            });
            ScanReview scan=new ScanReview();a.scan=scan;
            scan.prepare(suggest(Arrays.asList(spine("THE HOBBIT",0,95),spine("Dune",1,86))),a.db.all());
            scan.show(a);assertEquals(0,calls.get());
            assertEquals(1,new BatchLookup(scan.rows,a.db.all()).size());
            CatalogTest.find(a.root,"Find details").performClick();
            assertEquals(0,calls.get());
            ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            CatalogTest.until(()->CatalogTest.find(a.root,"J.R.R. Tolkien")!=null);
            assertEquals(3,calls.get());assertEquals(0,a.db.all().size());
            Suggestion row=scan.rows.get(0);
            assertEquals("9780618968633",row.title.isbn);
            assertTrue(row.title.synopsis.contains("Mountain"));
            assertArrayEquals(fixtures.cover,row.cover);
            assertFalse(scan.rows.get(1).checked);
            ShelfTest screen=new ShelfTest();screen.a=a;screen.snap("matched");
            CatalogTest.find(a.root,"Save 1").performClick();
            assertEquals(1,a.db.all().size());
            assertArrayEquals(fixtures.cover,a.db.cover(a.all.get(0).id));
        }finally{fixtures.close();controller.pause().stop().destroy();}
    }
    @Test public void ambiguousAndFailedLookupsKeepTheScan(){
        Suggestion item=sample().get(0);
        Catalog.Results out=new Catalog.Results();
        Catalog.Book first=new Catalog.Book();first.title="Death Note";first.author="A";first.score=1;first.series=true;out.add(first);
        Catalog.Book next=new Catalog.Book();next.title="Death Note";next.author="B";next.score=1;next.series=true;out.add(next);
        BatchLookup.apply(item,out);
        assertSame(out,item.alternatives);assertEquals("",item.title.author);
        BatchLookup.apply(item,null);assertEquals("",item.title.author);
        out.books.remove(1);BatchLookup.apply(item,out);
        assertEquals("A",item.title.author);assertEquals(Shelf.BLACK,item.title.edition);
        assertEquals("1–2",item.title.volumes);
    }
    @Test public void missingNumbersAndSmallTextNeedReview(){
        List<Suggestion> rows=suggest(Arrays.asList(spine("Death Note Black Edition III",0,95),
            spine("Death Note",1,96),spine("Dune",2,94),
            new Line("Frank Herbert",93,new Rect(179,580,207,803))));
        assertEquals("3",rows.get(0).title.volumes);
        assertTrue(rows.get(1).needsVolumes);assertFalse(rows.get(1).checked);
        assertTrue(rows.get(2).checked);assertFalse(rows.get(3).checked);
    }

    @Test public void alignedWordsAndAdjacentSpines(){
        List<SceneText.Box> boxes=new ArrayList<>(Arrays.asList(
            new SceneText.Box(42,130,0,1,100,24),
            new SceneText.Box(43,246,0,1,110,24),
            new SceneText.Box(78,130,0,1,100,24)));
        List<SceneText.Box> merged=SceneText.joinWords(boxes);
        assertEquals(2,merged.size());
        assertEquals(221,merged.get(0).length,1);
        assertEquals(78,merged.get(1).x,1);
    }
    @Test public void noiseAndCreditsDoNotBecomeTitles(){
        SceneText.Box title=new SceneText.Box(38,150,0,1,200,30);
        SceneText.Box author=new SceneText.Box(56,150,0,1,125,18);
        List<Suggestion> results=fromPhoto(Arrays.asList(
            new SceneText.Hit(title,"A Winter Night EGMONT",.98f,true),
            new SceneText.Hit(author,"Smaller Byline",.99f,true),
            new SceneText.Hit(new SceneText.Box(133,180,0,1,230,30),"Autor: Some Person",.98f,true),
            new SceneText.Hit(new SceneText.Box(195,180,0,1,230,30),"qeIN UAN VA",.61f,false),
            new SceneText.Hit(new SceneText.Box(240,180,0,1,230,30),"THIRD EDITION",.99f,false)));
        assertEquals(1,results.size());
        assertEquals("A Winter Night",results.get(0).title.name);
    }
    @Test public void inferredRunIsPrefilledAndEditable()throws Exception{
        List<Line> lines=new ArrayList<>();
        for(int i=0;i<6;i++)lines.add(spine("A Winter Night",i,99));
        for(int i:new int[]{0,2,4,5})lines.add(new Line(Integer.toString(i+1),99,new Rect(i*80+22,750,i*80+44,774)));
        Suggestion row=suggest(lines).get(0);
        assertEquals(6,row.occurrences);assertEquals("1, 3, 5–6",row.observed);
        assertEquals("1–6",row.title.volumes);assertTrue(row.estimated);assertFalse(row.checked);
        ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a=controller.get();
        ScanReview review=new ScanReview();a.scan=review;
        row.preview=android.graphics.Bitmap.createBitmap(436,48,android.graphics.Bitmap.Config.ARGB_8888);
        row.preview.eraseColor(Art.GREEN);
        review.prepare(Arrays.asList(row),a.db.all());review.show(a);
        ShelfTest screen=new ShelfTest();screen.a=a;screen.snap("range");
        assertNotNull(CatalogTest.find(a.root,"Vol. 1–6"));
        review.edit(a,0);assertEquals("1–6",MainActivity.value(a.volumes));a.cancel();
        CatalogTest.find(a.root,"Adjust range").performClick();
        ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_NEUTRAL).performClick();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertTrue(row.checked);assertEquals("1, 3, 5–6",row.title.volumes);assertEquals(0,a.db.all().size());
        controller.pause().stop().destroy();
        lines.add(spine("A Winter Night 12",6,97));
        assertFalse(suggest(lines).get(0).estimated);
    }
    @Test public void pasteListIsStaged(){
        List<Suggestion> items=parseList("Reading | 1-3, 6\nThe City\nOther series | 12–14");
        assertEquals("1–3, 6",items.get(0).title.volumes);
        assertFalse(items.get(1).title.manga());
        assertEquals("12–14",items.get(2).title.volumes);
        for(String bad:new String[]{"", "Example | 9-1", "Title | ??", "| 3", "The City | 2 | 4"}){
            try{parseList(bad);fail(bad);}catch(IllegalArgumentException expected){}
        }
    }
    @Test public void menuListReviewAndMerge()throws Exception{
        ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a=controller.get();
        Title old=new Title();old.name="My Series";old.language="German";old.volumes="1–2";a.db.save(old,null);
        a.menu();
        ShadowAlertDialog.getLatestAlertDialog().getListView().performItemClick(null,3,3);
        android.app.AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();
        java.util.ArrayDeque<android.view.View> views=new java.util.ArrayDeque<>();
        views.add(d.getWindow().getDecorView());
        while(!views.isEmpty()){
            android.view.View v=views.remove();
            if(v instanceof android.widget.EditText){
                ((android.widget.EditText)v).setText("My Series | 1-6\nNew Series | 5-7");break;
            }
            if(v instanceof android.view.ViewGroup){
                android.view.ViewGroup group=(android.view.ViewGroup)v;
                for(int i=0;i<group.getChildCount();i++)views.add(group.getChildAt(i));
            }
        }
        d.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        assertNotNull(a.scan);assertEquals(1,a.db.all().size());
        assertEquals("German",a.scan.rows.get(0).title.language);
        assertEquals("1–2",a.db.all().get(0).volumes);
        ShelfTest screen=new ShelfTest();screen.a=a;screen.snap("paste");
        CatalogTest.find(a.root,"Save 2").performClick();
        assertEquals(2,a.db.all().size());assertEquals("1–6",a.db.all().get(1).volumes);
        controller.pause().stop().destroy();
    }
    @Test public void fillRunsWithoutNumbersAndWithOneAnchor(){
        List<Line> lines=new ArrayList<>();
        for(int i=0;i<5;i++)lines.add(spine("A Winter Night",i,99));
        Suggestion row=suggest(lines).get(0);
        assertEquals("1–5",row.title.volumes);assertTrue(row.estimated);assertFalse(row.checked);
        assertFalse(row.needsVolumes);
        lines.set(0,spine("A Winter Night 5",0,99));
        row=suggest(lines).get(0);
        assertEquals("1–5",row.title.volumes);assertEquals("5",row.observed);
        lines.set(0,spine("A Winter Night 9",0,99));
        row=suggest(lines).get(0);
        assertEquals("9–13",row.title.volumes);
        assertFalse(row.checked);
    }
    @Test public void descendingAndNonConsecutive(){
        List<Line> lines=Arrays.asList(spine("Example 7",0,98),spine("Example",1,98),
            spine("Example 5",2,98),spine("Example",3,98));
        Suggestion row=suggest(lines).get(0);
        assertEquals("4–7",row.title.volumes);assertTrue(row.estimated);
        assertEquals("5, 7",row.observed);
        lines.set(2,spine("Example 3",2,98));
        row=suggest(lines).get(0);
        assertEquals("3, 7",row.title.volumes);assertFalse(row.estimated);assertFalse(row.checked);
        row=suggest(Arrays.asList(spine("Example 2",0,99),spine("Example 5",1,99))).get(0);
        assertEquals("2, 5",row.title.volumes);
    }
    @Test public void pairedVolumesAndSingleBooks(){
        List<Line> lines=new ArrayList<>();
        for(int i=0;i<6;i++)lines.add(spine("Death Note Black Edition",i,99));
        Suggestion row=suggest(lines).get(0);
        assertEquals("1–6",row.title.volumes);assertEquals(6,row.title.count());
        assertTrue(row.title.label().contains("1–12"));
        lines.add(spine("Death Note Black Edition",6,99));
        row=suggest(lines).get(0);
        assertTrue(row.needsVolumes);assertFalse(row.checked);
        assertFalse(suggest(Collections.singletonList(spine("Dune",0,99))).get(0).title.manga());
        for(int[] pair:new int[][]{{0,3},{1,0},{99999,2},{2,6}}){
            try{Suggestion.range(pair[0],pair[1],Shelf.BLACK);fail();}catch(IllegalArgumentException expected){}
        }
    }
    @Test public void physicalPositionMatters(){
        List<Line> lines=Arrays.asList(spine("Echoes",0,99),new Line("Echoes",98,new Rect(10,600,65,880)));
        Suggestion row=suggest(lines).get(0);
        assertEquals(1,row.occurrences);assertFalse(row.title.manga());
        lines=Arrays.asList(new Line("Series 6",98,new Rect(8,50,268,75)),
                new Line("Series 4",98,new Rect(12,150,272,175)),
                new Line("Series",98,new Rect(6,100,266,125)));
        assertEquals("4–6",suggest(lines).get(0).title.volumes);
    }
    @Test public void matchingArtworkCanRecoverMissingTitles(){
        int width=300,height=240;
        int[] pixels=new int[width*height];
        Random rng=new Random(14);
        for(int y=40;y<200;y++)for(int x=20;x<60;x++){
            int gray=rng.nextInt(195)+40;
            for(int offset:new int[]{0,65,130})
                pixels[y*width+x+offset]=0xff000000|(gray-offset/10)*0x10101;
        }
        SceneText reader=new SceneText(pixels,width,height,()->false);
        SceneText.Box seed=new SceneText.Box(40,120,0,1,160,40);
        SceneText.Hit hit=new SceneText.Hit(seed,"My Series",.99f,false);
        List<Suggestion> rows=fromPhoto(Collections.singletonList(hit),reader);
        assertEquals(1,rows.size());assertEquals(3,rows.get(0).occurrences);
        assertEquals("1–3",rows.get(0).title.volumes);
        Arrays.fill(pixels,0xffeeeeee);
        assertNull(reader.adjacent(seed,1,0));
    }
    @Test public void adjustAndRescanExistingSeries(){
        ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a=controller.get();
        Title old=new Title();old.name="New World";old.language="German";old.volumes="1–4";
        old.status=1;a.db.save(old,null);
        List<Line> lines=new ArrayList<>();
        for(int i=0;i<4;i++)lines.add(spine("New World",i,99));
        ScanReview review=new ScanReview();a.scan=review;
        review.prepare(suggest(lines),a.db.all());review.show(a);
        assertNotNull(CatalogTest.find(a.root,"Already on your shelf"));
        CatalogTest.find(a.root,"Adjust range").performClick();
        android.app.AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();
        android.view.View form=dialog.getWindow().getDecorView();
        CatalogTest.find(form,"1").setText("5");
        assertNotNull(CatalogTest.find(form,"Volumes 5–8"));
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        assertNotNull(CatalogTest.find(a.root,"Add vol. 5–8 to your series"));
        assertEquals("1–4",a.db.all().get(0).volumes);
        CatalogTest.find(a.root,"Save 1").performClick();
        assertEquals(1,a.db.all().size());
        Title updated=a.db.all().get(0);
        assertEquals("1–8",updated.volumes);assertEquals("German",updated.language);
        assertEquals(1,updated.status);
        assertTrue(ScanReview.check(review.rows.get(0).title,a.db.all()).blocked);
        controller.pause().stop().destroy();
    }
}

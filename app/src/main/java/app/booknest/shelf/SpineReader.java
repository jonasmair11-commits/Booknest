package app.booknest.shelf;

import android.graphics.Rect;
import java.util.*;
import java.util.regex.*;
import static app.booknest.shelf.Shelf.Title;

/** Converts text at different orientations back to one set of editable suggestions. */
final class SpineReader {
    private static final Pattern END=Pattern.compile(
        "(?i)^(.+?)(?:\\s*[-–·:,.]?\\s*(?:vol(?:ume)?|band|bd|nr|book|buch|#)\\.?\\s*|\\s+)([0-9]{1,3})$");
    private static final Pattern NUMBER=Pattern.compile("(?i)^(?:(?:vol(?:ume)?|band|bd|nr|#)\\.?\\s*)?([0-9]{1,3})$");
    private static final Pattern BLACK_ROMAN=Pattern.compile("(?i)^(death\\s*note(?:\\s+black edition)?)\\s+(I|II|III|IV|V|VI)$");
    private static final String PUBLISHERS="viz|viz media|carlsen|carlsen manga|tokyopop|egmont|manga cult|altraverse|yen press|penguin|kodansha|panini manga|manga mania|viz signature|hayabusa|kaze|crunchyroll|dark horse|heyne|goldmann|fischer|droemer|shonen jump|shonen jump advanced|manga|roman|a novel|black edition";

    static final class Line {
        final String text;
        final float score;
        final Rect box;
        Line(String text,float score,Rect box){
            this.text=text.replaceAll("\\s+"," ").replaceAll("^[|•·\\s]+|[|•·\\s]+$","");
            this.score=score;this.box=box;
        }
        // Opposite reading directions often see the same line upside down.
        boolean overlaps(Line other){
            Rect r=new Rect(box);
            if(!r.intersect(other.box))return false;
            return r.width()*r.height()>.55*Math.min(box.width()*box.height(),other.box.width()*other.box.height());
        }
        int distanceAlongSpine(Line part){
            boolean vertical=box.height()>box.width();
            int dx=Math.abs(part.box.centerX()-box.centerX());
            int dy=Math.abs(part.box.centerY()-box.centerY());
            int across=vertical?dx:dy, along=vertical?dy:dx;
            int thickness=Math.min(box.width(),box.height());
            int length=Math.max(box.width(),box.height());
            if(across>thickness*.65 || along>length*.5+thickness*9)return Integer.MAX_VALUE;
            return across*4+along-length/2;
        }
    }

    static final class Suggestion {
        Title title=new Title();
        byte[] cover;
        boolean checked;
        boolean uncertain,needsVolumes;
        Catalog.Results alternatives;
        String lookupNote="";
        Suggestion(){}
        Suggestion(Title t,boolean unsure){title=t;checked=!unsure;uncertain=unsure;}
    }

    private static boolean plausible(String text){
        String n=TitleMatch.normalize(text);
        if(n.equals("1984"))return true;
        if(n.matches(PUBLISHERS)||n.startsWith("isbn")||text.length()>160)return false;
        int letters=n.replaceAll("[^\\p{L}]","").length();
        return letters>=3&&letters*2>=text.length()&&!n.matches("(?:[a-z] )+[a-z]");
    }

    static List<Suggestion> suggest(List<Line> lines){
        List<Line> ranked=new ArrayList<>(lines);
        ranked.sort((x,y)->Float.compare(y.score,x.score));
        List<Line> kept=new ArrayList<>(),titles=new ArrayList<>(),parts=new ArrayList<>();
        for(Line line:ranked){
            if(line.score<43||line.text.isEmpty()||line.box.isEmpty())continue;
            boolean part=NUMBER.matcher(line.text).matches()||line.text.equalsIgnoreCase(Shelf.BLACK);
            if(!part&&!plausible(line.text))continue;
            boolean seen=false;
            for(Line old:kept)if(old.overlaps(line)){seen=true;break;}
            if(seen)continue;
            kept.add(line);
            (part?parts:titles).add(line);
            if(kept.size()>=160)break;
        }
        Map<Line,String> numbers=new HashMap<>();
        Set<Line> black=new HashSet<>();
        for(Line part:parts){
            Line nearest=null;
            int best=Integer.MAX_VALUE;
            for(Line line:titles){
                int distance=line.distanceAlongSpine(part);
                if(distance<best){nearest=line;best=distance;}
            }
            if(nearest==null)continue;
            Matcher n=NUMBER.matcher(part.text);
            if(n.matches())numbers.putIfAbsent(nearest,n.group(1));
            else black.add(nearest);
        }
        // A smaller line along the same spine is often an author or imprint.
        // Leave it available for review without selecting it automatically.
        Set<Line> secondary=new HashSet<>();
        for(Line line:titles){
            for(Line other:titles){
                if(other==line||other.score<75||other.distanceAlongSpine(line)==Integer.MAX_VALUE)continue;
                int size=Math.min(line.box.width(),line.box.height());
                if(size*1.35<Math.min(other.box.width(),other.box.height()))secondary.add(line);
            }
        }
        Map<String,Suggestion> rows=new LinkedHashMap<>();
        titles.sort(Comparator.comparingInt(l->l.box.left));
        for(Line line:titles){
            Title t=new Title();t.name=line.text;
            Matcher roman=BLACK_ROMAN.matcher(t.name);
            if(roman.matches()){
                int number=Arrays.asList("I","II","III","IV","V","VI").indexOf(roman.group(2).toUpperCase(Locale.ROOT))+1;
                t.name=roman.group(1)+" "+number;
            }
            Matcher m=END.matcher(t.name);
            String volume=numbers.get(line);
            boolean inferred=volume!=null;
            if(m.matches()&&plausible(m.group(1))&&!t.name.matches("(?i)Fahrenheit 451|Catch 22|Station 11")){
                t.name=m.group(1).trim();volume=m.group(2);inferred=false;
            }
            if(Shelf.deathNote(t.name)){
                if(black.contains(line)||TitleMatch.normalize(t.name).contains("black edition"))t.edition=Shelf.BLACK;
                t.name="Death Note";
            }
            if(volume!=null)t.volumes=String.valueOf(Integer.parseInt(volume));
            boolean unsure=line.score<78||inferred||secondary.contains(line);
            if(!t.volumes.isEmpty()){
                try{Shelf.physical(t.volumes,t.edition);}
                catch(IllegalArgumentException ex){unsure=true;t.volumes="";}
            }
            if(t.volumes.isEmpty()&&Shelf.deathNote(t.name))unsure=true;
            String id=t.nameKey()+"|"+t.edition;
            Suggestion old=rows.get(id);
            if(old==null)rows.put(id,new Suggestion(t,unsure));
            else if(!t.volumes.isEmpty()){
                old.title.volumes=old.title.volumes.isEmpty()?t.volumes:
                    Shelf.compact(Shelf.parse(old.title.volumes+","+t.volumes));
                old.uncertain|=unsure;old.checked=!old.uncertain;
            }
            if(rows.size()>=40)break;
        }
        for(Suggestion row:rows.values())
            row.needsVolumes=Shelf.deathNote(row.title.name)&&row.title.volumes.isEmpty();
        return new ArrayList<>(rows.values());
    }
}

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
        SceneText.Hit source;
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
            if(across>thickness*.65 || along>length*.5+thickness*16)return Integer.MAX_VALUE;
            return across*4+along-length/2;
        }
    }

    static final class Suggestion {
        Title title=new Title();
        byte[] cover;
        android.graphics.Bitmap preview;
        SceneText.Hit source;
        int occurrences=1;
        String observed="";
        boolean estimated;
        private final List<String> readings=new ArrayList<>();
        private final List<Rect> positions=new ArrayList<>();

        // Repeated text on one spine (e.g. at the top and bottom) is one copy.
        // Keep the readings in physical order, including for stacked books.
        void addReading(Line line,String number){
            Rect box=line.box;
            boolean upright=box.height()>box.width();
            int pos=upright?box.centerX():box.centerY(),index=0;
            for(int i=0;i<positions.size();i++){
                Rect old=positions.get(i);
                int prior=upright?old.centerX():old.centerY();
                int thickness=upright?Math.min(box.width(),old.width()):Math.min(box.height(),old.height());
                if(upright==(old.height()>old.width())&&Math.abs(pos-prior)<thickness*.64){
                    if(readings.get(i).isEmpty())readings.set(i,number);
                    return;
                }
                if(prior<pos)index++;
            }
            positions.add(index,box);
            readings.add(index,number);
            occurrences=readings.size();
        }

        // Estimate only when the numbers we can read all fit the same run.
        // Count physical copies, including for paired editions.
        void fillVolumes(){
            observed=title.volumes;
            if(occurrences<2)return;
            if(!observed.isEmpty()&&title.count()>=occurrences)return;
            int best=0;
            for(int direction:new int[]{1,-1}){
                int first=0;
                boolean fits=true;
                for(int i=0;i<readings.size();i++){
                    String number=readings.get(i);
                    if(number.isEmpty())continue;
                    int start=Integer.parseInt(number)-direction*i;
                    if(start<1||(first!=0&&start!=first)){fits=false;break;}
                    first=start;
                }
                if(!fits)continue;
                int low=first==0?1:Math.min(first,first+direction*(occurrences-1));
                if(low<1)continue;
                if(best==0||low==1)best=low;
            }
            if(best>0){
                try{
                    title.volumes=range(best,occurrences,title.edition);
                    estimated=true;
                }catch(IllegalArgumentException ignored){/* Keep only verified numbers. */}
            }
            uncertain=true;checked=false;
        }

        static String range(int first,int count,String edition){
            if(first<1||first>99999||count<1||count>99999||first+count-1>99999)
                throw new IllegalArgumentException();
            String numbers=count==1?String.valueOf(first):first+"–"+(first+count-1);
            Shelf.physical(numbers,edition);
            return numbers;
        }
        boolean checked;
        boolean uncertain,needsVolumes,unconfirmed;
        Catalog.Results alternatives;
        String lookupNote="";
        Suggestion(){}
        Suggestion(Title t,boolean unsure){title=t;checked=!unsure;uncertain=unsure;}
    }

    // Keep numbers independent of the title direction. A volume badge may be
    // upright even if the adjacent title reads from the bottom of the spine.
    static List<Suggestion> fromPhoto(List<SceneText.Hit> hits){
        return fromPhoto(hits,null);
    }

    static List<Suggestion> fromPhoto(List<SceneText.Hit> hits,SceneText reader){
        List<Line> lines=new ArrayList<>();
        for(SceneText.Hit hit:hits){
            SceneText.Box b=hit.box;
            String name=hit.text.replaceAll("\\s+"," ").trim()
                .replaceFirst("(?i)^(egmont|carlsen|tokyopop|viz media)\\s+","")
                .replaceFirst("(?i)(?:egmont|tokyopop|\\s+carlsen|\\s+viz media)$","")
                .replaceAll("^[*|•\\s]+|[*|•\\s]+$","");
            if(name.isEmpty()||name.length()>160)continue;
            boolean number=NUMBER.matcher(name).matches();
            float confidence=hit.score*100;
            if(confidence<(number?88:84))continue;
            if(!number){
                if(b.length<b.thick*1.52||b.thick<8)continue;
                if(name.matches("(?i)^(autor(?:in)?|author|story|art|illustration|zeichner|original|manga)(?:\\s*[:：]| by ).*"))continue;
                if(name.matches("(?i)^(?:written by|illustrated by|art by|by|geschrieben von|zeichnungen von)\\s+.+"))continue;
                String key=TitleMatch.normalize(name);
                if(key.matches("(?:first |second |third |fourth |fifth |[0-9]+ )?edition|press|addison|wesley|original|novel|tome|band|vol|volume|book|the|and|der|das|die|und|trophy|harper trophy"))continue;
                if(key.endsWith(" publishing")||key.endsWith(" verlag"))continue;
                if(key.length()<=3&&confidence<97)continue;
                if(name.matches(".*[a-z][A-Z][a-z]+[A-Z].*")&&confidence<93)continue;
            }
            int hw=(int)Math.round((b.vertical?b.thick:b.length)/2);
            int hh=(int)Math.round((b.vertical?b.length:b.thick)/2);
            int x=(int)Math.round(b.x),y=(int)Math.round(b.y);
            Line line=new Line(name,confidence,new Rect(x-hw,y-hh,x+hw,y+hh));
            line.source=hit;lines.add(line);
        }
        // Titles are normally the largest line on a spine. Suppress small
        // parallel bylines, logo fragments and publisher text next to them.
        List<Line> filtered=new ArrayList<>();
        Map<String,Integer> bylines=new HashMap<>();
        for(Line line:lines){
            SceneText.Box box=line.source.box;
            if(NUMBER.matcher(line.text).matches()||line.text.equalsIgnoreCase(Shelf.BLACK)){
                filtered.add(line);continue;
            }
            boolean small=false;
            for(Line other:lines){
                SceneText.Box ref=other.source.box;
                if(other==line||ref.length<ref.thick*2.7||other.score<88)continue;
                if(Math.abs(ref.offset(box))>ref.thick*.79)continue;
                if(ref.length<box.length*1.33||ref.area()<box.area()*1.95)continue;
                if(Math.abs(ref.along(box))<ref.length/2+ref.thick*11){small=true;break;}
            }
            if(!small)filtered.add(line);
            else bylines.merge(line.text,1,Integer::sum);
        }
        filtered.removeIf(line->bylines.getOrDefault(line.text,0)>=2);
        if(reader!=null)recoverSpines(filtered,reader);
        return suggest(filtered);
    }

    private static void recoverSpines(List<Line> lines,SceneText reader){
        List<Line> seeds=new ArrayList<>(lines);
        seeds.sort((a,b)->Double.compare(b.source.box.area(),a.source.box.area()));
        int attempts=0;
        for(Line seed:seeds){
            if(seed.score<93||seed.text.length()<4||!plausible(seed.text)
                ||END.matcher(seed.text).matches()||seed.text.equalsIgnoreCase(Shelf.BLACK))continue;
            for(int direction:new int[]{-1,1}){
                SceneText.Box box=seed.source.box;
                double pitch=0;
                while(attempts++<100){
                    SceneText.Box adjacent=reader.adjacent(box,direction,pitch);
                    if(adjacent==null)break;
                    boolean occupied=false;
                    for(Line line:lines){
                        SceneText.Box other=line.source.box;
                        if(NUMBER.matcher(line.text).matches())continue;
                        if(Math.abs(adjacent.offset(other))<adjacent.thick*.87
                            &&Math.abs(adjacent.along(other))<adjacent.length*.55){
                            occupied=true;break;
                        }
                    }
                    if(occupied)break;
                    int x=(int)Math.round(adjacent.x),y=(int)Math.round(adjacent.y);
                    int hw=(int)Math.round(adjacent.thick/2),hh=(int)Math.round(adjacent.length/2);
                    Line match=new Line(seed.text,88,new Rect(x-hw,y-hh,x+hw,y+hh));
                    match.source=new SceneText.Hit(adjacent,seed.text,.88f,seed.source.reverse);
                    lines.add(match);
                    pitch=Math.abs(adjacent.x-box.x);
                    box=adjacent;
                }
            }
        }
    }

    static List<Suggestion> parseList(String input){
        List<Suggestion> rows=new ArrayList<>();
        int line=0;
        for(String raw:input.split("\\r?\\n")){
            line++;
            if(raw.trim().isEmpty())continue;
            if(rows.size()>=40)throw new IllegalArgumentException("Use up to 40 titles at a time.");
            String[] parts=raw.split("\\|",-1);
            Title t=new Title();t.name=parts[0].trim();
            if(t.name.isEmpty()||t.name.length()>160||parts.length>2)
                throw new IllegalArgumentException("Check the title on line "+line+".");
            if(parts.length==2){
                String numbers=parts[1].trim();
                try{
                    if(numbers.length()>2000)throw new IllegalArgumentException();
                    t.volumes=Shelf.compact(Shelf.parse(numbers));
                    if(t.volumes.length()>2000)throw new IllegalArgumentException();
                }catch(IllegalArgumentException ex){
                    throw new IllegalArgumentException("Check the volume numbers on line "+line+".");
                }
            }
            rows.add(new Suggestion(t,false));
        }
        if(rows.isEmpty())throw new IllegalArgumentException("Enter at least one title.");
        return rows;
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
            if(line.score<84||line.text.isEmpty()||line.box.isEmpty())continue;
            boolean part=NUMBER.matcher(line.text).matches()||line.text.equalsIgnoreCase(Shelf.BLACK);
            if(!part&&!plausible(line.text))continue;
            boolean seen=false;
            for(Line old:(part?parts:titles))if(old.overlaps(line)){seen=true;break;}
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
            if(n.matches()){
                if(!n.group(1).equals("0"))numbers.putIfAbsent(nearest,n.group(1));
            }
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
            boolean unsure=line.score<93||inferred||secondary.contains(line);
            if(!t.volumes.isEmpty()){
                try{Shelf.physical(t.volumes,t.edition);}
                catch(IllegalArgumentException ex){unsure=true;t.volumes="";}
            }
            if(t.volumes.isEmpty()&&Shelf.deathNote(t.name))unsure=true;
            String id=t.nameKey()+"|"+t.edition;
            String reading=t.volumes;
            Suggestion old=rows.get(id);
            if(old==null){
                old=new Suggestion(t,unsure);old.source=line.source;
                rows.put(id,old);
            }else{
                if(!t.volumes.isEmpty())old.title.volumes=old.title.volumes.isEmpty()?t.volumes:
                    Shelf.compact(Shelf.parse(old.title.volumes+","+t.volumes));
                if(old.source!=null&&line.source!=null&&line.source.score>old.source.score){
                    old.source=line.source;old.title.name=t.name;
                }
                old.uncertain|=unsure;old.checked=!old.uncertain;
            }
            old.addReading(line,reading);
            if(rows.size()>=40)break;
        }
        for(Suggestion row:rows.values()){
            row.fillVolumes();
            row.needsVolumes=(row.occurrences>1||Shelf.deathNote(row.title.name))&&row.title.volumes.isEmpty();
            if(row.needsVolumes||(row.occurrences>1&&row.title.count()!=row.occurrences)){
                row.uncertain=true;row.checked=false;
            }
        }
        return new ArrayList<>(rows.values());
    }
}

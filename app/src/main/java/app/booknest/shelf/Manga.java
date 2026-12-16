package app.booknest.shelf;

import org.json.*;
import java.util.*;
import java.util.regex.Pattern;

// MangaDex returns series; an ISBN belongs to a particular printed edition.
final class Manga {
    static final String API="https://api.mangadex.org/manga?title=";
    static final String COVERS="https://uploads.mangadex.org/covers/";
    private static final String DOUJINSHI="b13b2a48-c720-44a9-9c77-39c9979373fb";
    private static final Pattern ARTICLE=Pattern.compile("(^| )the(?= |$)");
    private static final Pattern VOLUME=Pattern.compile(" (?:vol|volume|band|tome) [0-9]+(?: manga)?$");
    private static final Pattern ID=Pattern.compile("[a-fA-F0-9-]{36}");
    private Manga(){}

    static String url(String query){
        return API+Catalog.encode(query)+"&limit=50&order%5BfollowedCount%5D=desc"
            +"&includes%5B%5D=author&includes%5B%5D=cover_art&excludedTags%5B%5D="+DOUJINSHI;
    }
    static String query(String input){
        String normalized=TitleMatch.normalize(input.replace("×"," x "));
        String title=VOLUME.matcher(normalized).replaceFirst("").replaceFirst("^manga | manga$","").trim();
        if(Shelf.deathNote(title)&&title.startsWith("death"))return "death note";
        return title.isEmpty()?normalized:title;
    }
    private static String words(String raw){
        return ARTICLE.matcher(query(raw)).replaceAll(" ").replaceAll(" +"," ").trim();
    }
    static String shorter(String text){
        String[] parts=words(text).split(" ");
        String first=parts[0];
        if(text.trim().isEmpty()||first.isEmpty())return "";
        if(parts.length>1)return first+" "+parts[1].substring(0,parts[1].offsetByCodePoints(0,1));
        int count=first.codePointCount(0,first.length());
        if(count<4)return "";
        return first.substring(0,first.offsetByCodePoints(0,Math.min(3,(count+1)/2)));
    }
    static double similarity(String input,String label){
        if(label.isEmpty())return 0;
        if(query(input).equals(query(label)))return 1;
        String q=words(input),t=words(label);
        if(t.isEmpty()||q.isEmpty())return 0;
        if(q.equals(t))return .99;
        if(q.replace(" ","").equals(t.replace(" ","")))return .98;
        if(t.startsWith(q))return .82+.15*q.length()/t.length();
        if((" "+t).contains(" "+q))return .78;
        // Generic words such as "in the shadows" should not swamp the distinctive
        // series name. Require a close match for the first meaningful token.
        String anchor=q.split(" ")[0];
        if(anchor.length()>=4){
            boolean found=false;
            for(String token:t.split(" ")){
                if(token.startsWith(anchor)||TitleMatch.distance(anchor,token)<=Math.max(1,anchor.length()/4)){
                    found=true;break;
                }
            }
            if(!found)return 0;
        }
        double full=1-TitleMatch.distance(q,t)/(double)Math.max(q.length(),t.length());
        return Math.max(full,TitleMatch.score(q,t)*.95);
    }
    private static String value(JSONObject obj,String key){
        return obj==null||obj.isNull(key)?"":obj.optString(key,"").trim();
    }
    private static String cut(String s,int n){return s.length()>n?s.substring(0,n):s;}
    private static void names(JSONObject titles,Map<String,String> labels){
        if(titles==null)return;
        Iterator<String> keys=titles.keys();
        while(keys.hasNext()){
            String language=keys.next(),title=cut(value(titles,language),160);
            if(!title.isEmpty())labels.putIfAbsent(title,language);
        }
    }
    static Catalog.Book parse(JSONObject record,String input){
        if(record==null||!"manga".equals(value(record,"type")))return null;
        String id=value(record,"id");
        JSONObject attr=record.optJSONObject("attributes");
        if(attr==null||!ID.matcher(id).matches()||value(attr,"contentRating").equals("pornographic"))return null;
        Map<String,String> labels=new LinkedHashMap<>();
        names(attr.optJSONObject("title"),labels);
        String original=labels.isEmpty()?"":labels.keySet().iterator().next();
        JSONArray alternatives=attr.optJSONArray("altTitles");
        if(alternatives!=null)for(int i=0;i<alternatives.length();i++)names(alternatives.optJSONObject(i),labels);
        if(labels.isEmpty())return null;
        String english="",best="";
        double score=0;
        for(Map.Entry<String,String> item:labels.entrySet()){
            String label=item.getKey();
            if(item.getValue().equals("en")&&english.isEmpty())english=label;
            double candidate=similarity(input,label);
            if(candidate>score){best=label;score=candidate;}
        }
        if(score<.62)return null;
        Catalog.Book book=new Catalog.Book();
        book.series=true;book.work="mangadex:"+id;
        book.score=score;
        // Use the canonical English name for English queries, keeping an exact
        // original-language title when the reader explicitly entered it.
        book.title=!english.isEmpty()&&similarity(input,english)>=score-.03?english:best;
        if(score<1&&!english.isEmpty()&&similarity(input,english)>=.8)book.title=english;
        if(!original.isEmpty()&&query(original).equals(input)&&!query(book.title).equals(input))book.title=original;
        book.alternate=original.equals(book.title)?(english.equals(book.title)?"":english):original;
        String year=value(attr,"year");
        book.detail=year.isEmpty()?"Series":"Series · "+year;
        String volumes=value(attr,"lastVolume");
        if("completed".equals(value(attr,"status"))&&volumes.matches("[1-9][0-9]{0,3}")){
            book.total=Integer.parseInt(volumes);
            book.detail+=" · "+volumes+" vol.";
        }
        JSONObject descriptions=attr.optJSONObject("description");
        String description=value(descriptions,"en");
        if(description.isEmpty())description=value(descriptions,value(attr,"originalLanguage"));
        book.description=cut(description.replace("\r\n","\n").replaceAll("\\[([^\\]]+)\\]\\(https?://[^)]+\\)","$1"),12000);
        Set<String> authors=new LinkedHashSet<>();
        JSONArray relations=record.optJSONArray("relationships");
        if(relations!=null)for(int i=0;i<relations.length();i++){
            JSONObject rel=relations.optJSONObject(i);
            if(rel==null)continue;
            JSONObject fields=rel.optJSONObject("attributes");
            if(value(rel,"type").equals("author")){
                String author=value(fields,"name");
                if(!author.isEmpty())authors.add(author);
            }else if(value(rel,"type").equals("cover_art")){
                String file=value(fields,"fileName");
                if(file.matches("[a-zA-Z0-9_-]+\\.(?:jpg|jpeg|png|webp)"))
                    book.coverUrl=COVERS+id+"/"+file+".256.jpg";
            }
        }
        book.author=cut(String.join(", ",authors),160);
        return book;
    }
}

package app.booknest.shelf;

import android.os.SystemClock;
import android.text.Html;
import org.json.*;
import java.util.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CancellationException;

final class Catalog {
    static final String OPEN="https://openlibrary.org";
    static final String VOLUMES="https://www.googleapis.com/books/v1/volumes";
    static final String GOOGLE=VOLUMES+"?q=";
    static final String FIELDS="key,title,author_name,first_publish_year,cover_i,cover_edition_key,editions,editions.key,editions.title,editions.isbn,editions.cover_i,editions.publish_date,editions.publisher";
    static final long DAY=86400000L;
    static class Book {
        int total;
        String publisher="";
        String volumeId="",title="",author="",isbn="",description="",edition="",work="",detail="",coverUrl="";
        boolean google,series;
        String alternate="";
        double score;
        byte[] image;
        String source(){return series?"MangaDex":google?"Google Books":"Open Library";}
        String byline(){return author.isEmpty()?"Author unavailable":author;}
        boolean missing(){return (!series&&isbn.isEmpty())||author.isEmpty()||description.isEmpty()||image==null;}
    }
    static class Results {
        final ArrayList<Book> books=new ArrayList<>();
        boolean failed,limited;
        boolean certain(){return books.size()==1&&books.get(0).score==1;}
        void add(Book b){
            for(Book old:books){
                if(!b.isbn.isEmpty()&&equivalent(b.isbn,old.isbn))return;
                if(!b.work.isEmpty()&&b.work.equals(old.work))return;
                if(b.isbn.isEmpty()&&old.isbn.isEmpty()&&b.title.equalsIgnoreCase(old.title)
                        &&b.author.equalsIgnoreCase(old.author)&&b.detail.equals(old.detail))return;
            }
            books.add(b);
        }
    }

    interface Transport {byte[] request(String url,int maxBytes) throws IOException;}
    static class HttpError extends IOException {
        final int code;
        HttpError(int code){super("HTTP "+code);this.code=code;}
    }
    static final class Http implements Transport {
        private static long nextOpen;
        // Unauthenticated Open Library search and work requests share a one-per-second budget.
        private static synchronized void throttle(){
            long delay=nextOpen-SystemClock.elapsedRealtime();
            if(delay>0)try{Thread.sleep(delay);}catch(InterruptedException e){throw new CancellationException();}
            nextOpen=SystemClock.elapsedRealtime()+1050;
        }
        public byte[] request(String url,int maxBytes)throws IOException{
            if(url.startsWith(OPEN+"/"))throttle();
            HttpURLConnection conn=(HttpURLConnection)new URL(url).openConnection();
            conn.setConnectTimeout(4000);conn.setReadTimeout(5500);
            conn.setRequestProperty("User-Agent","Booknest/1.12 (Android personal collection)");
            try{
                int status=conn.getResponseCode();
                if(status!=200)throw new HttpError(status);
                try(InputStream stream=conn.getInputStream()){
                    ByteArrayOutputStream body=new ByteArrayOutputStream();
                    byte[] buf=new byte[8192];int count;
                    while((count=stream.read(buf))!=-1){
                        check();
                        if(body.size()+count>maxBytes)throw new IOException("Response too large");
                        body.write(buf,0,count);
                    }
                    return body.toByteArray();
                }
            }finally{conn.disconnect();}
        }
    }
    private final LookupCache cache;
    private final Transport network;
    private final String key;
    private volatile long googleBlocked,openBlocked,mangaBlocked;
    Catalog(LookupCache cache,String key,Transport network){
        this.cache=cache;this.network=network;this.key=key;
    }
    private static void check(){
        if(Thread.currentThread().isInterrupted())throw new CancellationException();
    }
    static String encode(String text){
        try{return URLEncoder.encode(text,"UTF-8");}
        catch(UnsupportedEncodingException impossible){throw new AssertionError(impossible);}
    }
    private JSONObject json(String url)throws IOException{
        check();
        byte[] data=cache.read(url);
        boolean google=url.startsWith(VOLUMES),manga=url.startsWith(Manga.API);
        boolean fresh=data==null;
        if(fresh){
            if(SystemClock.elapsedRealtime()<(manga?mangaBlocked:google?googleBlocked:openBlocked))throw new HttpError(429);
            // Cache keys are always credential-free. The optional key is used only for the Google request.
            String request=google&&!key.isEmpty()?url+(url.contains("?")?"&":"?")+"key="+encode(key):url;
            try{data=network.request(request,1600000);}
            catch(HttpError error){
                if(error.code==429||error.code==403){
                    if(manga)mangaBlocked=SystemClock.elapsedRealtime()+60000;
                    else if(google)googleBlocked=SystemClock.elapsedRealtime()+300000;
                    else openBlocked=SystemClock.elapsedRealtime()+60000;
                }
                throw error;
            }
        }
        try{
            JSONObject response=new JSONObject(new String(data,StandardCharsets.UTF_8));
            if(response.has("error"))throw new IOException("Request failed");
            boolean empty=false;
            if(manga){
                if(!"ok".equals(response.optString("result"))||response.optJSONArray("data")==null)
                    throw new IOException("Invalid manga response");
                empty=response.optJSONArray("data").length()==0;
            }else if(url.startsWith(GOOGLE)){
                if(!response.has("totalItems")&&!response.has("items"))throw new IOException("Invalid volume response");
                empty=response.optJSONArray("items")==null||response.optJSONArray("items").length()==0;
            }else if(url.startsWith(OPEN+"/search.json")){
                if(response.optJSONArray("docs")==null)throw new IOException("Invalid search response");
                empty=response.optJSONArray("docs").length()==0;
            }
            if(fresh)cache.put(url,data,empty?DAY/4:(manga||google||url.contains("search.json"))?7*DAY:30*DAY);
            return response;
        }catch(JSONException bad){throw new IOException("Unreadable metadata",bad);}
    }

    private static String str(JSONObject obj,String key){
        return obj==null||obj.isNull(key)?"":obj.optString(key,"").trim();
    }
    private static String limit(String val,int max){return val.length()>max?val.substring(0,max):val;}
    private static String first(String... values){
        for(String v:values)if(!v.isEmpty())return v;
        return "";
    }
    private static String firstItem(JSONObject obj,String key){
        if(obj==null)return "";
        JSONArray arr=obj.optJSONArray(key);
        return arr==null?str(obj,key):arr.optString(0,"").trim();
    }
    private static String authors(JSONArray items){
        if(items==null)return "";
        StringJoiner joined=new StringJoiner(", ");
        for(int i=0;i<items.length()&&i<10;i++){
            String name=items.optString(i,"").trim();
            if(!name.isEmpty()&&!name.equals("null"))joined.add(name);
        }
        return limit(joined.toString(),160);
    }
    static String isbn(JSONArray arr){
        if(arr==null)return "";
        String fallback="";
        for(int i=0;i<arr.length();i++){
            JSONObject obj=arr.optJSONObject(i);
            if(obj!=null&&!str(obj,"type").startsWith("ISBN"))continue;
            String value=(obj==null?arr.optString(i,""):str(obj,"identifier")).replaceAll("[\\s-]","").toUpperCase(Locale.ROOT);
            if(!Media.valid(value))continue;
            if(value.length()==13)return value;
            fallback=value;
        }
        return fallback;
    }
    static boolean equivalent(String a,String b){
        if(a.isEmpty()||b.isEmpty())return false;
        if(a.equals(b))return true;
        if(a.length()==b.length())return false;
        String longer=a.length()==13?a:b, shorter=a.length()==10?a:b;
        return longer.startsWith("978")&&shorter.length()==10&&longer.regionMatches(3,shorter,0,9);
    }
    private static String description(JSONObject obj){
        JSONObject nested=obj.optJSONObject("description");
        return limit((nested==null?str(obj,"description"):str(nested,"value")).replace("\r\n","\n"),12000);
    }
    private static String coverId(String id){
        return id.matches("[1-9][0-9]{0,12}")?"https://covers.openlibrary.org/b/id/"+id+"-M.jpg?default=false":"";
    }
    static Book openBook(JSONObject doc){
        Book b=new Book();
        JSONObject editions=doc.optJSONObject("editions");
        JSONArray docs=editions==null?null:editions.optJSONArray("docs");
        JSONObject edition=docs==null?null:docs.optJSONObject(0);
        b.work=str(doc,"key");
        b.edition=str(edition,"key");
        if(b.edition.isEmpty()&&!str(doc,"cover_edition_key").isEmpty())
            b.edition="/books/"+str(doc,"cover_edition_key");
        b.title=limit(first(str(doc,"title"),str(edition,"title")),160);
        b.author=authors(doc.optJSONArray("author_name"));
        // A work's top-level ISBN array can span hundreds of translations.
        // Pair the selected edition's identifier with its own artwork.
        if(edition!=null)b.isbn=isbn(edition.optJSONArray("isbn"));
        else if(doc.optJSONArray("isbn")!=null&&doc.optJSONArray("isbn").length()==1)b.isbn=isbn(doc.optJSONArray("isbn"));
        String publisher=firstItem(edition,"publisher");
        String year=first(firstItem(edition,"publish_date"),str(doc,"first_publish_year"));
        b.publisher=limit(publisher,120);
        b.detail=limit(publisher+(publisher.isEmpty()||year.isEmpty()?"":" · ")+year,100);
        b.coverUrl=first(coverId(str(edition,"cover_i")),coverId(str(doc,"cover_i")));
        b.description=description(doc);
        return b;
    }
    static Book googleBook(JSONObject obj){
        JSONObject info=obj.optJSONObject("volumeInfo");
        Book b=new Book();b.google=true;b.volumeId=str(obj,"id");
        if(info==null)return b;
        b.title=limit(str(info,"title"),160);
        b.author=authors(info.optJSONArray("authors"));
        b.isbn=isbn(info.optJSONArray("industryIdentifiers"));
        String publisher=str(info,"publisher"),year=limit(str(info,"publishedDate"),4);
        b.publisher=limit(publisher,120);
        b.detail=limit(publisher+(publisher.isEmpty()||year.isEmpty()?"":" · ")+year,100);
        String raw=description(info);
        b.description=raw.contains("<")?Html.fromHtml(raw,Html.FROM_HTML_MODE_COMPACT).toString().trim():raw;
        JSONObject pics=info.optJSONObject("imageLinks");
        String cover=first(str(pics,"thumbnail"),str(pics,"smallThumbnail")).replaceFirst("^http://","https://");
        if(cover.startsWith("https://books.google.com/")||cover.startsWith("https://books.googleusercontent.com/")
                ||cover.startsWith("https://books.googleapis.com/"))b.coverUrl=cover;
        return b;
    }
    private static String openUrl(String param,String q){
        return OPEN+"/search.json?"+param+"="+encode(q)+"&limit="+(param.equals("q")?18:8)+"&fields="+FIELDS;
    }
    private static String googleUrl(String q){return GOOGLE+encode(q)+"&maxResults=8";}
    private void collect(Results out,String url,String query,boolean byIsbn,boolean printedManga){
        boolean google=url.startsWith(GOOGLE);
        try{
            JSONArray docs=json(url).optJSONArray(google?"items":"docs");
            if(docs==null)return;
            for(int i=0;i<docs.length();i++){
                JSONObject doc=docs.optJSONObject(i);
                if(doc==null)continue;
                Book b=google?googleBook(doc):openBook(doc);
                if(b.title.isEmpty())continue;
                if(byIsbn){
                    if(google&&!equivalent(b.isbn,query))continue;
                    b.isbn=query;b.score=1;
                }else b.score=printedManga?Manga.similarity(query,b.title):TitleMatch.score(query,b.title);
                if(b.score>=.56)out.add(b);
            }
        }catch(IOException error){
            out.failed=true;
            if(error instanceof HttpError && (((HttpError)error).code==429||((HttpError)error).code==403))
                out.limited=true;
        }
    }
    private static double best(Results out){
        double result=0;
        for(Book b:out.books)result=Math.max(result,b.score);
        return result;
    }
    private void series(Results out,String term,String query){
        try{
            JSONArray data=json(Manga.url(term)).optJSONArray("data");
            for(int i=0;i<data.length();i++){
                check();
                Book book=Manga.parse(data.optJSONObject(i),query);
                if(book!=null)out.add(book);
            }
        }catch(IOException error){
            out.failed=true;
            if(error instanceof HttpError)out.limited=((HttpError)error).code==429;
        }
    }
    Results seriesOnly(String input){
        Results out=new Results();
        String query=Manga.query(input);
        if(query.isEmpty())return out;
        series(out,query,query);
        if(!out.failed&&best(out)<.78){
            String shorter=Manga.shorter(query);
            if(!shorter.isEmpty()&&!query.equals(shorter))series(out,shorter,query);
        }
        return ranked(out,50);
    }
    Results searchManga(String input){
        Results out=seriesOnly(input);
        if(out.books.isEmpty()){
            String query=Manga.query(input);
            // Preserve printed editions if MangaDex is unreachable or has no close series.
            Results print=search(query,false,true);
            print.failed|=out.failed;print.limited|=out.limited;
            return print;
        }
        return out;
    }
    private Results ranked(Results out,int limit){
        out.books.sort((a,b)->Double.compare(b.score,a.score));
        if(out.books.size()>limit)out.books.subList(limit,out.books.size()).clear();
        return out;
    }
    Results search(String input,boolean byIsbn){return search(input,byIsbn,false);}
    private Results search(String input,boolean byIsbn,boolean printedManga){
        Results out=new Results();
        String query=byIsbn?input:TitleMatch.normalize(input);
        if(query.isEmpty())return out;
        collect(out,openUrl(byIsbn?"isbn":"title",query),query,byIsbn,printedManga);
        if(!byIsbn&&!out.failed&&best(out)<.97){
            String broad=TitleMatch.broaden(query);
            if(!broad.isEmpty())collect(out,openUrl("q",broad),query,false,printedManga);
        }
        if(best(out)<.80)collect(out,googleUrl((byIsbn?"isbn:":"intitle:")+query),query,byIsbn,printedManga);
        return ranked(out,8);
    }

    byte[] cover(Book book){
        check();
        String url=book.coverUrl;
        if(url.isEmpty())return null;
        byte[] image=cache.read(url);
        if(image!=null)return image.length==0?null:image;
        try{
            image=Media.remoteCover(network.request(url,2000000));
            cache.put(url,image,30*DAY);
            return image;
        }catch(IOException error){
            if(error instanceof HttpError&&((HttpError)error).code==404)cache.put(url,new byte[0],DAY);
            return null;
        }
    }

    private void openDetails(Book book){
        if(book.description.isEmpty()&&book.work.matches("/works/OL[0-9]+W")){
            try{
                JSONObject work=json(OPEN+book.work+".json");
                String redirect=str(work,"location");
                if(redirect.matches("/works/OL[0-9]+W"))work=json(OPEN+redirect+".json");
                book.description=description(work);
            }catch(IOException ignored){}
        }
        if((book.isbn.isEmpty()||book.description.isEmpty()||book.coverUrl.isEmpty())
                &&book.edition.matches("/books/OL[0-9]+M")){
            try{
                JSONObject ed=json(OPEN+book.edition+".json");
                if(book.publisher.isEmpty())book.publisher=limit(firstItem(ed,"publishers"),120);
                if(book.isbn.isEmpty())book.isbn=first(isbn(ed.optJSONArray("isbn_13")),isbn(ed.optJSONArray("isbn_10")));
                if(book.description.isEmpty())book.description=description(ed);
                if(book.coverUrl.isEmpty())book.coverUrl=coverId(firstItem(ed,"covers"));
            }catch(IOException ignored){}
        }
        if(book.coverUrl.isEmpty()&&!book.isbn.isEmpty())
            book.coverUrl="https://covers.openlibrary.org/b/isbn/"+book.isbn+"-M.jpg?default=false";
    }
    private void googleDetails(Book b){
        if(!b.volumeId.matches("[A-Za-z0-9_-]{1,80}"))return;
        if(!b.coverUrl.isEmpty()&&!b.description.isEmpty()&&!b.isbn.isEmpty()&&!b.author.isEmpty())return;
        try{
            Book details=googleBook(json(VOLUMES+"/"+b.volumeId));
            if(!b.volumeId.equals(details.volumeId))return;
            b.publisher=first(b.publisher,details.publisher);
            b.isbn=first(b.isbn,details.isbn);
            b.author=first(b.author,details.author);
            b.description=first(b.description,details.description);
            b.coverUrl=first(b.coverUrl,details.coverUrl);
        }catch(IOException ignored){}
    }

    Book complete(Book book){
        check();
        if(book.series){
            if(book.image==null)book.image=cover(book);
            return book;
        }
        if(book.google)googleDetails(book);else openDetails(book);
        if(book.image==null)book.image=cover(book);
        if(!book.google&&book.missing()){
            // Enrich only when the identifiers agree or both title and author match exactly.
            boolean known=!book.isbn.isEmpty();
            String q=known?"isbn:"+book.isbn:"intitle:"+book.title+" inauthor:"+book.author;
            Results extra=new Results();
            collect(extra,googleUrl(q),known?book.isbn:book.title,known,false);
            for(Book alt:extra.books){
                if(!known&&(alt.score!=1||book.author.isEmpty()
                    ||!TitleMatch.normalize(book.author).equals(TitleMatch.normalize(alt.author))))continue;
                googleDetails(alt);
                if(book.author.isEmpty())book.author=alt.author;
                if(known&&book.publisher.isEmpty())book.publisher=alt.publisher;
                if(book.description.isEmpty())book.description=alt.description;
                if(book.isbn.isEmpty())book.isbn=alt.isbn;
                if(book.image==null)book.image=cover(alt);
                break;
            }
        }
        return book;
    }
}

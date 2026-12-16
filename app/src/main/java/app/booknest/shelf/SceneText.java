package app.booknest.shelf;

import ai.onnxruntime.*;
import java.util.*;
import java.nio.*;
import java.util.function.BooleanSupplier;
import static java.lang.Math.*;

/** Local PP-OCRv5 inference. No photo files or Android dependencies in the recognition code. */
final class SceneText {
    private static final int SIDE=960, HEIGHT=48, MAX_LENGTH=896;
    private final int[] pixels;
    private final int width,height;
    private final BooleanSupplier cancelled;

    SceneText(int[] argb,int w,int h,BooleanSupplier stop){
        pixels=argb;width=w;height=h;cancelled=stop;
    }

    /** Centre, direction and length of a line, in coordinates of the original photo. */
    static final class Box {
        final double x,y,dx,dy,length,thick;
        final boolean vertical;
        Box(double x,double y,double dx,double dy,double length,double thick){
            this.x=x;this.y=y;this.length=length;this.thick=thick;
            vertical=abs(dy)>abs(dx);
            int sign=(vertical?dy:dx)<0?-1:1;
            this.dx=sign*dx;this.dy=sign*dy;
        }
        double along(Box o){return (o.x-x)*dx+(o.y-y)*dy;}
        double offset(Box o){return (o.y-y)*dx-(o.x-x)*dy;}
        double area(){return length*thick;}
        // Join words only along a common baseline, never across adjacent spines.
        double gap(Box o){
            if(vertical!=o.vertical||thick<o.thick*.60||thick>o.thick*1.67)return Double.MAX_VALUE;
            double size=(thick+o.thick)/2;
            double space=(abs(along(o))-(length+o.length)/2)/size;
            if(space>.82||space<-.50)return Double.MAX_VALUE;
            double drift=abs(offset(o))/size;
            if(drift>.32||abs(dx*o.dy-dy*o.dx)>.27)return Double.MAX_VALUE;
            return space+drift*2;
        }
        Box join(Box o){
            double step=along(o)<0?-1:1;
            double ax=x-step*dx*length/2,ay=y-step*dy*length/2;
            double bx=o.x+step*o.dx*o.length/2,by=o.y+step*o.dy*o.length/2;
            double len=hypot(bx-ax,by-ay);
            return new Box((ax+bx)/2,(ay+by)/2,(bx-ax)/len,(by-ay)/len,len,
                max(max(thick,o.thick)*.92,(thick+o.thick)/2));
        }
    }

    static final class Hit {
        final Box box;
        final String text;
        final float score;
        final boolean reverse;
        Hit(Box b,String s,float confidence,boolean flipped){
            box=b;text=s;score=confidence;reverse=flipped;
        }
    }

    List<Hit> read(String detectPath,String readPath,String[] alphabet)throws OrtException{
        OrtEnvironment env=OrtEnvironment.getEnvironment();
        List<Hit> results=new ArrayList<>();
        try(OrtSession.SessionOptions options=new OrtSession.SessionOptions()){
            options.setIntraOpNumThreads(2);options.setInterOpNumThreads(1);
            options.setMemoryPatternOptimization(false);
            options.setCPUArenaAllocator(false);
            List<Box> boxes;
            int titleCount;
            try(OrtSession detector=env.createSession(detectPath,options)){
                boxes=detect(env,detector,false);
                titleCount=boxes.size();
                // Manga volume badges are often upright, perpendicular to the title.
                if(!cancelled.getAsBoolean()){
                    List<Box> upright=detect(env,detector,true);
                    int added=0;
                    for(Box b:upright){
                        if(b.vertical||b.length/b.thick>3.1||b.thick<9)continue;
                        boxes.add(b);if(++added==55)break;
                    }
                }
            }
            if(cancelled.getAsBoolean()||boxes.isEmpty())return results;
            try(OrtSession reader=env.createSession(readPath,options)){
                if(alphabet.length!=502)throw new IllegalStateException("Invalid OCR alphabet");
                FloatBuffer data=buffer(2*3*HEIGHT*MAX_LENGTH);
                for(int i=0;i<boxes.size();i++){
                    if(cancelled.getAsBoolean())break;
                    boolean badge=i>=titleCount;
                    Hit hit=recognize(env,reader,boxes.get(i),alphabet,data,badge);
                    if(hit!=null&&(!badge||hit.text.matches("[0-9]{1,3}")))results.add(hit);
                }
            }
        }
        return results;
    }

    private static FloatBuffer buffer(int n){
        return ByteBuffer.allocateDirect(n*4).order(ByteOrder.nativeOrder()).asFloatBuffer();
    }
    private static void write(FloatBuffer buf,int start,int stride,int rgb){
        buf.put(start,(rgb&255)/127.5f-1);
        buf.put(start+stride,((rgb>>8)&255)/127.5f-1);
        buf.put(start+2*stride,((rgb>>16)&255)/127.5f-1);
    }
    private static FloatBuffer run(OrtEnvironment env,OrtSession session,FloatBuffer input,int batch,int h,int w)throws OrtException{
        input.position(0);input.limit(batch*3*h*w);
        try(OnnxTensor tensor=OnnxTensor.createTensor(env,input,new long[]{batch,3,h,w});
            OrtSession.Result result=session.run(Collections.singletonMap(session.getInputNames().iterator().next(),tensor))){
            return ((OnnxTensor)result.get(0)).getFloatBuffer();
        }
    }

    private List<Box> detect(OrtEnvironment env,OrtSession detector,boolean upright)throws OrtException{
        // Rotate the shelf a quarter turn so that spine titles look like ordinary lines.
        double scale=min(2.0,(upright?1152:SIDE)/(double)max(width,height));
        int cols=upright?width:height,rows=upright?height:width;
        int w=max(32,(int)round(cols*scale/32)*32),h=max(32,(int)round(rows*scale/32)*32);
        double sx=cols/(double)w,sy=rows/(double)h;
        FloatBuffer input=buffer(3*w*h);
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            int color=upright?pixels[(int)((y+.5)*sy)*width+(int)((x+.5)*sx)]:pixels[(int)((x+.5)*sx)*width+width-1-(int)((y+.5)*sy)];
            write(input,y*w+x,w*h,color);
        }
        FloatBuffer map=run(env,detector,input,1,h,w);
        if(map.remaining()!=w*h)throw new IllegalStateException("Unexpected text map");
        int[] queue=new int[w*h];
        List<Box> words=new ArrayList<>();
        for(int i=0;i<w*h;i++){
            if(map.get(i)<.30f)continue;
            int n=1;queue[0]=i;
            double confidence=map.get(i);map.put(i,0);
            for(int j=0;j<n;j++){
                int at=queue[j],x=at%w,y=at/w;
                for(int yy=max(0,y-1);yy<=min(h-1,y+1);yy++)
                    for(int xx=max(0,x-1);xx<=min(w-1,x+1);xx++){
                        int k=yy*w+xx;
                        float probability=map.get(k);
                        if(probability>=.30f){queue[n++]=k;map.put(k,0);confidence+=probability;}
                    }
            }
            if(n<14||confidence/n<.61)continue;
            Box b=fit(queue,n,w,sx,sy,upright);
            if(b!=null)words.add(b);
        }
        return upright?words:new ArrayList<>(joinWords(words));
    }

    // Principal axis of each connected ink region. Project its extents onto the axis
    // and add the margin removed during training of the text detector.
    private Box fit(int[] queue,int n,int w,double sx,double sy,boolean upright){
        double x=0,y=0,xx=0,yy=0,xy=0;
        for(int i=0;i<n;i++){
            double u=queue[i]%w,v=queue[i]/w;
            x+=u;y+=v;xx+=u*u;yy+=v*v;xy+=u*v;
        }
        x/=n;y/=n;
        double angle=.5*atan2(2*(xy/n-x*y),xx/n-x*x-yy/n+y*y);
        double dx=cos(angle),dy=sin(angle);
        double left=1e6,right=-1e6,top=1e6,bottom=-1e6;
        for(int i=0;i<n;i++){
            double u=queue[i]%w-x,v=queue[i]/w-y;
            double along=dx*u+dy*v,across=dx*v-dy*u;
            left=min(left,along);right=max(right,along);top=min(top,across);bottom=max(bottom,across);
        }
        double len=right-left+1,thick=bottom-top+1;
        if(thick<2||n/(len*thick)<.25)return null;
        x+=(left+right)*dx/2-(top+bottom)*dy/2;
        y+=(left+right)*dy/2+(top+bottom)*dx/2;
        if(len<thick*1.72){dx=1;dy=0;}
        else if(abs(angle)<.025){dx=1;dy=0;}
        double pad=1.48*len*thick/(len+thick),norm=hypot(sx*dx,sy*dy);
        if(upright)return new Box((x+.5)*sx,(y+.5)*sy,dx*sx/norm,dy*sy/norm,(len+pad)*norm,(thick+pad)*sx*sy/norm);
        return new Box(width-(y+.5)*sy,(x+.5)*sx,-dy*sy/norm,dx*sx/norm,(len+pad)*norm,(thick+pad)*sx*sy/norm);
    }

    static List<Box> joinWords(List<Box> boxes){
        boxes.sort((a,b)->Double.compare(b.area(),a.area()));
        if(boxes.size()>240)boxes=new ArrayList<>(boxes.subList(0,240));
        for(int i=0;i<boxes.size();i++){
            Box a=boxes.get(i);
            while(true){
                double best=Double.MAX_VALUE;
                int next=-1;
                for(int j=i+1;j<boxes.size();j++){
                    double gap=a.gap(boxes.get(j));
                    if(gap<best){best=gap;next=j;}
                }
                if(next<0)break;
                a=a.join(boxes.remove(next));
            }
            boxes.set(i,a);
        }
        boxes.sort((a,b)->Double.compare(b.area(),a.area()));
        return boxes.subList(0,min(90,boxes.size()));
    }

    // Look for a repeat of the printed title on the next spine, even when OCR
    // missed that title. Compare brightness relative to the local mean so that
    // a shadow on one book doesn't look like a different logo.
    Box adjacent(Box b,int direction,double expectedPitch){
        if(!b.vertical||b.thick<10||b.length<2.6*b.thick||b.length>22*b.thick)return null;
        int n=0;
        int[] positions=new int[192],values=new int[192];
        int total=0,squares=0;
        int minX=width,maxX=0,minY=height,maxY=0;
        for(int i=0;i<24;i++)for(int j=0;j<8;j++){
            double u=(i-11.5)*b.length/27,v=(j-3.5)*b.thick/9;
            int x=(int)(b.x+b.dx*u-b.dy*v),y=(int)(b.y+b.dy*u+b.dx*v);
            if(x<0||x>=width||y<0||y>=height)return null;
            minX=min(minX,x);maxX=max(maxX,x);minY=min(minY,y);maxY=max(maxY,y);
            int p=y*width+x,c=gray(pixels[p]);
            positions[n]=p;values[n]=c;n++;total+=c;squares+=c*c;
        }
        double variance=squares-(double)total*total/n;
        if(variance<n*144)return null;
        int low=(int)max(b.thick,expectedPitch*.78);
        int high=(int)(expectedPitch>0?expectedPitch*1.22:b.thick*3.4);
        int drift=(int)min(28,b.thick*.46);
        int step=max(1,(int)(b.thick/26));
        double best=.79;
        int tx=0,ty=0;
        for(int shift=low;shift<=high;shift+=step){
            int dx=direction*shift;
            if(minX+dx<0||maxX+dx>=width||cancelled.getAsBoolean())break;
            for(int dy=-drift;dy<=drift;dy+=step){
                if(minY+dy<0||maxY+dy>=height)continue;
                int off=dy*width+dx,sum=0,sq=0,dot=0;
                for(int i=0;i<n;i++){
                    int c=gray(pixels[positions[i]+off]);
                    sum+=c;sq+=c*c;dot+=values[i]*c;
                }
                double var=sq-(double)sum*sum/n;
                if(var<n*100)continue;
                double score=(dot-(double)sum*total/n)/sqrt(var*variance);
                if(score>best){best=score;tx=dx;ty=dy;}
            }
        }
        return tx==0?null:new Box(b.x+tx,b.y+ty,b.dx,b.dy,b.length,b.thick);
    }

    private static int gray(int color){
        return ((color&255)+2*((color>>8)&255)+((color>>16)&255))/4;
    }

    private int sample(Box b,double u,double v){
        double x=b.x+b.dx*u-b.dy*v-.5,y=b.y+b.dy*u+b.dx*v-.5;
        int x0=max(0,min(width-2,(int)x)),y0=max(0,min(height-2,(int)y));
        int fx=(int)(max(0,min(1,x-x0))*256),fy=(int)(max(0,min(1,y-y0))*256);
        int p=y0*width+x0;
        return mix(mix(pixels[p],pixels[p+1],fx),mix(pixels[p+width],pixels[p+width+1],fx),fy);
    }
    private static int mix(int a,int b,int f){
        int rb=((a&0xff00ff)*(256-f)+(b&0xff00ff)*f)>>>8;
        int g=((a&0xff00)*(256-f)+(b&0xff00)*f)>>>8;
        return 0xff000000|(rb&0xff00ff)|(g&0xff00);
    }

    /** Small, correctly oriented reference strip for the temporary review screen. */
    int[] preview(Hit hit){
        Box b=hit.box;
        int w=max(16,min(640,(int)round(HEIGHT*b.length/b.thick)));
        int[] strip=new int[w*HEIGHT];
        int sign=hit.reverse?-1:1;
        for(int y=0;y<HEIGHT;y++)for(int x=0;x<w;x++){
            strip[w*y+x]=sample(b,sign*((x+.5)/w-.5)*b.length,sign*((y+.5)/HEIGHT-.5)*b.thick);
        }
        return strip;
    }

    private Hit recognize(OrtEnvironment env,OrtSession reader,Box b,String[] dict,FloatBuffer input,boolean badge)throws OrtException{
        int imageWidth=max(16,min(MAX_LENGTH,(int)round(HEIGHT*b.length/b.thick)));
        int w=max(64,(imageWidth+15)/16*16),stride=HEIGHT*w;
        input.clear();
        // Evaluate both reading directions using the same crop and keep one result.
        for(int y=0;y<HEIGHT;y++)for(int x=0;x<w;x++){
            if(x<imageWidth){
                int rgb=sample(b,((x+.5)/imageWidth-.5)*b.length,((y+.5)/HEIGHT-.5)*b.thick);
                write(input,y*w+x,stride,rgb);
                write(input,3*stride+(HEIGHT-1-y)*w+imageWidth-1-x,stride,rgb);
            }else for(int c=0;c<6;c++)input.put(c*stride+y*w+x,0);
        }
        FloatBuffer output=run(env,reader,input,2,HEIGHT,w);
        int classes=dict.length+2;
        if(output.remaining()%(2*classes)!=0)throw new IllegalStateException("Unexpected OCR alphabet "+classes+" floats "+output.remaining());
        int steps=output.remaining()/(2*classes);
        Hit best=null;
        for(int batch=0;batch<(badge?1:2);batch++){
            int prev=0,count=0;
            float total=0;
            StringBuilder label=new StringBuilder();
            for(int t=0;t<steps;t++){
                float probability=-1;
                int code=0;
                for(int c=0;c<classes;c++){
                    float value=output.get();
                    if(value>probability){probability=value;code=c;}
                }
                if(code!=0&&code!=prev){
                    label.append(code>dict.length?" ":dict[code-1]);
                    total+=probability;count++;
                }
                prev=code;
            }
            String name=label.toString().trim();
            float confidence=total/max(1,count);
            if(name.isEmpty()||confidence<.68||name.length()<b.length/b.thick*.47)continue;
            if(best==null||confidence>best.score)best=new Hit(b,name,confidence,batch==1);
        }
        return best;
    }
}

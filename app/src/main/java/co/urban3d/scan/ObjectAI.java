package co.urban3d.scan;
import android.content.Context;
import android.graphics.Bitmap;
import com.google.mediapipe.framework.image.*;
import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.components.containers.NormalizedKeypoint;
import com.google.mediapipe.tasks.vision.interactivesegmenter.InteractiveSegmenter;
import java.nio.*;
import java.util.*;
final class ObjectAI {
 private final Context context; private InteractiveSegmenter segmenter;
 volatile String status="Toca la pieza para seleccionarla"; volatile boolean selected=false;
 private final java.util.concurrent.atomic.AtomicReference<float[]> requested=new java.util.concurrent.atomic.AtomicReference<>(); private float x=.5f,y=.5f; private int lastArea=0; private boolean lost=false;
 ObjectAI(Context c){context=c.getApplicationContext();}
 void select(float x,float y){requested.set(new float[]{x,y});selected=true;status="Selección recibida";}
 boolean[] mask(int[] pixels,int w,int h){
 float[] req=requested.getAndSet(null);if(req!=null){x=req[0];y=req[1];lastArea=0;lost=false;}
 if(!selected||lost)return null;
 Bitmap bitmap=null;MPImage image=null;List<MPImage> outputs=null;
 try{
 if(segmenter==null){segmenter=InteractiveSegmenter.createFromOptions(context,InteractiveSegmenter.InteractiveSegmenterOptions.builder().setBaseOptions(BaseOptions.builder().setModelAssetPath("magic_touch.tflite").build()).setOutputConfidenceMasks(true).setOutputCategoryMask(false).build());}
 bitmap=Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888);image=new BitmapImageBuilder(bitmap).build();
 var result=segmenter.segment(image,InteractiveSegmenter.RegionOfInterest.create(NormalizedKeypoint.create(x,y)));
 List<MPImage> masks=result.confidenceMasks().orElseThrow(()->new IllegalStateException("Sin máscara"));outputs=masks;if(masks.isEmpty())throw new IllegalStateException("Sin máscara");
 MPImage m=masks.get(masks.size()-1);int mw=m.getWidth(),mh=m.getHeight();FloatBuffer f=ByteBufferExtractor.extract(m).order(ByteOrder.nativeOrder()).asFloatBuffer();
 boolean[] out=new boolean[w*h];int count=0;double sx=0,sy=0;for(int j=0;j<h;j++)for(int i=0;i<w;i++){int k=Math.min(mh-1,j*mh/h)*mw+Math.min(mw-1,i*mw/w);if(f.get(k)>=.75f){out[j*w+i]=true;count++;sx+=i;sy+=j;}}
 int px=Math.min(w-1,Math.max(0,(int)(x*w))),py=Math.min(h-1,Math.max(0,(int)(y*h)));
 if(count<Math.max(20,w*h/200)||count>w*h*.85||!out[py*w+px]||(lastArea>0&&(count<lastArea*.35||count>lastArea*2.8))){lost=true;status="Selección perdida · toca de nuevo la pieza";return null;}
 // Choose an interior foreground pixel near the centroid; this is a heuristic, not identity tracking.
 float cx=(float)(sx/count),cy=(float)(sy/count);double best=Double.MAX_VALUE;int bx=px,by=py;for(int j=1;j<h-1;j++)for(int i=1;i<w-1;i++){int k=j*w+i;if(out[k]&&out[k-1]&&out[k+1]&&out[k-w]&&out[k+w]){double d=(i-cx)*(i-cx)+(j-cy)*(j-cy);if(d<best){best=d;bx=i;by=j;}}}
 x=(bx+.5f)/w;y=(by+.5f)/h;lastArea=count;status="IA activa · máscara "+Math.round(100f*count/(w*h))+"% de imagen";return out;
 }catch(Exception|LinkageError e){status="IA no disponible: "+e.getClass().getSimpleName();return null;}finally{if(outputs!=null)for(MPImage m:outputs)m.close();if(image!=null)image.close();if(bitmap!=null)bitmap.recycle();}
 }
 void close(){if(segmenter!=null)segmenter.close();}
}

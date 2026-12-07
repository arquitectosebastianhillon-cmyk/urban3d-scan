package co.urban3d.scan;
import android.media.Image;
import android.opengl.GLES20;
import android.opengl.Matrix;
import com.google.ar.core.*;
import java.nio.*;
import java.io.*;
import java.util.*;

/** Session-local depth preview. Bounded spatial voxel map, never combines AR sessions. */
final class LiveCloud {
 private static final int LIMIT=60000;
 private final LinkedHashMap<Long,float[]> cells=new LinkedHashMap<>();
 private final float voxel;
 private final FloatBuffer points=ByteBuffer.allocateDirect(LIMIT*3*4).order(ByteOrder.nativeOrder()).asFloatBuffer();
 private int program,pos,mvp,sizeUniform,n=0;
 private boolean dirty=true; private volatile float[] snapshot=new float[0]; private float[] rendered; private final float[] baseGrid=new float[88*3]; private FloatBuffer gridBuffer; private int gridN; private final float[] view=new float[16],proj=new float[16],m=new float[16],model=new float[16],pv=new float[16];
 private long lastDepth=-1; volatile long depthAgeMs=-1; volatile int repeats=0,rejected=0,available=0; volatile String depthState="Esperando Depth API"; private volatile long freshAt=0; volatile int freshFrames=0; volatile boolean stale=true; private final ArrayList<long[]> triangles=new ArrayList<>(); private volatile float[] pointColors=new float[0],meshColors=new float[0]; private final FloatBuffer rgbPoints=ByteBuffer.allocateDirect(LIMIT*12).order(ByteOrder.nativeOrder()).asFloatBuffer(),rgbMesh=ByteBuffer.allocateDirect(40000*36).order(ByteOrder.nativeOrder()).asFloatBuffer(); private int rgbAttr; private final HashSet<String> faceKeys=new HashSet<>(); private volatile float[] meshSnapshot=new float[0]; private float[] meshRendered; private final FloatBuffer meshBuffer=ByteBuffer.allocateDirect(40000*9*4).order(ByteOrder.nativeOrder()).asFloatBuffer(); private int meshN=0; private static final int MAX_FACES=40000; int faces(){return meshSnapshot.length/9;} volatile String diagnostic="Esperando profundidad"; volatile int validDepth=0,inside=0;
 private float minX,minY,minZ,maxX,maxY,maxZ;
 LiveCloud(boolean small){voxel=small?0.005f:0.025f;}
 int count(){return snapshot.length/3;}
 float voxelSize(){return voxel;}
 private long key(float x,float y,float z){long a=(long)Math.floor(x/voxel),b=(long)Math.floor(y/voxel),c=(long)Math.floor(z/voxel);return ((a&0x1fffffL)<<42)|((b&0x1fffffL)<<21)|(c&0x1fffffL);}
 static final class Sample {
 final int w,h,step; final short[] depth; int[] aiPixels; int aiW,aiH; int[] aiIndex; float[] maskView; final byte[] confidence; final int[] rgb; final float[] xy,fl,pp; final Pose relative; final float radius,height;
 Sample(int w,int h,int step,short[] d,byte[] confidence,int[] rgb,float[] xy,float[] fl,float[] pp,Pose relative,float radius,float height){this.w=w;this.h=h;this.step=step;depth=d;this.confidence=confidence;this.rgb=rgb;this.xy=xy;this.fl=fl;this.pp=pp;this.relative=relative;this.radius=radius;this.height=height;}
 }
 private static int clamp(int x){return Math.max(0,Math.min(255,x));}
 private static final class Yuv {
 final ByteBuffer[] b=new ByteBuffer[3];final int[] row=new int[3],pixel=new int[3],offset=new int[3];
 Yuv(Image im){Image.Plane[] p=im.getPlanes();for(int i=0;i<3;i++){b[i]=p[i].getBuffer();row[i]=p[i].getRowStride();pixel[i]=p[i].getPixelStride();offset[i]=b[i].position();}}
 int at(int i,int x,int y){int off=offset[i]+y*row[i]+x*pixel[i];return off>=b[i].limit()?-1:b[i].get(off)&255;}
 int rgb(int x,int y){int yy=at(0,x,y),u=at(1,x/2,y/2),v=at(2,x/2,y/2);if(yy<0||u<0||v<0)return -1;int l=Math.max(0,yy-16);u-=128;v-=128;return (clamp((298*l+409*v+128)>>8)<<16)|(clamp((298*l-100*u-208*v+128)>>8)<<8)|clamp((298*l+516*u+128)>>8);}
 }
 Sample sample(Frame frame,com.google.ar.core.Camera camera,Pose base,boolean small,float radius,float height,int step,boolean aiEnabled){
 try(Image depth=frame.acquireDepthImage16Bits();Image image=frame.acquireCameraImage()){
 long now=android.os.SystemClock.elapsedRealtime(),stamp=depth.getTimestamp();depthAgeMs=Math.abs(frame.getTimestamp()-stamp)/1000000L;if(stamp<=0||Math.abs(frame.getTimestamp()-stamp)>500000000L||stamp==lastDepth||Math.abs(image.getTimestamp()-frame.getTimestamp())>100000000L){stale=freshAt==0||now-freshAt>2000;if(stamp==lastDepth)repeats++;else rejected++;depthState="Depth API · "+depthAgeMs+" ms · "+(stamp==lastDepth?"repetido":"fuera de sincronía");if(stale)diagnostic=depthState;return null;}
 Yuv yuv=new Yuv(image);int w=depth.getWidth(),h=depth.getHeight();if(w<2||h<2)return null;
 float[] uv={0,0,1,0,0,1,1,1},xy=new float[8];frame.transformCoordinates2d(Coordinates2d.TEXTURE_NORMALIZED,uv,Coordinates2d.IMAGE_NORMALIZED,xy);
 CameraIntrinsics k=camera.getImageIntrinsics();float[] fl=k.getFocalLength(),pp=k.getPrincipalPoint();int[] dims=k.getImageDimensions();for(int i=0;i<8;i+=2){xy[i]*=dims[0];xy[i+1]*=dims[1];}if(fl[0]<=0||fl[1]<=0)return null;
 Image.Plane plane=depth.getPlanes()[0];ByteBuffer db=plane.getBuffer().order(ByteOrder.LITTLE_ENDIAN);short[] d=new short[w*h];byte[] q=new byte[w*h];int[] colors=new int[w*h];int good=0;int aw=160,ah=Math.max(1,aw*image.getHeight()/image.getWidth());int[] ap=aiEnabled?new int[aw*ah]:null,aiIndex=aiEnabled?new int[w*h]:null;if(aiEnabled){Arrays.fill(aiIndex,-1);for(int yy=0;yy<ah;yy++)for(int xx=0;xx<aw;xx++){int col=yuv.rgb(Math.min(image.getWidth()-1,xx*image.getWidth()/aw),Math.min(image.getHeight()-1,yy*image.getHeight()/ah));ap[yy*aw+xx]=0xff000000|Math.max(0,col);}}
 for(int y=0;y<h;y+=step)for(int x=0;x<w;x+=step){int i=y*w+x,off=db.position()+y*plane.getRowStride()+x*plane.getPixelStride();if(off+1>=db.limit())continue;int confidence=255;float u=(x+.5f)/w,v=(y+.5f)/h;float ix=(1-v)*(xy[0]+u*(xy[2]-xy[0]))+v*(xy[4]+u*(xy[6]-xy[4])),iy=(1-v)*(xy[1]+u*(xy[3]-xy[1]))+v*(xy[5]+u*(xy[7]-xy[5]));int px=(int)(ix*image.getWidth()/dims[0]),py=(int)(iy*image.getHeight()/dims[1]);if(px<0||py<0||px>=image.getWidth()||py>=image.getHeight())continue;int col=yuv.rgb(px,py);if(col<0)continue;d[i]=db.getShort(off);if((d[i]&65535)>0)good++;q[i]=(byte)confidence;colors[i]=col;if(aiEnabled)aiIndex[i]=Math.min(ah-1,py*ah/image.getHeight())*aw+Math.min(aw-1,px*aw/image.getWidth());}
 lastDepth=stamp;available=good;depthState="Raw Depth · "+good+" muestras · "+depthAgeMs+" ms";if(good==0){diagnostic="Profundidad sin muestras válidas";return null;}freshAt=now;stale=false;freshFrames++;Sample sample=new Sample(w,h,step,d,q,colors,xy,fl,pp,base.inverse().compose(camera.getPose()),radius,height);sample.aiPixels=ap;sample.aiW=aw;sample.aiH=ah;sample.aiIndex=aiIndex;if(aiEnabled){sample.maskView=new float[6];frame.transformCoordinates2d(Coordinates2d.IMAGE_NORMALIZED,new float[]{0,0,1,0,0,1},Coordinates2d.VIEW,sample.maskView);}return sample;
 }catch(com.google.ar.core.exceptions.NotYetAvailableException e){stale=freshAt==0||android.os.SystemClock.elapsedRealtime()-freshAt>2000;depthState="Depth/RGB aún no disponible";diagnostic=depthState;return null;}catch(Exception e){rejected++;depthState="Error RGB: "+e.getClass().getSimpleName();diagnostic=depthState;return null;}
 }
 int integrate(Sample s,boolean[] mask){
 int added=0,valid=0,accepted=0;float[][] framePoints=new float[s.w*s.h][];float[] local=new float[3],world=new float[3];int w=s.w,h=s.h;
 for(int y=0;y<h;y+=s.step)for(int x=0;x<w;x+=s.step){
 if(mask!=null&&(s.aiIndex[y*w+x]<0||!mask[s.aiIndex[y*w+x]]))continue;float z=(s.depth[y*w+x]&65535)*0.001f;if(z<0.2f||z>8f)continue;valid++;
 float u=(x+.5f)/w,v=(y+.5f)/h;float[] xy=s.xy;
 float ix=(1-v)*(xy[0]+u*(xy[2]-xy[0]))+v*(xy[4]+u*(xy[6]-xy[4]));
 float iy=(1-v)*(xy[1]+u*(xy[3]-xy[1]))+v*(xy[5]+u*(xy[7]-xy[5]));
 local[0]=(ix-s.pp[0])*z/s.fl[0];local[1]=-(iy-s.pp[1])*z/s.fl[1];local[2]=-z;s.relative.transformPoint(local,0,world,0);
 if(!Float.isFinite(world[0])||!Float.isFinite(world[1])||!Float.isFinite(world[2]))continue;
 if(Math.abs(world[0])>s.radius||Math.abs(world[2])>s.radius||world[1]<-0.08f||world[1]>s.height)continue;
 accepted++;long k=key(world[0],world[1],world[2]);float[] old=cells.get(k);int rgb=s.rgb[y*w+x];float weight=(s.confidence[y*w+x]&255)/255f;float[] sample={world[0],world[1],world[2],((rgb>>16)&255)/255f,((rgb>>8)&255)/255f,(rgb&255)/255f,weight};if(old==null&&cells.size()<LIMIT){cells.put(k,sample);added++;}else if(old!=null){float ratio=weight/(old[6]+weight);for(int j=0;j<6;j++)old[j]+=(sample[j]-old[j])*ratio;old[6]=Math.min(32f,old[6]+weight);}framePoints[y*w+x]=old==null?cells.get(k):old;
 }
 for(int y=0;y+s.step<h;y+=s.step)for(int x=0;x+s.step<w;x+=s.step){int i=y*w+x;face(framePoints[i],framePoints[i+s.step],framePoints[i+s.step*w]);face(framePoints[i+s.step],framePoints[i+s.step*w+s.step],framePoints[i+s.step*w]);}
 float[] xyz=new float[cells.size()*3],rgb=new float[xyz.length];int j=0;for(float[] p:cells.values()){System.arraycopy(p,0,xyz,j,3);System.arraycopy(p,3,rgb,j,3);j+=3;}pointColors=rgb;snapshot=xyz;
 float[] tx=new float[triangles.size()*9],tc=new float[tx.length];j=0;for(long[] face:triangles)for(long id:face){float[] p=cells.get(id);System.arraycopy(p,0,tx,j,3);System.arraycopy(p,3,tc,j,3);j+=3;}meshColors=tc;meshSnapshot=tx;
 validDepth=valid;inside=accepted;diagnostic=accepted==0?"Sin muestras RGB dentro del volumen":"RGB-D · "+accepted+" muestras";return added;
 }
 private float dist2(float[] a,float[] b){float x=a[0]-b[0],y=a[1]-b[1],z=a[2]-b[2];return x*x+y*y+z*z;}
 private void face(float[] a,float[] b,float[] c){if(a==null||b==null||c==null||triangles.size()>=MAX_FACES)return;float edge=Math.max(voxel*4,0.065f);float max=edge*edge;if(dist2(a,b)>max||dist2(b,c)>max||dist2(c,a)>max)return;long[] ids={key(a[0],a[1],a[2]),key(b[0],b[1],b[2]),key(c[0],c[1],c[2])};long[] oriented=ids.clone();Arrays.sort(ids);if(!cells.containsKey(ids[0])||!cells.containsKey(ids[1])||!cells.containsKey(ids[2]))return;if(ids[0]==ids[1]||ids[1]==ids[2])return;float ux=b[0]-a[0],uy=b[1]-a[1],uz=b[2]-a[2],vx=c[0]-a[0],vy=c[1]-a[1],vz=c[2]-a[2];float nx=uy*vz-uz*vy,ny=uz*vx-ux*vz,nz=ux*vy-uy*vx;if(nx*nx+ny*ny+nz*nz<1e-10f)return;String id=ids[0]+":"+ids[1]+":"+ids[2];if(!faceKeys.add(id))return;triangles.add(oriented);}
 void saveMesh(File f)throws IOException{float[] a=meshSnapshot;File tmp=new File(f.getPath()+".tmp");try(BufferedWriter out=new BufferedWriter(new OutputStreamWriter(new FileOutputStream(tmp),java.nio.charset.StandardCharsets.US_ASCII))){out.write("# URBAN3D local depth surface preview; meters; Y up; open surface, not calibrated\n");for(int i=0;i<a.length;i+=3)out.write("v "+a[i]+" "+a[i+1]+" "+a[i+2]+" "+meshColors[i]+" "+meshColors[i+1]+" "+meshColors[i+2]+"\n");for(int i=0;i<a.length/3;i+=3)out.write("f "+(i+1)+" "+(i+2)+" "+(i+3)+"\n");}if(!tmp.renameTo(f)){tmp.delete();throw new IOException("OBJ rename");}}
 void grid(float radius){float[] a=new float[44*3];int k=0;for(int i=0;i<=10;i++){float x=-radius+2*radius*i/10;float[] line={x,0,-radius,x,0,radius,-radius,0,x,radius,0,x};for(float f:line)a[k++]=f;}gridBuffer=ByteBuffer.allocateDirect(a.length*4).order(ByteOrder.nativeOrder()).asFloatBuffer();gridBuffer.put(a).rewind();gridN=a.length/3;}
 private static int shader(int type,String source){int s=GLES20.glCreateShader(type);GLES20.glShaderSource(s,source);GLES20.glCompileShader(s);return s;}
 void init(){program=GLES20.glCreateProgram();GLES20.glAttachShader(program,shader(GLES20.GL_VERTEX_SHADER,"attribute vec3 a;attribute vec3 rgb;varying vec3 col;uniform mat4 m;uniform float sz;void main(){gl_Position=m*vec4(a,1.0);gl_PointSize=sz;col=rgb;}"));GLES20.glAttachShader(program,shader(GLES20.GL_FRAGMENT_SHADER,"precision mediump float;uniform float grid;varying vec3 col;void main(){if(grid>1.5){gl_FragColor=vec4(col,1.0);return;}if(grid<0.5){vec2 p=gl_PointCoord-vec2(0.5);if(dot(p,p)>0.25)discard;}gl_FragColor=grid>0.5?vec4(0.27,0.89,0.67,1.0):vec4(col,1.0);}"));GLES20.glLinkProgram(program);pos=GLES20.glGetAttribLocation(program,"a");rgbAttr=GLES20.glGetAttribLocation(program,"rgb");mvp=GLES20.glGetUniformLocation(program,"m");sizeUniform=GLES20.glGetUniformLocation(program,"sz");dirty=true;}
 private void rebuild(){float[] a=snapshot;if(rendered==a&&!dirty)return;rendered=a;points.clear();points.put(a);points.flip();rgbPoints.clear();float[] colors=pointColors;if(colors.length>=a.length)rgbPoints.put(colors,0,a.length);else for(int i=0;i<a.length;i++)rgbPoints.put(.6f);rgbPoints.flip();n=a.length/3;minX=minY=minZ=Float.POSITIVE_INFINITY;maxX=maxY=maxZ=Float.NEGATIVE_INFINITY;for(int i=0;i<a.length;i+=3){minX=Math.min(minX,a[i]);minY=Math.min(minY,a[i+1]);minZ=Math.min(minZ,a[i+2]);maxX=Math.max(maxX,a[i]);maxY=Math.max(maxY,a[i+1]);maxZ=Math.max(maxZ,a[i+2]);}dirty=false;}
 void draw(com.google.ar.core.Camera camera,int width,int height,boolean orbit,float yaw,float pitch,float zoom,Pose base,float radius,boolean surface){
 rebuild();if(program==0||pos<0||base==null)return;
 if(orbit){float cx=n==0?0:(minX+maxX)/2,cy=n==0?0:(minY+maxY)/2,cz=n==0?0:(minZ+maxZ)/2;float span=n==0?radius*2:Math.max(radius,Math.max(maxX-minX,Math.max(maxY-minY,maxZ-minZ)));float dist=span*2.2f/zoom;float a=(float)Math.toRadians(yaw),b=(float)Math.toRadians(pitch);Matrix.setLookAtM(view,0,cx+dist*(float)(Math.cos(b)*Math.sin(a)),cy+dist*(float)Math.sin(b),cz+dist*(float)(Math.cos(b)*Math.cos(a)),cx,cy,cz,0,1,0);Matrix.perspectiveM(proj,0,45,width/(float)Math.max(1,height),0.01f,Math.max(100,dist*10));Matrix.multiplyMM(m,0,proj,0,view,0);}
 else{camera.getViewMatrix(view,0);camera.getProjectionMatrix(proj,0,0.05f,100f);base.toMatrix(model,0);Matrix.multiplyMM(pv,0,proj,0,view,0);Matrix.multiplyMM(m,0,pv,0,model,0);}
 GLES20.glEnable(GLES20.GL_DEPTH_TEST);GLES20.glDepthMask(true);GLES20.glUseProgram(program);GLES20.glUniformMatrix4fv(mvp,1,false,m,0);GLES20.glUniform1f(sizeUniform,orbit?4f:5f);GLES20.glEnableVertexAttribArray(pos);
 float[] mesh=meshSnapshot;if(meshRendered!=mesh){meshRendered=mesh;meshBuffer.clear();meshBuffer.put(mesh);meshBuffer.flip();rgbMesh.clear();float[] colors=meshColors;if(colors.length>=mesh.length)rgbMesh.put(colors,0,mesh.length);else for(int i=0;i<mesh.length;i++)rgbMesh.put(.6f);rgbMesh.flip();meshN=mesh.length/3;}if(surface&&meshN>0){GLES20.glUniform1f(GLES20.glGetUniformLocation(program,"grid"),2f);meshBuffer.rewind();rgbMesh.rewind();GLES20.glEnableVertexAttribArray(rgbAttr);GLES20.glVertexAttribPointer(rgbAttr,3,GLES20.GL_FLOAT,false,0,rgbMesh);GLES20.glVertexAttribPointer(pos,3,GLES20.GL_FLOAT,false,0,meshBuffer);GLES20.glDrawArrays(GLES20.GL_TRIANGLES,0,meshN);}GLES20.glUniform1f(GLES20.glGetUniformLocation(program,"grid"),0f);if(n>0&&(!surface||meshN==0)){points.rewind();rgbPoints.rewind();GLES20.glEnableVertexAttribArray(rgbAttr);GLES20.glVertexAttribPointer(rgbAttr,3,GLES20.GL_FLOAT,false,0,rgbPoints);GLES20.glVertexAttribPointer(pos,3,GLES20.GL_FLOAT,false,0,points);GLES20.glDrawArrays(GLES20.GL_POINTS,0,n);}
 GLES20.glDisableVertexAttribArray(rgbAttr);if(gridBuffer!=null){GLES20.glUniform1f(GLES20.glGetUniformLocation(program,"grid"),1f);gridBuffer.rewind();GLES20.glVertexAttribPointer(pos,3,GLES20.GL_FLOAT,false,0,gridBuffer);GLES20.glDrawArrays(GLES20.GL_LINES,0,gridN);}
 GLES20.glDisableVertexAttribArray(pos);GLES20.glDisable(GLES20.GL_DEPTH_TEST);
 }
 void save(File f)throws IOException{File temp=new File(f.getPath()+".tmp");try(BufferedWriter out=new BufferedWriter(new OutputStreamWriter(new FileOutputStream(temp),java.nio.charset.StandardCharsets.US_ASCII))){out.write("ply\nformat ascii 1.0\ncomment ARCore anchor-local preview; Y=0 base; meters; not calibrated\nelement vertex "+cells.size()+"\nproperty float x\nproperty float y\nproperty float z\nproperty uchar red\nproperty uchar green\nproperty uchar blue\nend_header\n");for(float[] p:cells.values())out.write(p[0]+" "+p[1]+" "+p[2]+" "+Math.round(p[3]*255)+" "+Math.round(p[4]*255)+" "+Math.round(p[5]*255)+"\n");}if(!temp.renameTo(f)){temp.delete();throw new IOException("PLY rename");}}
}

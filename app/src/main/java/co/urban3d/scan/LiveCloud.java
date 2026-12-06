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
 private boolean dirty=true;
 private long lastDepth=-1;
 private float minX,minY,minZ,maxX,maxY,maxZ;
 LiveCloud(boolean small){voxel=small?0.015f:0.05f;}
 int count(){return cells.size();}
 float voxelSize(){return voxel;}
 private long key(float x,float y,float z){long a=(long)Math.floor(x/voxel),b=(long)Math.floor(y/voxel),c=(long)Math.floor(z/voxel);return ((a&0x1fffffL)<<42)|((b&0x1fffffL)<<21)|(c&0x1fffffL);}
 int accumulate(Frame frame,com.google.ar.core.Camera camera,boolean small){
 try(Image depth=frame.acquireDepthImage16Bits()){
 if(depth.getTimestamp()==lastDepth)return 0;
 int w=depth.getWidth(),h=depth.getHeight();if(w<2||h<2)return 0;
 // The depth image follows the GPU camera texture geometry. Map texture UV
 // into CPU image pixels before applying the CPU image intrinsics.
 float[] uv={0,0,1,0,0,1,1,1},xy=new float[8];
 frame.transformCoordinates2d(Coordinates2d.TEXTURE_NORMALIZED,uv,Coordinates2d.IMAGE_PIXELS,xy);
 CameraIntrinsics k=camera.getImageIntrinsics();float[] fl=k.getFocalLength(),pp=k.getPrincipalPoint();
 if(fl[0]<=0||fl[1]<=0)return 0;
 Image.Plane plane=depth.getPlanes()[0];ByteBuffer b=plane.getBuffer().order(ByteOrder.LITTLE_ENDIAN);
 Pose pose=camera.getPose();float[] local=new float[3],world=new float[3];int added=0;
 int step=small?2:3;
 for(int y=0;y<h;y+=step)for(int x=0;x<w;x+=step){
 int off=y*plane.getRowStride()+x*plane.getPixelStride();if(off+1>=b.limit())continue;
 float z=(b.getShort(off)&65535)*0.001f;if(z<0.2f||z>(small?2.0f:8.0f))continue;
 float u=(x+0.5f)/w,v=(y+0.5f)/h;
 float ix=(1-v)*(xy[0]+u*(xy[2]-xy[0]))+v*(xy[4]+u*(xy[6]-xy[4]));
 float iy=(1-v)*(xy[1]+u*(xy[3]-xy[1]))+v*(xy[5]+u*(xy[7]-xy[5]));
 local[0]=(ix-pp[0])*z/fl[0];local[1]=-(iy-pp[1])*z/fl[1];local[2]=-z;
 pose.transformPoint(local,0,world,0);
 if(!Float.isFinite(world[0])||!Float.isFinite(world[1])||!Float.isFinite(world[2]))continue;
 long key=key(world[0],world[1],world[2]);
 if(!cells.containsKey(key)&&cells.size()<LIMIT){cells.put(key,world.clone());added++;}
 }
 lastDepth=depth.getTimestamp();dirty|=added>0;return added;
 }catch(Exception e){return 0;}
 }
 private static int shader(int type,String source){int s=GLES20.glCreateShader(type);GLES20.glShaderSource(s,source);GLES20.glCompileShader(s);return s;}
 void init(){program=GLES20.glCreateProgram();GLES20.glAttachShader(program,shader(GLES20.GL_VERTEX_SHADER,"attribute vec3 a;uniform mat4 m;uniform float sz;void main(){gl_Position=m*vec4(a,1.0);gl_PointSize=sz;}"));GLES20.glAttachShader(program,shader(GLES20.GL_FRAGMENT_SHADER,"precision mediump float;void main(){vec2 p=gl_PointCoord-vec2(0.5);if(dot(p,p)>0.25)discard;gl_FragColor=vec4(0.27,0.89,0.67,0.85);}"));GLES20.glLinkProgram(program);pos=GLES20.glGetAttribLocation(program,"a");mvp=GLES20.glGetUniformLocation(program,"m");sizeUniform=GLES20.glGetUniformLocation(program,"sz");dirty=true;}
 private void rebuild(){if(!dirty)return;points.clear();minX=minY=minZ=Float.POSITIVE_INFINITY;maxX=maxY=maxZ=Float.NEGATIVE_INFINITY;for(float[] p:cells.values()){points.put(p);minX=Math.min(minX,p[0]);minY=Math.min(minY,p[1]);minZ=Math.min(minZ,p[2]);maxX=Math.max(maxX,p[0]);maxY=Math.max(maxY,p[1]);maxZ=Math.max(maxZ,p[2]);}n=cells.size();points.flip();dirty=false;}
 void draw(com.google.ar.core.Camera camera,int width,int height,boolean orbit,float yaw,float pitch,float zoom){
 rebuild();if(n==0||program==0||pos<0)return;
 float[] view=new float[16],proj=new float[16],m=new float[16];
 if(orbit){float cx=(minX+maxX)/2,cy=(minY+maxY)/2,cz=(minZ+maxZ)/2;float span=Math.max(0.1f,Math.max(maxX-minX,Math.max(maxY-minY,maxZ-minZ)));float radius=span*2.2f/zoom;float a=(float)Math.toRadians(yaw),b=(float)Math.toRadians(pitch);Matrix.setLookAtM(view,0,cx+radius*(float)(Math.cos(b)*Math.sin(a)),cy+radius*(float)Math.sin(b),cz+radius*(float)(Math.cos(b)*Math.cos(a)),cx,cy,cz,0,1,0);Matrix.perspectiveM(proj,0,45,width/(float)Math.max(1,height),0.01f,Math.max(100,radius*10));}
 else{camera.getViewMatrix(view,0);camera.getProjectionMatrix(proj,0,0.05f,100f);}
 Matrix.multiplyMM(m,0,proj,0,view,0);
 GLES20.glEnable(GLES20.GL_DEPTH_TEST);GLES20.glDepthMask(true);GLES20.glUseProgram(program);GLES20.glUniformMatrix4fv(mvp,1,false,m,0);GLES20.glUniform1f(sizeUniform,orbit?4f:5f);points.rewind();GLES20.glVertexAttribPointer(pos,3,GLES20.GL_FLOAT,false,0,points);GLES20.glEnableVertexAttribArray(pos);GLES20.glDrawArrays(GLES20.GL_POINTS,0,n);GLES20.glDisableVertexAttribArray(pos);GLES20.glDisable(GLES20.GL_DEPTH_TEST);
 }
 void save(File f)throws IOException{File temp=new File(f.getPath()+".tmp");try(BufferedWriter out=new BufferedWriter(new OutputStreamWriter(new FileOutputStream(temp),java.nio.charset.StandardCharsets.US_ASCII))){out.write("ply\nformat ascii 1.0\ncomment ARCore session-local preview; meters; not calibrated\nelement vertex "+cells.size()+"\nproperty float x\nproperty float y\nproperty float z\nproperty uchar red\nproperty uchar green\nproperty uchar blue\nend_header\n");for(float[] p:cells.values())out.write(p[0]+" "+p[1]+" "+p[2]+" 69 227 170\n");}if(!temp.renameTo(f)){temp.delete();throw new IOException("PLY rename");}}
}

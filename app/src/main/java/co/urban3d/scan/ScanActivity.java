package co.urban3d.scan;

import android.app.Activity;
import android.os.Bundle;
import android.Manifest;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.media.Image;
import android.opengl.*;
import javax.microedition.khronos.opengles.GL10;
import javax.microedition.khronos.egl.EGLConfig;
import android.view.*;
import android.widget.*;
import com.google.ar.core.*;
import org.json.*;
import java.io.*;
import java.nio.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

public class ScanActivity extends Activity implements GLSurfaceView.Renderer {
 private GLSurfaceView gl;
 private TextView status, counter, guidance; private Button endButton; private volatile boolean ending=false;
 private volatile Session session;
 private boolean installRequested=false, resumed=false;
 private volatile boolean auto=false;
 private final AtomicBoolean manual=new AtomicBoolean(false), busy=new AtomicBoolean(false);
 private final ExecutorService writer=Executors.newSingleThreadExecutor();
 private File project;
 private String sessionId;
 private Pose lastPose;
 private long lastTime=0,lastUi=0;
 private int texture,program,position,uv,sampler,width=1,height=1;
 private boolean geometryDirty=true;
 private FloatBuffer vertices,texCoords;
 private volatile int count=0;
 private volatile String error="";
 private boolean depthEnabled=false;
 private FloatBuffer buffer(float[] a){FloatBuffer b=ByteBuffer.allocateDirect(a.length*4).order(ByteOrder.nativeOrder()).asFloatBuffer();b.put(a).rewind();return b;}
 @Override public void onCreate(Bundle b){super.onCreate(b);Ui.bars(this);
 String id=getIntent().getStringExtra("project");
 if(id==null||!id.matches("[a-fA-F0-9-]{36}")){finish();return;}
 project=new File(new File(getFilesDir(),"projects"),id);if(!project.isDirectory()){finish();return;}
 sessionId=UUID.randomUUID().toString();
 LinearLayout layout=Ui.column(this);layout.setBackgroundColor(Ui.BG);
 LinearLayout header=Ui.column(this);header.setPadding(20,12,20,12);header.addView(Ui.text(this,"URBAN3D / ESCANEO AR",15,Ui.MINT,true));status=Ui.text(this,"Inicializando seguimiento…",14,Ui.MUTED,false);header.addView(status);layout.addView(header);
 FrameLayout viewport=new FrameLayout(this);gl=new GLSurfaceView(this);gl.setEGLContextClientVersion(2);gl.setPreserveEGLContextOnPause(true);gl.setRenderer(this);viewport.addView(gl,new FrameLayout.LayoutParams(-1,-1));View reticle=new View(this){@Override protected void onDraw(Canvas c){Paint p=new Paint(3);p.setColor(Ui.MINT);p.setStrokeWidth(Ui.dp(ScanActivity.this,2));float x=getWidth()/2f,y=getHeight()/2f,r=Ui.dp(ScanActivity.this,16);c.drawLine(x-r,y,x+r,y,p);c.drawLine(x,y-r,x,y+r,p);}};viewport.addView(reticle,new FrameLayout.LayoutParams(-1,-1));layout.addView(viewport,new LinearLayout.LayoutParams(-1,0,1));
 LinearLayout controls=Ui.column(this);controls.setPadding(20,12,20,12);counter=Ui.text(this,"0 capturas en esta sesión",22,Ui.WHITE,true);controls.addView(counter);guidance=Ui.text(this,"Mueve despacio el teléfono para iniciar.",14,Ui.MUTED,false);Ui.add(this,controls,guidance);
 Switch toggle=new Switch(this);toggle.setText("Captura automática");toggle.setTextColor(Ui.WHITE);toggle.setChecked(false);toggle.setOnCheckedChangeListener((v,c)->{auto=c;if(c)manual.set(false);});Ui.add(this,controls,toggle);
 Ui.add(this,controls,Ui.button(this,"Capturar dentro del escaneo",true,()->{if(!ending)manual.set(true);}));endButton=Ui.button(this,"Finalizar escaneo",false,this::finishSafely);Ui.add(this,controls,endButton);layout.addView(controls);setContentView(layout);
 }
 @Override protected void onResume(){super.onResume();startSession();}
 private void startSession(){if(gl==null||resumed)return;
 if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.CAMERA},1);return;}
 try{if(session==null){if(ArCoreApk.getInstance().requestInstall(this,!installRequested)==ArCoreApk.InstallStatus.INSTALL_REQUESTED){installRequested=true;return;}session=new Session(this);Config c=new Config(session);depthEnabled=session.isDepthModeSupported(Config.DepthMode.AUTOMATIC);if(depthEnabled)c.setDepthMode(Config.DepthMode.AUTOMATIC);c.setFocusMode(Config.FocusMode.AUTO);session.configure(c);}
 session.resume();resumed=true;gl.onResume();
 }catch(Exception e){status.setText("ARCore no disponible: "+e.getClass().getSimpleName()+". Comprueba Servicios de Google Play para RA y vuelve a intentarlo.");}
 }
 @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);if(r==1&&g.length>0&&g[0]==PackageManager.PERMISSION_GRANTED)startSession();else if(status!=null)status.setText("Permiso de cámara necesario.");}
 @Override protected void onPause(){if(resumed){gl.onPause();if(session!=null)session.pause();resumed=false;}super.onPause();}
 @Override protected void onDestroy(){if(session!=null){session.close();session=null;}writer.shutdown();super.onDestroy();}
 private void finishSafely(){ending=true;auto=false;manual.set(false);endButton.setEnabled(false);endButton.setText("Guardando…");gl.queueEvent(()->writer.execute(()->runOnUiThread(()->{if(!isFinishing())finish();})));if(!resumed)finish();}
 @Override public void onBackPressed(){finishSafely();}
 private int shader(int type,String src){int s=GLES20.glCreateShader(type);GLES20.glShaderSource(s,src);GLES20.glCompileShader(s);return s;}
 @Override public void onSurfaceCreated(GL10 ignored,EGLConfig c){GLES20.glClearColor(0,0,0,1);int[] t=new int[1];GLES20.glGenTextures(1,t,0);texture=t[0];GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,texture);GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_LINEAR);GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_LINEAR);GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_WRAP_S,GLES20.GL_CLAMP_TO_EDGE);GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_WRAP_T,GLES20.GL_CLAMP_TO_EDGE);
 program=GLES20.glCreateProgram();GLES20.glAttachShader(program,shader(GLES20.GL_VERTEX_SHADER,"attribute vec2 a;attribute vec2 b;varying vec2 t;void main(){gl_Position=vec4(a,0.,1.);t=b;}"));GLES20.glAttachShader(program,shader(GLES20.GL_FRAGMENT_SHADER,"#extension GL_OES_EGL_image_external : require\nprecision mediump float;uniform samplerExternalOES s;varying vec2 t;void main(){gl_FragColor=texture2D(s,t);}"));GLES20.glLinkProgram(program);position=GLES20.glGetAttribLocation(program,"a");uv=GLES20.glGetAttribLocation(program,"b");sampler=GLES20.glGetUniformLocation(program,"s");vertices=buffer(new float[]{-1,-1,1,-1,-1,1,1,1});texCoords=buffer(new float[8]);geometryDirty=true;}
 @Override public void onSurfaceChanged(GL10 ignored,int w,int h){width=w;height=h;geometryDirty=true;GLES20.glViewport(0,0,w,h);}
 @Override public void onDrawFrame(GL10 ignored){GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);Session s=session;if(s==null)return;
 try{s.setCameraTextureName(texture);if(geometryDirty)s.setDisplayGeometry(getWindowManager().getDefaultDisplay().getRotation(),width,height);Frame f=s.update();if(geometryDirty||f.hasDisplayGeometryChanged()){vertices.rewind();texCoords.rewind();f.transformCoordinates2d(Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES,vertices,Coordinates2d.TEXTURE_NORMALIZED,texCoords);geometryDirty=false;}
 if(f.getTimestamp()==0)return;
 GLES20.glUseProgram(program);GLES20.glActiveTexture(GLES20.GL_TEXTURE0);GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,texture);GLES20.glUniform1i(sampler,0);vertices.rewind();texCoords.rewind();GLES20.glVertexAttribPointer(position,2,GLES20.GL_FLOAT,false,0,vertices);GLES20.glVertexAttribPointer(uv,2,GLES20.GL_FLOAT,false,0,texCoords);GLES20.glEnableVertexAttribArray(position);GLES20.glEnableVertexAttribArray(uv);GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP,0,4);GLES20.glDisableVertexAttribArray(position);GLES20.glDisableVertexAttribArray(uv);
 com.google.ar.core.Camera camera=f.getCamera();boolean tracking=camera.getTrackingState()==TrackingState.TRACKING;long now=android.os.SystemClock.elapsedRealtime();Pose pose=camera.getPose();
 if(!ending&&tracking&&!busy.get()&&(manual.get()||(auto&&now-lastTime>900&&moved(pose)))){if(record(f,camera,pose)){manual.set(false);lastTime=now;lastPose=pose;}}
 if(now-lastUi>300){lastUi=now;String msg="URBAN3D / AR · "+count+" capturas\n"+(tracking?"Seguimiento activo":"Buscando seguimiento: mueve despacio")+" · Profundidad "+(depthEnabled?"compatible":"no disponible")+(error.isEmpty()?"":"\n"+error);runOnUiThread(()->{status.setText((tracking?"Seguimiento activo":"Buscando seguimiento")+" · Profundidad "+(depthEnabled?"compatible":"no disponible"));status.setTextColor(tracking?Ui.MINT:Ui.AMBER);counter.setText(count+" capturas en esta sesión");guidance.setText(!error.isEmpty()?error:busy.get()?"Guardando captura…":tracking?(auto?"Rodea el objeto lentamente":"Pulsa capturar cuando tengas una nueva vista"):"Mueve el teléfono lentamente");});}
 }catch(Exception e){error=e.getClass().getSimpleName();}
 }
 private boolean moved(Pose p){if(lastPose==null)return true;float[] a=p.getTranslation(),b=lastPose.getTranslation(),q=p.getRotationQuaternion(),r=lastPose.getRotationQuaternion();double d=0,dot=0;for(int i=0;i<3;i++)d+=(a[i]-b[i])*(a[i]-b[i]);for(int i=0;i<4;i++)dot+=q[i]*r[i];return d>=0.0064||Math.abs(dot)<Math.cos(Math.toRadians(6));}
 private JSONArray array(float[] x)throws JSONException{JSONArray a=new JSONArray();for(float v:x)a.put((double)v);return a;}
 private JSONArray array(int[] x){JSONArray a=new JSONArray();for(int v:x)a.put(v);return a;}
 private byte[] nv21(Image image){int w=image.getWidth(),h=image.getHeight();byte[] out=new byte[w*h*3/2];Image.Plane[] p=image.getPlanes();for(int y=0;y<h;y++)for(int x=0;x<w;x++)out[y*w+x]=p[0].getBuffer().get(y*p[0].getRowStride()+x*p[0].getPixelStride());for(int y=0;y<h/2;y++)for(int x=0;x<w/2;x++){int i=w*h+y*w+x*2;out[i]=p[2].getBuffer().get(y*p[2].getRowStride()+x*p[2].getPixelStride());out[i+1]=p[1].getBuffer().get(y*p[1].getRowStride()+x*p[1].getPixelStride());}return out;}
 private boolean record(Frame f,com.google.ar.core.Camera c,Pose pose){if(!busy.compareAndSet(false,true))return false;try(Image image=f.acquireCameraImage()){
 int w=image.getWidth(),h=image.getHeight();byte[] pixels=nv21(image);JSONObject j=new JSONObject();j.put("session_id",sessionId);j.put("frame_timestamp_ns",f.getTimestamp());j.put("image_timestamp_ns",image.getTimestamp());j.put("translation_m",array(pose.getTranslation()));j.put("quaternion_xyzw",array(pose.getRotationQuaternion()));j.put("coordinate_system","ARCore session local, camera -Z forward, +Y up");CameraIntrinsics k=c.getImageIntrinsics();j.put("focal_px",array(k.getFocalLength()));j.put("principal_px",array(k.getPrincipalPoint()));j.put("intrinsics_image_size",array(k.getImageDimensions()));j.put("image_size",array(new int[]{w,h}));String stem="ar_"+UUID.randomUUID();
 byte[] depth=null;if(depthEnabled)try(Image d=f.acquireDepthImage16Bits()){int dw=d.getWidth(),dh=d.getHeight();Image.Plane p=d.getPlanes()[0];ByteBuffer src=p.getBuffer().order(ByteOrder.LITTLE_ENDIAN);ByteBuffer dst=ByteBuffer.allocate(dw*dh*2).order(ByteOrder.LITTLE_ENDIAN);for(int y=0;y<dh;y++)for(int x=0;x<dw;x++)dst.putShort(src.getShort(y*p.getRowStride()+x*p.getPixelStride()));depth=dst.array();j.put("depth_size",array(new int[]{dw,dh}));j.put("depth_timestamp_ns",d.getTimestamp());j.put("depth_encoding","uint16 little endian millimeters; zero invalid");}catch(Exception ignored){}
 final byte[] depthData=depth;writer.execute(()->{File photo=new File(project,stem+".jpg"),meta=new File(project,stem+".json"),df=new File(project,stem+".depth");try{try(FileOutputStream out=new FileOutputStream(photo)){if(!new YuvImage(pixels,android.graphics.ImageFormat.NV21,w,h,null).compressToJpeg(new Rect(0,0,w,h),95,out))throw new IOException("JPEG");}if(depthData!=null){try(FileOutputStream out=new FileOutputStream(df)){out.write(depthData);}}try(FileOutputStream out=new FileOutputStream(meta)){out.write(j.toString(2).getBytes(java.nio.charset.StandardCharsets.UTF_8));}count++;error="";}catch(Exception e){photo.delete();meta.delete();df.delete();error="Error guardando captura";}finally{busy.set(false);}});return true;
 }catch(com.google.ar.core.exceptions.NotYetAvailableException e){busy.set(false);return false;}catch(Exception e){busy.set(false);error=e.getClass().getSimpleName();return false;}}
}

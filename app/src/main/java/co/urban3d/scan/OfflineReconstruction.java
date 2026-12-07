package co.urban3d.scan;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import com.google.ar.core.Pose;
import org.json.*;
import java.io.*;
import java.nio.*;
import java.util.*;
final class OfflineReconstruction {
 static JSONObject json(File f)throws Exception{return new JSONObject(new String(java.nio.file.Files.readAllBytes(f.toPath()),java.nio.charset.StandardCharsets.UTF_8));}
 static float[] arr(JSONObject j,String key,int n)throws Exception{JSONArray a=j.getJSONArray(key);if(a.length()!=n)throw new IOException("Invalid "+key);float[] out=new float[n];for(int i=0;i<n;i++){out[i]=(float)a.getDouble(i);if(!Float.isFinite(out[i]))throw new IOException("Invalid "+key);}return out;}
 static String[] sessions(File dir){TreeSet<String> ids=new TreeSet<>();File[] files=dir.listFiles(f->f.getName().startsWith("ar_")&&f.getName().endsWith(".json"));if(files!=null)for(File f:files)try{JSONObject j=json(f);String stem=f.getName().substring(0,f.getName().length()-5);if(j.has("anchor_translation_m")&&j.has("anchor_quaternion_xyzw")&&new File(dir,stem+".depth").isFile()&&new File(dir,stem+".jpg").isFile()){String id=j.optString("session_id");if(!id.isEmpty())ids.add(id);}}catch(Exception ignored){}return ids.toArray(new String[0]);}
 static File rebuild(File dir,String session,boolean legacy)throws Exception{
 JSONObject project=json(new File(dir,"project.json"));boolean small="Maqueta".equals(project.optString("mode"));LiveCloud cloud=new LiveCloud(small);
 File[] files=dir.listFiles(f->f.getName().startsWith("ar_")&&f.getName().endsWith(".json"));if(files==null)throw new IOException("Sin capturas");
 Arrays.sort(files,Comparator.comparingLong(File::lastModified));int used=0,approx=0,skipped=0;HashSet<Long> seen=new HashSet<>();
 for(File f:files){JSONObject j;try{j=json(f);}catch(Exception e){continue;}if(!session.equals(j.optString("session_id"))||!j.has("anchor_translation_m")||!j.has("anchor_quaternion_xyzw"))continue;
 String stem=f.getName().substring(0,f.getName().length()-5);File df=new File(dir,stem+".depth"),jf=new File(dir,stem+".jpg");if(!df.isFile()||!jf.isFile())continue;Bitmap image=null;
 try{long stamp=j.getLong("depth_timestamp_ns");if(stamp<=0||seen.contains(stamp)||Math.abs(j.getLong("frame_timestamp_ns")-stamp)>500000000L){skipped++;continue;}float[] size=arr(j,"depth_size",2),dims=arr(j,"intrinsics_image_size",2),fl=arr(j,"focal_px",2),pp=arr(j,"principal_px",2);int w=(int)size[0],h=(int)size[1];if(w<2||h<2||w>1024||h>1024||df.length()!=2L*w*h||fl[0]<=0||fl[1]<=0||dims[0]<=0||dims[1]<=0)throw new IOException("Dimensiones inválidas");
 float[] xy;if(j.has("depth_to_image_normalized"))xy=arr(j,"depth_to_image_normalized",8);else{if(!legacy){skipped++;continue;}float da=w/(float)h,ia=dims[0]/dims[1],sx=Math.min(1,da/ia),sy=Math.min(1,ia/da),x=(1-sx)/2,y=(1-sy)/2;xy=new float[]{x,y,x+sx,y,x,y+sy,x+sx,y+sy};approx++;}
 for(int k=0;k<8;k+=2){xy[k]*=dims[0];xy[k+1]*=dims[1];}
 image=BitmapFactory.decodeFile(jf.getPath());if(image==null)throw new IOException("JPEG inválido");ByteBuffer raw=ByteBuffer.wrap(java.nio.file.Files.readAllBytes(df.toPath())).order(ByteOrder.LITTLE_ENDIAN);short[] d=new short[w*h];byte[] weights=new byte[w*h];int[] rgb=new int[w*h];int step=2;
 for(int y=0;y<h;y+=step)for(int x=0;x<w;x+=step){int i=y*w+x;short z=raw.getShort(i*2);if((z&65535)==0)continue;float u=(x+.5f)/w,v=(y+.5f)/h;float ix=(1-v)*(xy[0]+u*(xy[2]-xy[0]))+v*(xy[4]+u*(xy[6]-xy[4])),iy=(1-v)*(xy[1]+u*(xy[3]-xy[1]))+v*(xy[5]+u*(xy[7]-xy[5]));int px=(int)(ix*image.getWidth()/dims[0]),py=(int)(iy*image.getHeight()/dims[1]);if(px<0||py<0||px>=image.getWidth()||py>=image.getHeight())continue;d[i]=z;weights[i]=(byte)255;rgb[i]=image.getPixel(px,py)&0xffffff;}
 Pose pose=new Pose(arr(j,"anchor_translation_m",3),arr(j,"anchor_quaternion_xyzw",4));cloud.integrate(new LiveCloud.Sample(w,h,step,d,weights,rgb,xy,fl,pp,pose,5f,5f),null);seen.add(stamp);used++;
 }catch(Exception e){skipped++;}finally{if(image!=null)image.recycle();}}
 if(cloud.count()==0)throw new IOException("No hay geometría válida con los datos disponibles");String id=UUID.randomUUID().toString();File ply=new File(dir,"rebuild_"+id+".ply"),obj=new File(dir,"rebuild_"+id+".obj");cloud.save(ply);if(cloud.faces()>0)cloud.saveMesh(obj);
 JSONObject report=new JSONObject();report.put("source_session",session);report.put("frames_used",used);report.put("frames_skipped",skipped);report.put("approximate_mapping_frames",approx);report.put("depth_source","saved_dense");report.put("confidence_available",false);report.put("ai_applied",false);report.put("points",cloud.count());report.put("faces",cloud.faces());report.put("roi_radius_m",5);report.put("roi_height_m",5);java.nio.file.Files.write(new File(dir,"rebuild_"+id+".json").toPath(),report.toString(2).getBytes(java.nio.charset.StandardCharsets.UTF_8));return obj.isFile()?obj:ply;
 }
}

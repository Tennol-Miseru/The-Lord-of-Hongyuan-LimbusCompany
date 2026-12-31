package dev.hongyuan.client;

import com.google.gson.Gson;
import dev.hongyuan.Hongyuan;
import net.minecraft.client.render.*;
import net.minecraft.client.render.item.ItemRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.resource.ResourceManager;
import net.minecraft.util.Identifier;
import org.joml.Vector3f;
import org.slf4j.LoggerFactory;
import java.io.*;
import java.util.*;

/** One atlas per mesh set. Rigid parts sharing the same joint are baked together at resource reload. */
final class Surface {
    private record Part(String name,String joint,float[][] points,float[][] faces,boolean smooth,boolean outline) {}
    private record Model(int width,int height,Part[] parts) {}
    private record Point(float x,float y,float z,float u,float v,float nx,float ny,float nz){}
    private final Identifier texture;
    private final Point[] data;
    private Surface(Identifier texture,List<Point> data){this.texture=texture;this.data=data.toArray(Point[]::new);}
    static Map<String,Surface> load(ResourceManager manager,String name,Map<String,Surface> fallback){
        return load(manager,name,fallback,true);
    }
    static Map<String,Surface> load(ResourceManager manager,String name,Map<String,Surface> fallback,boolean buildOutlines){
        try(var in=manager.openAsReader(Hongyuan.id("geometry/"+name+".json"))){
            Model model=new Gson().fromJson(in,Model.class);
            if(model.width<=0||model.height<=0 || model.width>4096 || model.height>4096)
                throw new IllegalArgumentException("Invalid atlas");
            Map<String,List<Point>> batches=new LinkedHashMap<>();
            int size=0;
            for(Part p:model.parts){
                var data=batches.computeIfAbsent(p.joint==null?"root":p.joint,k->new ArrayList<>());
                Vector3f[] xyz=new Vector3f[p.points.length];
                for(int i=0;i<xyz.length;i++){
                    xyz[i]=new Vector3f(p.points[i]).div(16f);
                    if(!xyz[i].isFinite())throw new IllegalArgumentException(p.name);
                }
                // Face loops encode hard folds. Curved skin shares the averaged normals of adjacent edges.
                Vector3f[] smooth=new Vector3f[xyz.length];
                boolean outline=buildOutlines && p.outline;
                if(p.smooth || outline){
                    Arrays.setAll(smooth,i->new Vector3f());
                    for(float[] f:p.faces){
                        var a=xyz[(int)f[0]];
                        var normal=new Vector3f(xyz[(int)f[3]]).sub(a).cross(new Vector3f(xyz[(int)f[6]]).sub(a));
                        if(normal.lengthSquared()<1e-19f)continue;
                        normal.normalize();
                        for(int k=0;k<f.length;k+=3)smooth[(int)f[k]].add(normal);
                    }
                    for(var n:smooth)if(n.lengthSquared()>.000001)n.normalize();
                }
                for(float[] face:p.faces){
                    if(face.length!=9 && face.length!=12)throw new IllegalArgumentException("Invalid polygon in "+p.name);
                    var o=xyz[(int)face[0]];
                    Vector3f normal=new Vector3f(xyz[(int)face[3]]).sub(o)
                        .cross(new Vector3f(xyz[(int)face[6]]).sub(o)).normalize();
                    if(!normal.isFinite())throw new IllegalArgumentException("Degenerate face in "+p.name);
                    for(int i=0;i<4;i++){
                        int k=Math.min(i*3,face.length-3);var v=xyz[(int)face[k]];
                        var n=p.smooth?smooth[(int)face[k]]:normal;
                        data.add(new Point(v.x,v.y,v.z,face[k+1]/model.width,face[k+2]/model.height,n.x,n.y,n.z));
                    }
                    if(outline){
                        var edge=batches.computeIfAbsent(p.joint+"#",k->new ArrayList<>());
                        for(int i=0;i<4;i++){
                            int k=Math.max(0,face.length-3-i*3),index=(int)face[k];
                            var n=smooth[index];
                            var q=new Vector3f(xyz[index]).fma(p.smooth?.0049f:.0037f,n);
                            edge.add(new Point(q.x,q.y,q.z,face[k+1]/model.width,face[k+2]/model.height,-n.x,-n.y,-n.z));
                        }
                    }
                    if(++size>32768)throw new IllegalArgumentException("Oversized mesh");
                }
            }
            if(size==0)throw new IllegalArgumentException("No faces");
            var result=new LinkedHashMap<String,Surface>();
            var texture=Hongyuan.id("textures/gear/"+name+".png");
            batches.forEach((slot,batch)->result.put(slot,new Surface(texture,batch)));
            LoggerFactory.getLogger("Hongyuan/Geometry").info("{}: {} solids, {} joints, {} faces",name,model.parts.length,result.size(),size);
            return Map.copyOf(result);
        }catch(IOException|RuntimeException ex){
            LoggerFactory.getLogger("Hongyuan/Geometry").error("Cannot load geometry/"+name+".json",ex);return fallback;
        }
    }
    void render(MatrixStack matrices,VertexConsumerProvider provider,int light,int overlay,boolean shine){
        var layer=RenderLayer.getEntityCutoutNoCull(texture);
        var sink=shine?ItemRenderer.getDirectItemGlintConsumer(provider,layer,true,true):provider.getBuffer(layer);
        submit(matrices,sink,light,overlay,0xffffffff);
    }
    void submit(MatrixStack matrices,VertexConsumer sink,int light,int overlay,int tint){
        var frame=matrices.peek();
        // Full vertex submission keeps the provider (including shader wrappers)
        // in charge of packing attributes. Scratch vectors never escape this call.
        var matrix=frame.getPositionMatrix();
        var pos=new Vector3f();
        var normal=new Vector3f();
        var normals=frame.getNormalMatrix();
        float r=((tint>>>16)&255)/255f,g=((tint>>>8)&255)/255f,b=(tint&255)/255f,a=(tint>>>24)/255f;
        for(var p:data){
            matrix.transformPosition(p.x,p.y,p.z,pos);
            normals.transform(p.nx,p.ny,p.nz,normal);
            sink.vertex(pos.x,pos.y,pos.z,r,g,b,a,p.u,p.v,overlay,light,normal.x,normal.y,normal.z);
        }
    }
}

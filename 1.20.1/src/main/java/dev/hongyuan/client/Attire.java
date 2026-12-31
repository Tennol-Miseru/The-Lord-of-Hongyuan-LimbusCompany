package dev.hongyuan.client;

import com.google.gson.Gson;
import dev.hongyuan.*;
import net.minecraft.client.model.*;
import net.minecraft.client.render.*;
import net.minecraft.client.render.entity.feature.*;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.Identifier;
import java.io.*;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.resource.ResourceManager;
import net.minecraft.resource.ResourceType;
import java.util.*;

final class Attire<T extends LivingEntity> extends FeatureRenderer<T,PlayerEntityModel<T>> {
    private record Piece(String bone,String cloth,int[] uv,float[] anchor,float[] offset,float[] size,float[] rotation){}
    private record Outfit(Identifier texture,Map<String,ModelPart> parts){}
    private static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger("Hongyuan/Attire");
    private static final Gson GSON=new Gson();
    private static Map<String,Outfit> sets=Map.of();
    Attire(FeatureRendererContext<T,PlayerEntityModel<T>> ctx){ super(ctx); }

    // Resource packs can replace a single outfit. Build fresh parts before swapping the set.
    static void register(){
        ResourceManagerHelper.get(ResourceType.CLIENT_RESOURCES).registerReloadListener(
            new SimpleSynchronousResourceReloadListener(){
                public Identifier getFabricId(){ return Hongyuan.id("attire"); }
                public void reload(ResourceManager resources){
                    Figure.load(resources);CourtDress.reload(resources);
                    Map<String,Outfit> next=new HashMap<>();
                    read(resources,"monarch",next);
                    sets=Map.copyOf(next);
                    LOG.info("Loaded {} outfits",sets.size());
                }
            }
        );
    }

    private static void read(ResourceManager resources,String name,Map<String,Outfit> next) {
        Identifier id=Hongyuan.id("attire/"+name+".json");
        try(Reader reader=resources.openAsReader(id)){
            var json=com.google.gson.JsonParser.parseReader(reader);
            int width=128, height=128;
            if(json.isJsonObject()){
                var root=json.getAsJsonObject();
                width=root.get("width").getAsInt();
                height=root.get("height").getAsInt();
                json=root.get("pieces");
            }
            if(width<1 || height<1 || width>4096 || height>4096)
                throw new IllegalArgumentException("Invalid atlas size");
            Piece[] pieces=GSON.fromJson(json,Piece[].class);
            if(pieces==null || pieces.length>2048)throw new IllegalArgumentException("Invalid piece count");
            Map<String,ModelData> data=new LinkedHashMap<>();
            int i=0;
            for(var p:pieces){
                if(!Set.of("R","L").contains(p.bone) || p.cloth.length()!=1 ||
                    p.uv.length!=2 || !valid(p.offset) || !valid(p.anchor) || !valid(p.rotation) || !valid(p.size))
                    throw new IllegalArgumentException("Invalid joint or coordinates at piece "+i);
                var o=p.offset;var a=p.anchor;var r=p.rotation;var s=p.size;
                if(s[0]<0||s[1]<0||s[2]<0||p.uv[0]<0||p.uv[1]<0||
                    p.uv[0]+2*(s[0]+s[2])>width+.001f || p.uv[1]+s[1]+s[2]>height+.001f)
                    throw new IllegalArgumentException("Invalid cube size or UV at piece "+i);
                var parent=data.computeIfAbsent(p.bone+":"+p.cloth,k->new ModelData()).getRoot();
                parent.addChild("p"+i++,ModelPartBuilder.create().uv(p.uv[0],p.uv[1])
                    .cuboid(o[0],o[1],o[2],s[0],s[1],s[2]),ModelTransform.of(a[0],a[1],a[2],r[0],r[1],r[2]));
            }
            Map<String,ModelPart> parts=new LinkedHashMap<>();
            for(var entry:data.entrySet()){
                parts.put(entry.getKey(),TexturedModelData.of(entry.getValue(),width,height).createModel());
            }
            next.put(name,new Outfit(Hongyuan.id("textures/entity/"+name+"_layers.png"),parts));
        }catch(IOException|RuntimeException ex){
            LOG.error("Cannot load {}. Retaining the last working geometry if present.",id,ex);
            if(sets.containsKey(name))next.put(name,sets.get(name));
        }
    }
    private static boolean valid(float[] point){
        return point!=null && point.length==3 && Float.isFinite(point[0]) &&
            Float.isFinite(point[1]) && Float.isFinite(point[2]);
    }

    static void cuff(boolean right,boolean slim,MatrixStack matrices,VertexConsumerProvider provider,int light){
        var set=sets.get("monarch");
        if(set==null)return;
        var cuff=set.parts.get(right?"R:-":"L:-");
        if(cuff==null)return;
        matrices.push();
        if(slim){
            int sign=right?1:-1;
            matrices.translate(-sign*.5f/16,0,0);
            matrices.scale(.78f,1,1);
            matrices.translate(sign/16f,0,0);
        }
        var vertices=provider.getBuffer(RenderLayer.getEntityCutoutNoCull(set.texture));
        cuff.render(matrices,vertices,light,OverlayTexture.DEFAULT_UV);
        matrices.pop();
    }

    @Override public void render(MatrixStack matrices,VertexConsumerProvider provider,int light,T actor,float phase,
        float amplitude,float tickDelta,float age,float yaw,float pitch){
        if(actor.isInvisible() || actor.isSpectator() || (!(actor instanceof Monarch) && !CourtClient.robed(actor)))return;
        var model=getContextModel();
        if(actor instanceof AbstractClientPlayerEntity player)
            Robe.of(player).render(player,model,matrices,provider,light);
        Outfit outfit=sets.get("monarch");
        if(outfit!=null){
            var buffer=provider.getBuffer(RenderLayer.getEntityCutoutNoCull(outfit.texture));
            for(var joint:outfit.parts.entrySet()){
                ModelPart arm=joint.getKey().charAt(0)=='R'?model.rightArm:model.leftArm;
                matrices.push();
                arm.rotate(matrices);
                joint.getValue().render(matrices,buffer,light,OverlayTexture.DEFAULT_UV);
                matrices.pop();
            }
        }
        CourtDress.render(actor,model,matrices,provider,light,Motions.pose(actor,tickDelta),age,phase,amplitude);
    }
}

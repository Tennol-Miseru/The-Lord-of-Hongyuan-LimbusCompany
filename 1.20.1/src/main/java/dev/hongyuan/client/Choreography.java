package dev.hongyuan.client;

import com.google.gson.Gson;
import dev.hongyuan.*;
import net.fabricmc.fabric.api.resource.*;
import net.minecraft.resource.*;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import org.slf4j.LoggerFactory;
import java.io.*;
import java.util.*;

/** Data only. Packs can edit the joint keys, but gameplay and cue timing stay server-side. */
final class Choreography implements SimpleSynchronousResourceReloadListener {
    private static final Map<String,Score.Book> books=new HashMap<>();
    static void register(){
        ResourceManagerHelper.get(ResourceType.CLIENT_RESOURCES).registerReloadListener(new Choreography());
    }
    @Override public Identifier getFabricId(){return Hongyuan.id("choreography");}
    @Override public void reload(ResourceManager manager){
        for(String name:List.of("monarch","hare","rooster","ram","horse","serpent"))
            books.put(name,read(manager,name,books.get(name)));
    }
    private static boolean valid(float[] a,int count){
        if(a==null || a.length!=count)return false;
        for(float f:a)if(!Float.isFinite(f)||Math.abs(f)>4096)return false;
        return true;
    }
    private static Score.Book read(ResourceManager manager,String file,Score.Book old){
        try(var in=manager.openAsReader(Hongyuan.id("animations/"+file+".json"))){
            var book=new Gson().fromJson(in,Score.Book.class);
            if(!book.poses().keySet().containsAll(Set.of("idle","run","hurt","evade","guard")))
                throw new IllegalArgumentException("Missing base pose");
            for(var e:book.poses().entrySet()){
                var p=e.getValue();
                var grip=p.hold();
                if(grip!=null && (!(grip.amount()>=0 && grip.amount()<=1) ||
                        !valid(new float[]{grip.shoulder(),grip.lift(),grip.slide(),grip.yaw(),grip.pitch()},5)))
                    throw new IllegalArgumentException("Invalid grip in "+e.getKey());
                for(var triple:List.of(p.body(),p.head(),p.main(),p.free(),p.right(),p.left(),p.blade()))
                    if(!valid(triple,3))throw new IllegalArgumentException("Invalid joint in "+e.getKey());
                if(!(p.carry()>=0 && p.carry()<=1) || file.equals("serpent")&&!valid(p.coil(),5) || !valid(p.cloak(),2)||!file.equals("monarch")&&!valid(p.off(),3) ||
                    !valid(new float[]{p.drop(),p.spin(),p.flip(),p.roll()},4))throw new IllegalArgumentException(e.getKey());
            }
            for(var c:book.clips().values()){
                int last=-1;
                for(var k:c.keys()){
                    if(k.t()<=last || !book.poses().containsKey(k.pose()))throw new IllegalArgumentException(k.toString());
                    last=k.t();
                }
                if(c.keys().length<2 || c.keys()[0].t()!=0 || last!=c.length())throw new IllegalArgumentException(c.source());
            }
            LoggerFactory.getLogger("Hongyuan/Motion").info("{}: {} poses, {} clips",file,book.poses().size(),book.clips().size());
            return book;
        }catch(IOException|RuntimeException e){
            LoggerFactory.getLogger("Hongyuan/Motion").error("Invalid animation file "+file,e);return old;
        }
    }
    static float ease(float x){float u=MathHelper.clamp(x,0,1);return u*u*(3-2*u);}
    private static float[] mix(float[] a,float[] b,float u,boolean weapon){
        if(a==null||b==null)return null;
        float[] c=new float[a.length];
        for(int j=0;j<c.length;j++){
            float d=b[j]-a[j];
            // Explicit cumulative haft rotations on the twirling keys pass through 360 degrees.
            boolean authored=weapon && j==0 && (Math.abs(a[j])>180||Math.abs(b[j])>180) && Math.abs(d)<200;
            c[j]=a[j]+(authored?d:MathHelper.wrapDegrees(d))*u;
        }
        return c;
    }
    private static Score.Hold blendHold(Score.Hold a,Score.Hold b,float u){
        if(a==null && b==null)return null;
        float weight=MathHelper.lerp(u,a==null?0:a.amount(),b==null?0:b.amount());
        if(a==null)a=b;
        if(b==null)b=a;
        return new Score.Hold(weight,MathHelper.lerpAngleDegrees(u,a.shoulder(),b.shoulder()),
                MathHelper.lerpAngleDegrees(u,a.lift(),b.lift()),MathHelper.lerp(u,a.slide(),b.slide()),
                MathHelper.lerpAngleDegrees(u,a.yaw(),b.yaw()),MathHelper.lerpAngleDegrees(u,a.pitch(),b.pitch()));
    }
    static Score.Pose blend(Score.Pose a,Score.Pose b,float u){
        if(u<=0)return a;if(u>=1)return b;
        return new Score.Pose(mix(a.body(),b.body(),u,false),mix(a.main(),b.main(),u,false),
            mix(a.free(),b.free(),u,false),mix(a.right(),b.right(),u,false),mix(a.left(),b.left(),u,false),
            mix(a.head(),b.head(),u,false),mix(a.blade(),b.blade(),u,true),mix(a.off(),b.off(),u,true),
            MathHelper.lerp(u,a.drop(),b.drop()),mix(a.cloak(),b.cloak(),u,false),
            MathHelper.lerp(u,a.spin(),b.spin()),MathHelper.lerp(u,a.flip(),b.flip()),MathHelper.lerp(u,a.roll(),b.roll()),
            MathHelper.lerp(u,a.hot(),b.hot()),MathHelper.lerp(u,a.blood(),b.blood()),mix(a.coil(),b.coil(),u,false),
            MathHelper.lerp(u,a.carry(),b.carry()),blendHold(a.hold(),b.hold(),u));
    }
    static Score.Pose key(String rig,Score.Key key){
        var book=books.get(rig);
        return book==null?null:book.poses().get(key.pose());
    }
    static Score.Clip clip(String rig,Signal.Move m){
        var book=books.get(rig);
        return book==null?null:book.clips().get(m.name());
    }
    static Score.Pose sample(String rig,Signal.Move move,float progress,float running,float hurt){
        return sample(rig,move,progress,running,hurt,null,false);
    }
    // A following cut replaces its first key with the live previous pose. Blending
    // the entire new clip back towards it would still pass through its idle key.
    static Score.Pose sample(String rig,Signal.Move move,float progress,float running,float hurt,Score.Pose first,boolean loop){
        var set=books.get(rig);
        if(set==null)return null;
        var poses=set.poses();
        var clip=move==null?null:set.clips().get(move.name());
        if(clip==null){
            var p=blend(poses.get("idle"),poses.get("run"),ease(running));
            return blend(p,poses.get("hurt"),ease(hurt));
        }
        float t=progress*clip.length();
        var keys=clip.keys();
        int i=1;
        while(i<keys.length-1 && t>keys[i].t())i++;
        var a=keys[i-1];var b=keys[i];
        float u=(t-a.t())/(b.t()-a.t());
        var start=i==1 && first!=null?first:poses.get(a.pose());
        var end=poses.get(b.pose());
        var turn=loop && i==1?poses.get("fore_turn"):null;
        if(turn!=null){
            // A quadratic arc takes the rigid arm around the rear hip and
            // keeps the long blade outside the coat when changing sides.
            u=ease(u);
            return blend(blend(start,turn,u),blend(turn,end,u),u);
        }
        return blend(start,end,.32f*u+.68f*ease(u));
    }
}


package dev.hongyuan.client;

import com.google.gson.Gson;
import dev.hongyuan.*;
import net.minecraft.client.render.*;
import net.minecraft.client.render.entity.model.EntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.resource.ResourceManager;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import org.joml.*;
import java.lang.Math;
import java.util.*;
import static dev.hongyuan.Signal.Move.*;

/** Hierarchical retainer rig. The lord has a separate PlayerEntityModel renderer. */
final class Figure<T extends LivingEntity> extends EntityModel<T> {
    private record Bones(String[] joints,int[] parents,String[][] bind,Map<String,float[][]> poses){}
    private record SetData(Identifier texture,Bones skeleton,Map<String,Surface> skin){}
    private record Bind(String first,String second,float blend){}
    private static final Map<String,SetData> figures=new HashMap<>();
    private static final String[] STEPS={"walkR","walkMidL","walkRiseL","walkL","walkMidR","walkRiseR"};
    private static final float RAD=Motions.RAD;
    private static final int BRIGHT=LightmapTextureManager.MAX_LIGHT_COORDINATE;
    private final Map<String,Matrix4f> space=new HashMap<>();
    private final List<Matrix4f> matrices=new ArrayList<>();
    private SetData data;
    private boolean mao,opened,rooster,serpent;
    private static final int COILS=32;
    private final Matrix4f[] scales=new Matrix4f[COILS];
    private static final String[] SCALE_KEYS=new String[COILS];
    static {Arrays.setAll(SCALE_KEYS,i->"scale"+i);}
    private int links;
    private float draw;
    private Score.Pose pose;

    static void load(ResourceManager manager){
        for(String name:List.of("mao","rooster","ram","horse","serpent")){
            try(var in=manager.openAsReader(Hongyuan.id("animations/"+name+".skeleton.json"))){
                var book=new Gson().fromJson(in,Bones.class);
                int n=book.joints.length;
                if(n!=book.parents.length||n<16||n>256)throw new IllegalArgumentException("Invalid skeleton");
                for(int i=0;i<n;i++)if(book.parents[i]>=i||book.parents[i]<-1)
                    throw new IllegalArgumentException("Circular hierarchy");
                for(var pose:book.poses.values()){
                    if(pose.length!=n)throw new IllegalArgumentException("Joint count");
                    for(var part:pose){
                        if(part.length!=7&&part.length!=10)throw new IllegalArgumentException("Placement");
                        for(float f:part)if(!Float.isFinite(f))throw new IllegalArgumentException("Non-finite joint");
                    }
                }
                var skin=Surface.load(manager,name,Map.of());
                for(var link:book.bind)if(!skin.containsKey(link[1]) || !Arrays.asList(book.joints).contains(link[0]))
                    throw new IllegalArgumentException(Arrays.toString(link));
                figures.put(name,new SetData(Hongyuan.id("textures/gear/"+name+".png"),book,skin));
            }catch(Exception ex){
                org.slf4j.LoggerFactory.getLogger("Hongyuan/Figure").error("Cannot load "+name,ex);
            }
        }
    }
    static Identifier texture(LivingEntity e){
        var data=figures.get(Motions.hare(e)?"mao":Motions.rig(e));
        return data==null?Hongyuan.id("textures/gear/mao.png"):data.texture;
    }
    // The renderer consumes each joint immediately, so interpolation temporaries
    // can be reused across bones and across frames of this model.
    private final Quaternionf poseQ=new Quaternionf(),walkQ=new Quaternionf(),tempQ=new Quaternionf();
    private final Vector3f poseV=new Vector3f(),walkV=new Vector3f(),tempV=new Vector3f();
    private static Quaternionf rotation(float[] a,Quaternionf out){return out.set(a[3],a[4],a[5],a[6]).normalize();}
    private Quaternionf turn(float[] a,float[] b,float f,Quaternionf out){
        rotation(a,out);return a==b?out:out.slerp(rotation(b,tempQ),f);
    }
    private static Vector3f center(float[] a,float[] b,float f,Vector3f out){
        return out.set(MathHelper.lerp(f,a[0],b[0]),MathHelper.lerp(f,a[1],b[1]),MathHelper.lerp(f,a[2],b[2]));
    }
    private static Bind motion(Timing t){
        if(t==null)return new Bind("idle","idle",0);
        var clip=Choreography.clip(t.rig(),t.move());
        if(clip==null)return new Bind("idle","idle",0);
        float time=t.progress()*clip.length();
        var keys=clip.keys();int i=1;while(i<keys.length-1 && time>keys[i].t())i++;
        var prev=keys[i-1];var next=keys[i];
        float x=(time-prev.t())/(next.t()-prev.t());
        return new Bind(prev.pose(),next.pose(),x*.32f+.68f*Choreography.ease(x));
    }
    record Timing(String rig,Signal.Move move,float progress){}
    @Override public void setAngles(T e,float phase,float speed,float age,float yaw,float pitch){
        mao=Motions.hare(e);
        String rig=Motions.rig(e);
        rooster=rig.equals("rooster");serpent=rig.equals("serpent");links=0;
        data=figures.get(mao?"mao":rig);
        if(data==null)return;
        float delta=age-(float)Math.floor(age);
        Timing t=Motions.timing(e,delta);
        pose=Motions.pose(e,delta);
        if(pose==null)pose=Choreography.sample(rig,null,0,0,0);
        if(pose==null){data=null;return;}
        opened=mao && Motions.unlocked(e,delta);
        draw=mao?Motions.inHand(e,delta):0;
        var book=data.skeleton;
        var key=motion(t);
        var idle=book.poses.get("idle");
        var from=book.poses.getOrDefault(key.first,idle);
        var to=book.poses.getOrDefault(key.second,idle);
        float rush=Motions.rush(e,delta);
        float walk=t==null?Motions.stride(e,delta)*(1-rush):0;
        float[][] dash=book.poses.get("run");
        float hurt=t==null?Choreography.ease(Math.min(e.hurtTime/6f,(10-e.hurtTime+delta)/2)):0;
        double frame=phase*.6662*6./(Math.PI*2);
        int index=(int)Math.floor(frame);
        var step=book.poses.get(STEPS[Math.floorMod(index,6)]);
        var next=book.poses.get(STEPS[Math.floorMod(index+1,6)]);
        // Cosine, in phase with vanilla legs. Six poses contain opposite hip rotations at
        // +1, +1/2, -1/2, -1, -1/2, +1/2. Vary the arc, never the knee angle.
        double start=Math.cos(index*(Math.PI/3));
        double end=Math.cos((index+1)*(Math.PI/3));
        float sub=(float)((Math.cos(frame*(Math.PI/3))-start)/(end-start));
        float arc=MathHelper.clamp(speed/.64f,0,1);
        float pulse=t==null?.063f*MathHelper.sin(age*.095f):0;
        space.clear();
        for(int i=0;i<book.joints.length;i++){
            if(matrices.size()<=i)matrices.add(new Matrix4f());
            String joint=book.joints[i];
            var m=matrices.get(i);
            if(book.parents[i]>=0)m.set(matrices.get(book.parents[i]));else m.identity();
            Vector3f p=center(from[i],to[i],key.blend,poseV);
            var q=turn(from[i],to[i],key.blend,poseQ);
            if(walk>.001f){
                p.lerp(center(step[i],next[i],sub,walkV),walk);
                var stepTurn=turn(step[i],next[i],sub,walkQ);
                if(joint.startsWith("thigh"))stepTurn.slerp(tempQ.identity(),1-arc);
                q.slerp(stepTurn,walk);
            }
            if(rush>.001f){
                p.lerp(tempV.set(dash[i][0],dash[i][1],dash[i][2]),rush);
                q.slerp(rotation(dash[i],tempQ),rush);
            }
            if(hurt>.001f){
                var injury=book.poses.get("hurt")[i];
                p.lerp(tempV.set(injury[0],injury[1],injury[2]),hurt);
                q.slerp(rotation(injury,tempQ),hurt);
            }
            if(joint.equals("body"))p.y+=pulse;
            m.translate(p.div(16f)).rotate(q);
            if(from[i].length==10 && to[i].length==10){
                Vector3f scale=poseV.set(from[i][7],from[i][8],from[i][9])
                    .lerp(tempV.set(to[i][7],to[i][8],to[i][9]),key.blend);
                if(walk>.001f)scale.lerp(walkV.set(step[i][7],step[i][8],step[i][9])
                    .lerp(tempV.set(next[i][7],next[i][8],next[i][9]),sub),walk);
                if(rush>.001f)scale.lerp(tempV.set(dash[i][7],dash[i][8],dash[i][9]),rush);
                if(hurt>.001f){
                    var hurtPart=book.poses.get("hurt")[i];
                    scale.lerp(tempV.set(hurtPart[7],hurtPart[8],hurtPart[9]),hurt);
                }
                m.scale(scale);
            }
            if(joint.equals("head") && t==null){
                m.rotateY(RAD*MathHelper.clamp(yaw*.62f,-29,29)).rotateX(RAD*MathHelper.clamp(pitch*.52f,-15,15));
            }
            if(joint.startsWith("fringe")||joint.startsWith("streamer")||joint.startsWith("tail")||joint.equals("cord"))
                m.rotateZ((.041f+.064f*walk)*MathHelper.sin(age*.12f+(joint.endsWith("R")?0:2.3f)));
            if(joint.startsWith("train")||joint.equals("pony"))
                m.rotateX(.016f*MathHelper.sin(age*.094f)+(t==null?.027f:0));
            if(joint.equals("mane")||joint.equals("hair")||joint.equals("scarf")){
                float phaseOffset=joint.equals("scarf")?1.9f:joint.equals("hair")?.9f:0;
                m.rotateY((.054f+.077f*walk)*MathHelper.sin(age*.113f+phaseOffset));
                m.rotateX((.018f+.041f*walk)*MathHelper.sin(age*.16f+phaseOffset));
            }
            space.put(joint,m);
        }
        // Replant only during poses with articulated legs. Walking boots rotate with the thigh.
        if(walk<=.001f || hurt>.001f || rush>.001f){
            plantFoot("R");
            plantFoot("L");
        }
        if(!mao){
            // Interpolate the two wrist angles in chest space. Keep the grips pinned to
            // the solved palms even while a bent elbow rolls through the next key.
            lockWrist("R",pose.blade());
            lockWrist("L",pose.off());
            if(serpent && pose.coil()!=null && pose.coil()[0]>.001f)extend(e,delta,age);
            if(rooster && pose.blood()>.001f)space.get("weaponR").scale(1,1,pose.blood());
            return;
        }
        var hand=space.get("handR");
        var orientation=Motions.weapon(pose.blade(),1);
        var main=new Matrix4f().translation(hand.getTranslation(new Vector3f())).rotate(orientation);
        space.put("main",main.scale(1.19f));
        if(mao){
            var back=space.get("back");
            var free=space.get("handL");
            var anchor=back.getTranslation(new Vector3f()).lerp(free.getTranslation(new Vector3f()),draw);
            // Route the hilt past the shoulder; a straight cross-fade drags the sealed tip through the floor.
            float reach=(float)Math.sin(draw*Math.PI);
            anchor.add(.76f*reach,-.94f*reach,.21f*reach);
            var rotation=back.getNormalizedRotation(new Quaternionf()).slerp(Motions.weapon(pose.off(),1),draw);
            space.put("off",new Matrix4f().translation(anchor).rotate(rotation).scale(1.16f));
        }
    }
    /** The hand stays on the haft. A chain of socketed, turning scales fills the space from the sleeve
     * to the moving hand. Only the server chooses the destination. Model units are blocks, Y down. */
    private void extend(T e,float delta,float age){
        float[] a=pose.coil();
        var aim=Motions.aim(e);
        var pos=e.getLerpedPos(delta).add(Motions.entry(e,delta));
        float distance=aim==null?4f:MathHelper.clamp((float)aim.subtract(pos).horizontalLength(),1.8f,14f);
        float height=aim==null?.82f:MathHelper.clamp((float)(aim.y-pos.y),.22f,4);
        var hand=space.get("handL");var weapon=space.get("weaponL");
        var start=hand.getTranslation(new Vector3f());
        var tip=weapon.transformDirection(new Vector3f(0,-1.41f/16,-42.53f/16));
        var goal=new Vector3f(MathHelper.clamp(-tip.x,-1.68f,1.68f)+a[3],
            MathHelper.clamp(1.5f-height-tip.y,-1.89f,1.04f)-a[2],Math.min(-.87f,-distance-tip.z));
        var end=new Vector3f(start).lerp(goal,a[0]);
        end.y=Math.min(1.383f-Math.max(0,tip.y),end.y);
        hand.setTranslation(end);weapon.setTranslation(end);
        Vector3f previous=start;
        for(int i=1;i<=COILS;i++){
            float u=(float)i/COILS,q=u*MathHelper.TAU*a[4],wave=MathHelper.sin(u*MathHelper.PI);
            var p=new Vector3f(start).lerp(end,u);
            p.x+=wave*(.58f*a[1]*MathHelper.sin(q+age*.101f)+.089f*a[0]*MathHelper.cos(age*.137f+u*8));
            p.y=Math.min(1.318f,p.y+wave*(a[1]*MathHelper.sin(q-.91f+age*.053f)+.064f*a[0]*MathHelper.sin(age*.171f+u*13)));
            p.z+=wave*a[1]*.4f*MathHelper.cos(q+age*.071f);
            var axis=p.sub(previous,new Vector3f());
            float len=axis.length();
            if(len<.001f)continue;
            axis.div(len);
            float ripple=MathHelper.sin(19*u-age*.51f);
            float radius=(1.47f-.47f*u+.099f*ripple)*(.63f+.37f*a[0]);
            if(scales[links]==null)scales[links]=new Matrix4f();
            var transform=scales[links].translation(previous)
                .rotate(new Quaternionf().rotationTo(0,1,0,axis.x,axis.y,axis.z))
                .rotateY(8*u-age*.15f).scale(radius,16*len,radius);
            space.put(SCALE_KEYS[links++],transform);
            previous=p;
        }
    }
    private void lockWrist(String side,float[] angles){
        var anchor=space.get("hand"+side).getTranslation(new Vector3f());
        space.get("weapon"+side).translation(anchor).rotate(Motions.weapon(angles,1));
    }
    /** Key poses have planted soles. Quaternion interpolation between two bent knees can still
     * push the ankle below the floor. Solve the two links again, preserving the original roll. */
    private void plantFoot(String side){
        Matrix4f thigh=space.get("thigh"+side),shin=space.get("calf"+side),sole=space.get("foot"+side);
        float a=sole.m01()*1.58f, b=sole.m21()*2.34f;
        float floor=1.499f-(1.3f*sole.m11()-1.02f*sole.m21()+(float)Math.sqrt(a*a+b*b))/16f;
        if(sole.m31()<=floor)return;
        Vector3f hip=thigh.getTranslation(new Vector3f()),knee=shin.getTranslation(new Vector3f());
        Vector3f ankle=sole.getTranslation(new Vector3f()),goal=new Vector3f(ankle.x,floor,ankle.z);
        Vector3f upper=knee.sub(hip,new Vector3f()),lower=ankle.sub(knee,new Vector3f());
        Vector3f axis=goal.sub(hip,new Vector3f());
        float dist=axis.length(),len1=upper.length(),len2=lower.length();
        if(dist<1e-4f||len1<1e-4f||len2<1e-4f)return;
        axis.div(dist);
        dist=MathHelper.clamp(dist,Math.abs(len1-len2)+.0001f,len1+len2-.0001f);
        goal.set(hip).fma(dist,axis);
        Vector3f pole=new Vector3f(upper).fma(-upper.dot(axis),axis);
        if(pole.lengthSquared()<1e-6f){
            pole.set(side.equals("R")?-.3f:.3f,0,-1);
            pole.fma(-pole.dot(axis),axis);
            if(pole.lengthSquared()<1e-6f)return;
        }
        float along=(len1*len1-len2*len2+dist*dist)/(2*dist);
        float bend=(float)Math.sqrt(Math.max(0,len1*len1-along*along));
        Vector3f joint=new Vector3f(hip).fma(along,axis).fma(bend,pole.normalize());
        redirect(thigh,hip,upper,joint.sub(hip,new Vector3f()));
        redirect(shin,joint,lower,goal.sub(joint,new Vector3f()));
        sole.setTranslation(goal);
    }
    private static void redirect(Matrix4f m,Vector3f origin,Vector3f initial,Vector3f target){
        var q=new Quaternionf().rotationTo(initial,target).mul(m.getNormalizedRotation(new Quaternionf()));
        m.rotation(q.normalize()).setTranslation(origin);
    }
    private void piece(MatrixStack m,VertexConsumer out,int light,int overlay,int color,String bone,String name,boolean stroke){
        var mesh=data.skin.get(stroke?name+"#":name);
        if(mesh==null)return;
        var transform=space.get(bone);
        m.push();
        m.translate(transform.m30(),transform.m31(),transform.m32());
        m.multiply(transform.getUnnormalizedRotation(tempQ));
        var scale=transform.getScale(tempV);
        if(Math.abs(scale.x-1)+Math.abs(scale.y-1)+Math.abs(scale.z-1)>.002f)m.scale(scale.x,scale.y,scale.z);
        mesh.submit(m,out,light,overlay,stroke?0xff211926:color);
        m.pop();
    }
    @Override public void render(MatrixStack matrices,VertexConsumer vertices,int light,int overlay,float red,float green,float blue,float alpha){
        int color=((int)(255*alpha)<<24)|((int)(255*red)<<16)|((int)(255*green)<<8)|(int)(255*blue);
        assemble(matrices,vertices,light,overlay,color,false);
    }
    void shine(MatrixStack m,VertexConsumer out){
        if(data==null)return;
        if(rooster){
            if(pose.hot()>=.5f)piece(m,out,BRIGHT,OverlayTexture.DEFAULT_UV,0xffeb9842,"weaponL","flame",false);
            if(pose.blood()>.001f)piece(m,out,BRIGHT,OverlayTexture.DEFAULT_UV,0xffff8060,"weaponR","blood",false);
        }
        if(serpent)for(int i=0;i<links;i++)
            piece(m,out,BRIGHT,OverlayTexture.DEFAULT_UV,0xffb542fa,SCALE_KEYS[i],"pulse",false);
        if(!opened||!mao)return;
        piece(m,out,BRIGHT,OverlayTexture.DEFAULT_UV,0xffffe38b,"head","eye",false);
        piece(m,out,BRIGHT,OverlayTexture.DEFAULT_UV,0xfffae26c,"main","gilded",false);
        piece(m,out,BRIGHT,OverlayTexture.DEFAULT_UV,0xffffb181,"off","open",false);
    }
    void assemble(MatrixStack m,VertexConsumer out,int light,int overlay,int color,boolean stroke){
        if(data==null)return;
        for(var link:data.skeleton.bind)piece(m,out,light,overlay,color,link[0],link[1],stroke);
        if(rooster){
            boolean hot=pose.hot()>=.5f;
            piece(m,out,hot?BRIGHT:light,overlay,color,"weaponL",hot?"flame":"cold",stroke);
            if(pose.blood()>.001f)piece(m,out,BRIGHT,overlay,color,"weaponR","blood",stroke);
        }
        if(serpent && !stroke)for(int i=0;i<links;i++){
            piece(m,out,BRIGHT,overlay,color,SCALE_KEYS[i],"coil",false);
            piece(m,out,BRIGHT,overlay,color,SCALE_KEYS[i],"pulse",false);
        }
        if(!mao)return;
        piece(m,out,light,overlay,color,"handL",draw<.42?"fingers":"hand",stroke);
        if(mao){
            piece(m,out,light,overlay,color,"main","grip",stroke);
            piece(m,out,opened?BRIGHT:light,overlay,color,"main",opened?"gilded":"sword",stroke);
            piece(m,out,light,overlay,color,"off","hilt",stroke);
            piece(m,out,opened?BRIGHT:light,overlay,color,"off",opened?"open":"wrapped",stroke);
            if(opened)piece(m,out,BRIGHT,overlay,color,"head","eye",stroke);
        }
    }
}


package dev.hongyuan.client;

import dev.hongyuan.Score;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.util.SkinTextures;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.math.MathHelper;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import static dev.hongyuan.client.Motions.RAD;

/** Grip in player model units. Solve once in right-handed space, then mirror the pose as usual. */
final class PoleGrip {
    static final float PALM=8.6f, HALF_GAP=3.4f;
    static boolean slim(LivingEntity e){
        return e instanceof AbstractClientPlayerEntity player && player.getSkinTextures().model()==SkinTextures.Model.SLIM;
    }
    static float weight(Score.Pose p){
        return p.hold()==null?0:p.hold().amount();
    }
    static float slide(Score.Pose p,float original){
        return p.hold()==null?original:MathHelper.lerp(weight(p),original,(p.hold().slide()+HALF_GAP)/16);
    }
    private static Quaternionf rotate(float[] angle){
        return new Quaternionf().rotationZYX(angle[2]*RAD,angle[1]*RAD,angle[0]*RAD);
    }
    private static float[] point(float[] start,float side,Vector3f aim,float amount){
        var target=new Quaternionf().rotationTo(new Vector3f(side,PALM,0),aim);
        var q=rotate(start).slerp(target,amount).normalize();
        // Invert the player's Rz * Ry * Rx basis. In the bundled JOML 1.10.5,
        // getEulerAnglesZYX uses +y*y in the pitch denominator, moving the palm.
        float x=(float)Math.atan2(q.w*q.x+q.y*q.z,.5f-q.x*q.x-q.y*q.y);
        float y=(float)Math.asin(MathHelper.clamp(2*(q.w*q.y-q.x*q.z),-1f,1f));
        float z=(float)Math.atan2(q.w*q.z+q.x*q.y,.5f-q.y*q.y-q.z*q.z);
        return new float[]{x/RAD,y/RAD,z/RAD};
    }
    static Score.Pose apply(Score.Pose p,boolean both,boolean slim){
        if(p==null || p.hold()==null)return p;
        var hold=p.hold();
        float u=hold.amount();
        if(!both || u<=0)return p.gripping(p.body(),p.main(),p.free(),p.blade(),null);

        float[] body=p.body().clone(),blade=p.blade().clone();
        body[1]=MathHelper.lerpAngleDegrees(u,body[1],hold.shoulder());
        blade[0]=MathHelper.lerpAngleDegrees(u,blade[0],hold.yaw());
        blade[1]=MathHelper.lerpAngleDegrees(u,blade[1],hold.pitch());
        var axis=Motions.weapon(blade,1).transform(new Vector3f(0,0,-1));

        // For a fixed hand spacing, the grip midpoint lies on the intersection of
        // two equal spheres centred half a grip apart from the shoulder pivots.
        // Choose the front of that circle and raise/lower it with the authored lift.
        var span=rotate(body).transform(new Vector3f(-10,0,0)).fma(2*HALF_GAP,axis);
        float width=slim?.5f:1;
        float r2=PALM*PALM+width*width-.25f*span.lengthSquared();
        if(r2<=0 || span.x*span.x+span.z*span.z<1e-5f)
            return p.gripping(p.body(),p.main(),p.free(),p.blade(),null);
        var front=new Vector3f(-span.z,0,span.x).normalize();
        var up=new Vector3f(span).cross(front).normalize();
        float lift=hold.lift()*RAD;
        var mid=front.mul((float)Math.cos(lift)).fma((float)Math.sin(lift),up).mul((float)Math.sqrt(r2));
        float[] main=point(p.main(),-width,new Vector3f(mid).fma(-.5f,span),u);
        float[] support=point(p.free(),width,mid.fma(.5f,span),u);
        return p.gripping(body,main,support,blade,hold);
    }
}

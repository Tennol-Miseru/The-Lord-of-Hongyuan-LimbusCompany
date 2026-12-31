package dev.hongyuan.client;

import dev.hongyuan.Score;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Arm;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import static dev.hongyuan.client.Motions.RAD;

/** Measure the sharpened local +X side after the player and item display transforms. */
final class EdgeCheck {
    private static Matrix4f blade(int id,float dt,int side,boolean first){
        if(first){
            var stack=new MatrixStack();
            if(!BladeSwing.draw(id,dt,side,stack))throw new IllegalStateException("Missing first person swing");
            return new Matrix4f(stack.peek().getPositionMatrix())
                    .translate(side*BladeSwing.X,BladeSwing.Y,BladeSwing.Z)
                    .rotateXYZ(side*90*RAD,54.7f*RAD,(side==1?-112:68)*RAD);
        }
        boolean slim=PoleGrip.slim(net.minecraft.client.MinecraftClient.getInstance().player);
        float width=slim?.5f:1,h=slim?-9.5f:-10;
        var p=BladeSwing.body(id,dt,Choreography.sample("monarch",null,0,0,0),true,slim);
        var shoulder=turn(p.body(),side).transform(new Vector3f(-5*side,h,0));
        var fist=new Vector3f(-side,10,-2).lerp(new Vector3f(-side*width,PoleGrip.PALM,0),PoleGrip.weight(p));
        var palm=turn(p.main(),side).transform(fist)
                .add(shoulder).add(0,12+p.drop(),0).div(16);
        var q=Motions.weapon(p.blade(),side);
        if(PoleGrip.weight(p)>.9999f){
            var leading=turn(p.free(),side).transform(new Vector3f(side*width,PoleGrip.PALM,0))
                    .add(turn(p.body(),side).transform(new Vector3f(5*side,h,0)))
                    .add(0,12+p.drop(),0).div(16);
            var held=new Vector3f(palm).add(q.transform(new Vector3f(0,0,-2*PoleGrip.HALF_GAP/16)));
            if(held.distance(leading)>.001f)throw new IllegalStateException("Hand gap "+held.distance(leading));
        }
        return new Matrix4f().rotationZ((float)Math.PI).translate(palm).rotate(q)
                .translate(0,0,-PoleGrip.slide(p,Motions.shaft(palm.y,q,1.07f))).rotateX(-90*RAD).rotateY(-90*RAD);
    }
    private static Quaternionf turn(float[] a,int side){
        return new Quaternionf().rotationZYX(side*a[2]*RAD,side*a[1]*RAD,a[0]*RAD);
    }
    private static Vector3f point(Matrix4f m){
        return m.transformPosition(new Vector3f(0,18.6f*1.07f/16f,0));
    }
    static void measure(int id,Arm hand,Figure.Timing timing,int frame){
        int side=hand==Arm.LEFT?-1:1;
        var clip=Score.find(timing.move());
        float contact=clip.beats()[0].t()-clip.length()*timing.progress();
        for(boolean first:new boolean[]{false,true}){
            double atHit=0,max=0;
            float x=0;
            for(int i=-6;i<=6;i++){
                float t=contact+i*.1f;
                var m=blade(id,t,side,first);
                var edge=m.transformDirection(new Vector3f(1,0,0)).normalize();
                var axis=m.transformDirection(new Vector3f(0,1,0)).normalize();
                var v=point(blade(id,t+.04f,side,first)).sub(point(blade(id,t-.04f,side,first)));
                v.fma(-v.dot(axis),axis).normalize();
                double degrees=Math.toDegrees(edge.angle(v));
                max=Math.max(max,degrees);
                if(i==0){atHit=degrees;x=point(m).x;}
            }
            System.out.printf(java.util.Locale.ROOT,
                    "[COURT-QA] EDGE %d %s %s %s contact=%.2f near=%.2f x=%.3f%n",
                    frame,timing.move(),hand,first?"eye":"body",atHit,max,x);
        }
    }
}

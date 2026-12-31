package dev.hongyuan.client;

import dev.hongyuan.Score;
import dev.hongyuan.Hongyuan;
import dev.hongyuan.Signal.Move;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.Arm;
import net.minecraft.util.math.MathHelper;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.HashMap;
import java.util.Map;
import static dev.hongyuan.Signal.Move.*;
import static dev.hongyuan.client.Motions.RAD;

/** Left-click motion. Both views use the same stroke clock. The opening strike deals damage on press. */
final class BladeSwing {
    // Keep the low and high end poses readable through a slightly delayed
    // follow-up. An arriving cue still starts immediately from the live pose.
    private static final int HOLD=3, SETTLE=8;
    // Local +Y runs up the haft. The belly of the sharpened +X edge is 18.6 model units up.
    private static final float BELLY=18.6f*1.07f/16;
    private static final Map<Integer,Stroke> strokes=new HashMap<>();
    // Rest uses the item's own firstperson_righthand transform. The blade is the same
    // physical length in both cameras. Only the grip and its orientation move.
    static final float X=.56f-1.33f/16,Y=-.52f+3f/16,Z=-.72f-2f/16;
    private record Grip(float t,float x,float y,float z,float yaw,float pitch,float roll){
        Quaternionf rotation(int side){
            // Same basis as Motions.wrist -> held item -> thirdperson_righthand.
            var q=new Quaternionf().rotationZ(MathHelper.PI)
                    .rotateY(yaw*RAD).rotateX(pitch*RAD).rotateZ(roll*RAD)
                    .rotateX(-MathHelper.HALF_PI).rotateY(-MathHelper.HALF_PI);
            if(side<0){q.y=-q.y;q.z=-q.z;}
            return q;
        }
        void apply(MatrixStack m,int side){
            m.translate(side*x,y,z);
            m.multiply(rotation(side).mul(REST.rotation(side).conjugate()));
            m.translate(-side*X,-Y,-Z);
        }
        Vector3f centre(){
            return rotation(1).transform(new Vector3f(0,BELLY,0)).add(x,y,z);
        }
        float edgeRoll(Vector3f travel,float weight){
            // In blade space, Y motion is sliding along the haft. The remaining XZ
            // component gives the roll that leads with the edge without moving the tip.
            rotation(1).transformInverse(travel);
            if(travel.x*travel.x+travel.z*travel.z<1e-8f)return roll;
            return roll+weight*(float)Math.atan2(travel.z,travel.x)/RAD;
        }
        Grip at(float time){return new Grip(time,x,y,z,yaw,pitch,roll);}
    }
    // The item transform Rz(-35.3) Rx(-22) Ry(90), expressed in the wrist basis above.
    private static final Grip REST=new Grip(0,X,Y,Z,55.03954f,-49.17498f,-62.11776f);
    private static Vector3f turn(float[] a,Vector3f v){
        return new Quaternionf().rotationZYX(a[2]*RAD,a[1]*RAD,a[0]*RAD).transform(v);
    }
    private static Vector3f palm(Score.Pose pose,boolean slim,float grip){
        var finger=new Vector3f(-1,10,-2).lerp(new Vector3f(slim?-.5f:-1,PoleGrip.PALM,0),grip);
        return turn(pose.body(),new Vector3f(-5,slim?-9.5f:-10,0))
                .add(turn(pose.main(),finger))
                .add(0,12+pose.drop(),0).mul(-1/16f,-1/16f,1/16f);
    }
    private static Grip model(Score.Pose pose,float time,boolean slim){
        var hand=palm(pose,slim,PoleGrip.weight(pose));
        var blade=pose.blade();
        var q=Motions.weapon(blade,1);
        float slide=PoleGrip.slide(pose,Motions.shaft(-hand.y,q,1.07f));
        hand.add(q.transform(new Vector3f(0,0,-slide)).mul(-1,-1,1));
        return new Grip(time,hand.x,hand.y,hand.z,blade[0],blade[1],blade[2]);
    }
    private static Grip camera(Move move,Score.Pose pose,float time,boolean impact,boolean both){
        if(pose.carry()>=.999f)return REST.at(time);
        // Project the third-person shoulder and palm into eye space. A full backswing
        // passes behind the head, so fold its yaw into the front hemisphere of the lens.
        var hand=palm(pose,false,0);
        float[] blade=pose.blade();
        // A long guandao leaves the field of view before the wrists finish
        // the stroke. Only the projecting wooden haft crosses the lower edge.
        // The same rotation drives the model and both fists, including lefties.
        if(move.plain()){
            float lean=move==FRONT_B?-1:1;
            if(impact){
                float cx=.17f*lean;
                float yaw=(float)Math.asin(-cx/BELLY)/RAD;
                return new Grip(time,cx,-.23f,-.79f,yaw,0,blade[2]);
            }
            if(blade[1]>20)return new Grip(time,.07f*lean,-.47f,-.76f,-30*lean,63,blade[2]);
            if(blade[1]<-30)return new Grip(time,.31f*lean,-.15f,-.68f,30*lean,-68,blade[2]);
            if(move==FRONT_C)return new Grip(time,.36f,-.27f,-.76f,36,-24,blade[2]);
            return new Grip(time,.13f,-.32f,-.79f,blade[0],blade[1],blade[2]);
        }
        if(!impact && blade[1]>=13 && blade[0]<-40){
            // Stay low through the hip reversal, including the start of the backcut.
            boolean chop=move==CUT_C;
            float down=chop?60:48;
            return new Grip(time,chop?.04f:-.08f,-.465f,-.76f,
                    Math.max(-72,blade[0]*.85f),down,blade[2]);
        }
        float x=.12f+.72f*hand.x,y=-.06f+.31f*(hand.y-.125f);
        float z=-.74f+.20f*hand.z;
        float yaw=(float)Math.atan(MathHelper.wrapDegrees(blade[0])*RAD)/RAD;
        float pitch=blade[1]*(blade[1]>0?.70f:.94f);
        if(both && !impact && pose.hold()!=null && pitch<0){
            // Keep the rear grip on the dominant side of the reticle when the blade rises.
            float lift=pose.hold().amount()*Choreography.ease(-pitch/28);
            float high=Choreography.ease((yaw-22)/38);
            x=MathHelper.lerp(lift,x,.445f+.06f*Choreography.ease((yaw+8)/28));
            y=MathHelper.lerp(lift,y,Math.min(y,-.155f));
            // Show the gap between both fists at the top of a rising cut.
            if(move==CUT_C){
                // Preserve the visible lateral travel from over the shoulder.
                yaw-=9*lift;
            }else{
                yaw=MathHelper.lerp(lift,yaw,Math.min(yaw,6)-12*high);
                pitch-=11*lift*high;
            }
        }
        if(!impact && (move==CUT_B || move==CUT_C) && blade[0]>75 && blade[1]<-32){
            // Let the high return actually clear the top edge of the view.
            return new Grip(time,.38f,-.135f,-.69f,47,-69,blade[2]);
        }
        if(impact){
            // Both the forehand and the return must cross the same place just below
            // the reticle. Compensate for the different shoulder positions.
            pitch=(float)Math.asin(MathHelper.clamp((y+.23f)/BELLY,-.9f,.9f))/RAD;
            yaw=(float)Math.asin(MathHelper.clamp(-x/(BELLY*Math.cos(pitch*RAD)),-.9,.9))/RAD;
        }
        return new Grip(time,x,y,z,yaw,pitch,blade[2]);
    }
    // The world model carries the head behind the hips when the combo wraps.
    // Move below the lens on that return, so there is no extra slash across the aim.
    private static Grip recover(float time){
        return new Grip(time,.40f,-.41f,-.98f,10,26,-39);
    }
    private static float opening(float time){
        // Three ticks to turn out of the previous follow-through, one more to
        // finish lifting the blade. Subsequent keys and the hit clock stay fixed.
        return time<3?time*2/3:time<4?2+2*(time-3):time;
    }
    // Take the poses and timestamps from the very same clip as the player model.
    private static Grip[] path(Move move,Grip actual,float hit,boolean both,boolean loop){
        var clip=Choreography.clip("monarch",move);
        if(clip==null)return new Grip[]{REST};
        var keys=clip.keys();
        var track=new Grip[keys.length+2+(loop?1:0)+(move==CUT_C?1:0)];
        int n=0;
        track[n++]=actual.at(0);
        if(loop)track[n++]=recover(1.15f);
        for(int i=1;i<keys.length;i++){
            var k=keys[i];
            float time=10f*k.t()/clip.length();
            if(loop && i==1 && time==2)time=3;
            track[n++]=camera(move,Choreography.key("monarch",k),time,time==hit,both);
        }
        track[n]=track[n-1].at(10+HOLD);
        n++;
        if(move==CUT_C)track[n++]=recover(10+HOLD+SETTLE*.42f);
        track[n]=REST.at(10+HOLD+SETTLE);
        // A return stroke can cross the +/-180 seam. Never take the long way round.
        for(int i=1;i<track.length;i++){
            var a=track[i-1];var b=track[i];
            track[i]=new Grip(b.t,b.x,b.y,b.z,b.yaw,b.pitch,a.roll+MathHelper.wrapDegrees(b.roll-a.roll));
        }
        return track;
    }

    // Shape-preserving Hermite tangents. A blade passes through each hit instead of
    // slowing to a stop on every key. Extrema and the two hand-offs have zero velocity.
    private static float slope(float a,float b){return a*b<=0?0:2*a*b/(a+b);}
    private static float curve(float p,float a,float b,float q,float before,float span,float after,float u){
        float d=(b-a)/span;
        float enter=before==0?0:slope((a-p)/before,d);
        float exit=after==0?0:slope(d,(q-b)/after);
        return a+(b-a)*u*u*(3-2*u)+span*u*(1-u)*((1-u)*enter-u*exit);
    }
    private static Grip sample(Grip[] path,float t){
        if(t<=0)return path[0];
        int last=path.length-1;
        if(t>=path[last].t)return path[last];
        int i=1;while(i<last && path[i].t<t)i++;
        Grip a=path[i-1],b=path[i],p=path[Math.max(0,i-2)],q=path[Math.min(last,i+1)];
        float s=a.t-p.t,h=b.t-a.t,k=q.t-b.t,u=(t-a.t)/h;
        // A queued follow-up takes precedence over the optional recovery after tick ten.
        if(a.t==10)s=0;
        if(b.t==10)k=0;
        return new Grip(t,curve(p.x,a.x,b.x,q.x,s,h,k,u),curve(p.y,a.y,b.y,q.y,s,h,k,u),
                curve(p.z,a.z,b.z,q.z,s,h,k,u),curve(p.yaw,a.yaw,b.yaw,q.yaw,s,h,k,u),
                curve(p.pitch,a.pitch,b.pitch,q.pitch,s,h,k,u),curve(p.roll,a.roll,b.roll,q.roll,s,h,k,u));
    }
    private record Stroke(Move move,int start,int length,float hit,Grip[] path,Score.Pose initial,
                          float startingReach,float startingGuide,boolean loop){
        float frame(float delta){return (CourtClient.clock-start+delta)*10f/length;}
        // The camera compresses the backswing, so its tangent differs from the world
        // tangent. Take a symmetric short segment of each actual path around contact.
        private static final float STEP=.1f;
        private float influence(float t){
            float distance=Math.abs(t-hit);
            return Choreography.ease((1.87f-distance)/.87f);
        }
        Grip grip(float delta){
            float t=frame(delta),w=influence(t);
            var g=sample(path,t);
            if(w<=0)return g;
            var v=sample(path,t+STEP).centre().sub(sample(path,t-STEP).centre());
            return new Grip(t,g.x,g.y,g.z,g.yaw,g.pitch,g.edgeRoll(v,w));
        }
        float reach(float delta){
            float t=frame(delta);
            float enter=MathHelper.lerp(Choreography.ease(t/2.6f),startingReach,1);
            return enter*Choreography.ease((10+HOLD+SETTLE-t)/3.75f);
        }
        private Score.Pose raw(float t,Score.Pose rest){
            float sampleTime=loop?opening(t):t;
            var key=Choreography.sample("monarch",move,MathHelper.clamp(sampleTime/10,0,1),0,0,initial,loop);
            if(key==null)return rest;
            if(t>=10)return Choreography.blend(key,rest,Choreography.ease((t-10-HOLD)/SETTLE));
            return key;
        }
        private Vector3f centre(float t,boolean both,boolean slim){
            return model(PoleGrip.apply(raw(t,initial),both,slim),t,slim).centre();
        }
        Vector3f travel(float t,boolean both,boolean slim){
            return centre(t+STEP,both,slim).sub(centre(t-STEP,both,slim));
        }
        Score.Pose body(float delta,Score.Pose rest,boolean both,boolean slim){
            float t=frame(delta),w=influence(t);
            var p=PoleGrip.apply(raw(t,rest),both,slim);
            if(w<=0 || p==null || initial==null)return p;
            float[] blade=p.blade().clone();
            blade[2]=model(p,t,slim).edgeRoll(travel(t,both,slim),w);
            return p.gripping(p.body(),p.main(),p.free(),blade,p.hold());
        }
        float reachForward(float delta){
            float t=frame(delta);
            float open=switch(move){
                case CUT_B -> 1-.42f*Choreography.ease((t-7)/2);
                // Drop the guide hand under the cutting edge on the exit.
                case CUT_C -> .58f*Choreography.ease((9-t)/2.5f);
                default -> 1;
            };
            float guide=MathHelper.lerp(Choreography.ease(t/2.6f),startingGuide,open);
            return guide*Choreography.ease((10+HOLD+SETTLE-t)/6f);
        }
        float support(float delta){
            var p=raw(frame(delta),initial);
            return p==null?0:PoleGrip.weight(p);
        }
    }
    static void start(int id,Move move,int length){
        var old=strokes.remove(id);
        if(!move.bladeSwing())return;
        var clip=Score.find(move);
        float hit=10f*clip.beats()[0].t()/clip.length();
        var player=MinecraftClient.getInstance().player;
        boolean both=player!=null && player.getId()==id && player.getOffHandStack().isEmpty();
        var rest=Choreography.sample("monarch",null,0,0,0);
        var initial=old==null?rest:old.raw(old.frame(0),rest);
        var opening=Choreography.clip("monarch",move);
        boolean loop=move==CUT_A && old!=null && old.move==CUT_C && old.frame(0)<10+HOLD+SETTLE*.42f
                && opening!=null && opening.keys().length>2 && 5*opening.keys()[1].t()==opening.length()
                && 5*opening.keys()[2].t()==2*opening.length();
        var path=path(move,old==null?REST:old.grip(0),hit,both,loop);
        strokes.put(id,new Stroke(move,CourtClient.clock,length,hit,path,initial,
                old==null?0:old.reach(0),old==null?0:old.reachForward(0),loop));
    }
    static Score.Pose body(int id,float delta,Score.Pose fallback,boolean both,boolean slim){
        var stroke=strokes.get(id);
        return stroke==null?fallback:stroke.body(delta,fallback,both,slim);
    }
    record Sweep(Move effect,int contact,int hand,double tilt){}
    static Sweep sweep(int id,Move effect,LivingEntity actor){
        var s=strokes.get(id);
        if(s==null || s.initial==null)return null;
        var beat=Score.find(s.move).beats()[0];
        if(effect!=s.move && effect!=beat.effect())return null;
        var v=s.travel(s.hit,actor.getOffHandStack().isEmpty(),PoleGrip.slim(actor));
        // Ink's lateral basis points towards the wielder's left. A backcut runs in reverse.
        int dir=beat.effect()==BACKCUT?-1:1;
        int contact=s.start+Math.round(s.hit*s.length/10f);
        return new Sweep(beat.effect(),contact,actor.getMainArm()==Arm.LEFT?-1:1,Math.atan2(dir*v.y,-dir*v.x));
    }
    static void arm(ModelTransformationMode mode,MatrixStack m,VertexConsumerProvider provider,int light){
        var client=MinecraftClient.getInstance();
        var player=client.player;
        if(player==null || player.isSpectator() || player.isInvisible() || player.isUsingItem()
                || !player.getMainHandStack().isOf(Hongyuan.BLADE))return;
        boolean right=player.getMainArm()==Arm.RIGHT;
        if(right!=(mode==ModelTransformationMode.FIRST_PERSON_RIGHT_HAND))return;
        var stroke=strokes.get(player.getId());
        if(stroke==null)return;
        float delta=client.getRenderTickCounter().getTickDelta(false);
        var grip=stroke.grip(delta);
        int side=right?1:-1;
        GlaiveArm.render(player,side,new Vector3f(side*grip.x,grip.y,grip.z),grip.rotation(side),
                stroke.reach(delta),stroke.support(delta),stroke.reachForward(delta),m,provider,light);
    }
    static boolean draw(int id,float delta,int side,MatrixStack m){
        var stroke=strokes.get(id);
        if(stroke==null)return false;
        stroke.grip(delta).apply(m,side);
        return true;
    }
    static void cancel(int id){strokes.remove(id);}
    static void clear(){strokes.clear();}
    static void tick(){strokes.values().removeIf(s->s.frame(0)>=10+HOLD+SETTLE);}
}

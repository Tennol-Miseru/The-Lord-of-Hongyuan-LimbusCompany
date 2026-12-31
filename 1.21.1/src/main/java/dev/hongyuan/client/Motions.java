package dev.hongyuan.client;

import dev.hongyuan.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.SkinTextures;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.*;
import net.minecraft.util.Arm;
import net.minecraft.util.math.*;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.*;
import static dev.hongyuan.Signal.Move.*;

public final class Motions {
    static final float RAD=MathHelper.RADIANS_PER_DEGREE;
    // A mob position packet can lag 3 ticks behind a cue. Vanilla eases the update over 3 more.
    private static final int TRACKING_LAG=6;
    private record Track(Signal.Cue cue,int start,int length){
        float phase(float delta){return MathHelper.clamp((CourtClient.clock-start+delta)/length,0,1);}
    }
    private static final Map<Integer,Track> tracks=new HashMap<>(),guards=new HashMap<>(),travel=new HashMap<>();
    private static final List<Map<Integer,Track>> maps=List.of(tracks,guards,travel);
    private static final Map<Integer,Float> facing=new HashMap<>();
    private static final Map<Integer,Vec3d> tips=new HashMap<>();
    // One value per visible moving actor, advanced by client ticks, never by render passes.
    private static final class Gait {
        float previous,amount;
        void step(float speed){
            previous=amount;
            amount=MathHelper.clamp(amount+(speed>.048f?.25f:-.25f),0,1);
        }
    }
    private static final Map<LivingEntity,Gait> strides=new WeakHashMap<>();
    static void clear(){BladeSwing.clear();maps.forEach(Map::clear);facing.clear();tips.clear();strides.clear();}
    static Vec3d aim(LivingEntity e){return tips.get(e.getId());}
    static void tick(){
        BladeSwing.tick();
        strides.entrySet().removeIf(entry->{
            var actor=entry.getKey();var gait=entry.getValue();
            if(actor.isRemoved() || !participates(actor))return true;
            gait.step(actor.limbAnimator.getSpeed());
            return gait.previous==0 && gait.amount==0;
        });
        for(var data:maps)data.values().removeIf(p->p.phase(0)>=1);
        facing.keySet().removeIf(k->!tracks.containsKey(k));
        tips.keySet().removeIf(k->!tracks.containsKey(k));
    }
    static void play(Signal.Cue e){
        int id=e.actor();
        if(e.move()==RESUME || e.move()==EXIT){BladeSwing.cancel(id);for(var map:maps)map.remove(id);facing.remove(id);tips.remove(id);return;}
        if(e.move()==ENTRY || e.move()==DASH){
            int span=e.duration()>0?e.duration():e.move()==ENTRY?7:3;
            if(e.move()==DASH && e.kind()>=0)span+=TRACKING_LAG;
            travel.put(id,new Track(e,CourtClient.clock,span));
            return;
        }
        if(e.move()==GUARD){
            travel.put(id,new Track(e,CourtClient.clock,2));return;
        }
        if(e.kind()>=0 && Beast.of(e.kind()).flock() && e.move()!=HIT)facing.put(id,e.yaw());
        var clip=Score.find(e.move());
        if(e.kind()==Beast.SERPENT.ordinal() && e.move()!=HIT)
            tips.put(id,clip==null?e.to():e.to().add(0,.85,0));
        if(clip==null)return;
        var map=e.move()==INTERCEPT?guards:tracks;
        int duration=e.duration()>0?e.duration():clip.length();
        if(e.kind()<0)BladeSwing.start(id,e.move(),duration);
        map.put(id,new Track(e,CourtClient.clock,duration));
    }
    public static Vec3d entry(LivingEntity e,float delta){
        Track p=travel.get(e.getId());if(p==null)return Vec3d.ZERO;
        float t=p.phase(delta),u=Choreography.ease(t);
        Vec3d actor=e.getLerpedPos(delta);
        if(p.cue.move()==ENTRY){
            return p.cue.from().subtract(p.cue.to()).multiply(1-u).add(0,Math.sin(t*Math.PI)*.48,0);
        }
        if(p.cue.move()==GUARD)return p.cue.from().subtract(actor).multiply(1-u);
        if(actor.squaredDistanceTo(p.cue.to())>25*25)return Vec3d.ZERO;
        if(e instanceof Retainer && p.cue.move()==DASH){
            // Entity tracker updates arrive a few ticks after the attack packet, then vanilla
            // interpolates the teleport for three more. Hold the destination through that lag.
            float elapsed=t*p.length;
            float amount=Choreography.ease(elapsed/Math.max(1,p.length-TRACKING_LAG));
            Vec3d desired=p.cue.from().lerp(p.cue.to(),amount);
            return desired.subtract(actor).multiply(1-Choreography.ease((elapsed-p.length+2)/2));
        }
        return p.cue.from().lerp(p.cue.to(),u).subtract(actor);
    }
    private static Track current(LivingEntity e){
        Track guard=guards.get(e.getId());
        return guard!=null?guard:tracks.get(e.getId());
    }
    static Figure.Timing timing(LivingEntity e,float delta){
        var t=current(e);
        return t==null?null:new Figure.Timing(rig(e),t.cue.move(),t.phase(delta));
    }
    static boolean busy(LivingEntity e){return current(e)!=null;}
    static boolean hare(LivingEntity e){return e instanceof Retainer r && r.kind()==Beast.HARE;}
    static String rig(LivingEntity e){return e instanceof Retainer r?r.kind().key():"monarch";}
    static boolean participates(LivingEntity e){
        return (e instanceof Retainer||e instanceof Monarch||e.getMainHandStack().isOf(Hongyuan.BLADE)) &&
            !e.isSwimming() && !e.isFallFlying() && !e.hasVehicle() && !e.isSleeping() && e.isAlive();
    }
    static float artTime(LivingEntity e,float delta){
        Track t=current(e);
        return t!=null && t.cue.move()==HARE_ART?t.phase(delta)*Score.duration(HARE_ART):-1;
    }
    static boolean unlocked(LivingEntity e,float delta){
        float t=artTime(e,delta);var clip=Score.find(HARE_ART);
        return t>=clip.when(BREAK) && t<clip.when(SHEATHE);
    }
    static float inHand(LivingEntity e,float delta){
        var t=current(e);if(t==null)return 0;
        float f=t.phase(delta)*t.length;
        return switch(t.cue.move()){
            case HARE_FIRST -> Choreography.ease((f-3)/3)*Choreography.ease((17-f)/4);
            case HARE_SECOND -> Choreography.ease(f/2)*Choreography.ease((20-f)/4);
            case HARE_ART -> Choreography.ease(f/4)*Choreography.ease((t.length-f)/5);
            default -> 0;
        };
    }
    /** Limb speed describes footsteps, not intent. Only an actual unscored combat dash may use "run". */
    static float rush(LivingEntity e,float delta){
        if(!(e instanceof Retainer) || busy(e))return 0;
        var t=travel.get(e.getId());
        if(t==null || t.cue.move()!=DASH)return 0;
        float duration=t.length-TRACKING_LAG, elapsed=t.phase(delta)*t.length;
        return Choreography.ease(elapsed)*Choreography.ease(duration+1-elapsed);
    }
    static Score.Pose pose(LivingEntity e,float delta){
        if(!participates(e))return null;
        var t=current(e);
        var move=t==null?null:t.cue.move();
        boolean cut=move!=null && move.bladeSwing();
        var base=Choreography.sample(rig(e),cut?null:move,t==null?0:t.phase(delta),
            rush(e,delta),Math.min(e.hurtTime/6f,(10-e.hurtTime+delta)/2));
        return e instanceof Retainer?base:BladeSwing.body(e.getId(),delta,base,e.getOffHandStack().isEmpty(),PoleGrip.slim(e));
    }
    public static void reset(PlayerEntityModel<?> m){
        m.head.resetTransform();m.body.resetTransform();
        m.rightArm.resetTransform();m.leftArm.resetTransform();m.rightLeg.resetTransform();m.leftLeg.resetTransform();
    }
    private static void rotate(ModelPart joint,float[] angles,int sign){
        joint.setAngles(angles[0]*RAD,angles[1]*sign*RAD,angles[2]*sign*RAD);
    }
    static Quaternionf orientation(ModelPart p){return new Quaternionf().rotationZYX(p.roll,p.yaw,p.pitch);}
    static Quaternionf weapon(float[] a,int sign){return new Quaternionf().rotationYXZ(a[0]*sign*RAD,a[1]*RAD,a[2]*sign*RAD);}
    private static void place(ModelPart joint,Quaternionf chest,float x,float y,float hipZ,float hipY){
        Vector3f local=chest.transform(new Vector3f(x,y,0));
        joint.setPivot(local.x,hipY+local.y,hipZ+local.z);
    }
    static float stride(LivingEntity e,float delta){
        var gait=strides.get(e);
        if(gait==null){
            if(e.limbAnimator.getSpeed()<=.048f)return 0;
            gait=new Gait();
            gait.step(e.limbAnimator.getSpeed());
            strides.put(e,gait);
        }
        return Choreography.ease(MathHelper.lerp(delta,gait.previous,gait.amount));
    }
    public static boolean animate(PlayerEntityModel<?> m,LivingEntity e,float age){
        float delta=age-(float)Math.floor(age);
        var p=pose(e,delta);
        if(p==null||e.isUsingItem())return false;
        boolean left=e.getMainArm()==Arm.LEFT && !hare(e);
        int sign=left?-1:1;
        boolean acting=busy(e);
        boolean slim=e instanceof AbstractClientPlayerEntity player && player.getSkinTextures().model()==SkinTextures.Model.SLIM;
        float hipZ=acting?0:m.rightLeg.pivotZ-.1f;
        float hipY=12+p.drop()+(e.isInSneakingPose()&&!acting?1.2f:0);
        float speed=e.limbAnimator.getSpeed(delta);
        float walk=MathHelper.clamp(speed*2,0,1);
        float stride=acting?0:stride(e,delta);
        float right=m.rightLeg.pitch,other=m.leftLeg.pitch;
        float pitch=m.head.pitch,yaw=m.head.yaw;
        float carry=p.carry();
        boolean occupied=!e.getOffHandStack().isEmpty();
        rotate(m.body,p.body(),sign);
        if(occupied)m.body.yaw+=34*sign*RAD*carry;
        if(!acting){
            m.body.pitch+=MathHelper.sin(age*.085f)*.013f;
            if(e.isInSneakingPose())m.body.pitch+=.23f;
        }
        var chest=orientation(m.body);
        place(m.body,chest,0,-12,hipZ,hipY);
        m.head.setPivot(m.body.pivotX,m.body.pivotY,m.body.pivotZ);
        rotate(m.head,p.head(),sign);
        if(!acting){m.head.pitch+=pitch;m.head.yaw+=yaw;}
        place(m.rightArm,chest,-5,slim?-9.5f:-10,hipZ,hipY);
        place(m.leftArm,chest,5,slim?-9.5f:-10,hipZ,hipY);
        var main=left?m.leftArm:m.rightArm;
        var free=left?m.rightArm:m.leftArm;
        rotate(main,p.main(),sign);
        rotate(free,p.free(),sign);
        if(occupied && carry>0){
            // A shield or a second item keeps its own hand. Carry on the other hip.
            main.pitch+=53*RAD*carry;
            main.roll+=7*sign*RAD*carry;
            free.pitch-=38*RAD*carry;
            free.roll-=7*sign*RAD*carry;
        }
        m.rightLeg.setPivot(-1.9f,hipY,hipZ+.1f);
        m.leftLeg.setPivot(1.9f,hipY,hipZ+.1f);
        rotate(left?m.leftLeg:m.rightLeg,p.right(),sign);
        rotate(left?m.rightLeg:m.leftLeg,p.left(),sign);
        if(!acting){
            m.rightLeg.pitch=MathHelper.lerp(walk,m.rightLeg.pitch,right);
            m.leftLeg.pitch=MathHelper.lerp(walk,m.leftLeg.pitch,other);
            // Keep the rear grip low. Vanilla legs supply the gait.
            float bob=.021f*walk*MathHelper.cos(e.limbAnimator.getPos(delta)*1.3324f);
            m.rightArm.pitch+=bob+.014f*MathHelper.sin(age*.085f);
            m.leftArm.pitch+=bob;
        }
        if(!occupied && carry>0){
            // One rigid arm pivots from the shoulder towards the sash. Walking
            // releases it into the ordinary arm swing below.
            main.roll-=sign*25*RAD*carry;
        }
        if(!occupied && stride>0 && carry>0){
            // The rear fist still owns the haft. Only the empty arm swings with the opposite leg.
            float swing=stride*carry;
            main.pitch=MathHelper.lerp(swing,main.pitch,(left?right:other)*.70f);
            main.yaw=MathHelper.lerp(swing,main.yaw,0);
            main.roll=MathHelper.lerp(swing,main.roll,sign*6*RAD);
        }
        m.jacket.copyTransform(m.body);m.hat.copyTransform(m.head);
        m.leftSleeve.copyTransform(m.leftArm);m.rightSleeve.copyTransform(m.rightArm);
        m.leftPants.copyTransform(m.leftLeg);m.rightPants.copyTransform(m.rightLeg);
        return true;
    }
    /** Rotate the complete actor about the hips, after vanilla yaw and before model-space reflection. */
    public static void root(LivingEntity e,MatrixStack stack,float bodyYaw,float delta){
        var t=current(e);if(t==null||!participates(e))return;
        var p=pose(e,delta);if(p==null)return;
        switch(t.cue.move()){
            case GARDEN,LONE,DUET,HARE_FIRST,HARE_SECOND,HARE_ART,
                 ROOSTER_FIRST,ROOSTER_SECOND,ROOSTER_THIRD,ROOSTER_ART,RAM_FIRST,RAM_SECOND,RAM_ART,
                 HORSE_FIRST,HORSE_SECOND,HORSE_THIRD,HORSE_ART,SERPENT_FIRST,SERPENT_SECOND,SERPENT_ART,SERPENT_DUET->{
                if(e instanceof Retainer r && r.kind().flock()){
                    stack.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(bodyYaw-facing.getOrDefault(e.getId(),t.cue.yaw())));
                    break;
                }
                // After the hare crosses her target, aim from the visible side of the slash.
                Vec3d origin=hare(e) && travel.containsKey(e.getId()) ? e.getLerpedPos(delta).add(entry(e,delta)) : e.getPos();
                Vec3d aim=t.cue.to().subtract(origin);
                if(aim.horizontalLengthSquared()>.01){
                    float target=(float)Math.toDegrees(Math.atan2(-aim.x,aim.z));
                    stack.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(bodyYaw-target));
                }
            }
            default->{}
        }
        if(t.cue.move()==HARE_ART){
            float f=artTime(e,delta);
            float scale=1-Choreography.ease((f-7)/1.35f)*Choreography.ease((12-f)/1.05f);
            float hip=.81f-p.drop()/16;
            stack.translate(0,hip,0);
            stack.scale(scale,scale,scale);
            stack.multiply(new Quaternionf().rotationYXZ(p.spin()*RAD,p.flip()*RAD,p.roll()*RAD));
            stack.translate(0,-hip,0);
        }else if(p.spin()!=0||p.flip()!=0||p.roll()!=0){
            stack.multiply(new Quaternionf().rotationYXZ(p.spin()*RAD,p.flip()*RAD,p.roll()*RAD),0,.81f-p.drop()/16,0);
        }
    }
    /** Slide the long haft through the palm as it is brought upright. The butt is 22.0815 units from centre. */
    static float shaft(float palmY,Quaternionf blade,float size){
        float up=blade.transform(new Vector3f(0,0,1)).y;
        if(up<.18f)return 0;
        return MathHelper.clamp((palmY-1.498f)/up+22.0815f*size/16f,0,17f/16f);
    }
    /** Keep the model grip in the palm even when the haft spins independently of the upper arm. */
    public static void wrist(PlayerEntityModel<?> model,int id,Arm arm,MatrixStack stack){
        var mc=MinecraftClient.getInstance();
        if(mc.world==null || !(mc.world.getEntityById(id) instanceof LivingEntity e)
            || arm!=e.getMainArm() || !e.getMainHandStack().isOf(Hongyuan.BLADE) || e.isUsingItem())return;
        var p=pose(e,mc.getRenderTickCounter().getTickDelta(false));
        if(p==null)return;
        var part=arm==Arm.RIGHT?model.rightArm:model.leftArm;
        int sign=arm==Arm.RIGHT?1:-1;
        var joint=orientation(part);
        var q=weapon(p.blade(),sign);
        var hand=joint.transform(new Vector3f(-sign,10,-2)).add(part.pivotX,part.pivotY,part.pivotZ);
        float slide=PoleGrip.slide(p,shaft(hand.y/16f,q,1.07f));
        float grip=PoleGrip.weight(p);
        if(grip>0){
            // Move the vanilla attachment point into the fist. Slim models also
            // shift the shoulder half a pixel in setArmAngle before this hook.
            var offset=new Vector3f(0,PoleGrip.PALM-10,2);
            if(PoleGrip.slim(e)){
                offset.x=sign*.5f;
                offset.add(joint.transformInverse(new Vector3f(-sign*.5f,0,0)));
            }
            offset.mul(grip*(1-p.carry())/16);
            stack.translate(offset.x,offset.y,offset.z);
        }
        float carry=p.carry();
        if(carry>0){
            boolean occupied=!e.getOffHandStack().isEmpty();
            var rear=occupied?part:arm==Arm.RIGHT?model.leftArm:model.rightArm;
            boolean slim=e instanceof AbstractClientPlayerEntity player && player.getSkinTextures().model()==SkinTextures.Model.SLIM;
            if(occupied)q.slerp(weapon(new float[]{-89.5f,26,0},-sign),carry);
            float centre=(occupied?-sign:sign)*(slim?.5f:1);
            var palm=orientation(rear).transform(new Vector3f(centre,9.1f,0)).add(rear.pivotX,rear.pivotY,rear.pivotZ);
            // Rest slightly towards the butt, through the centre of the fist, behind the coat.
            palm.add(q.transform(new Vector3f(0,0,-3.75f))).sub(hand);
            if(slim)palm.x-=sign*.5f;
            joint.invert(new Quaternionf()).transform(palm).mul(carry/16f);
            stack.translate(palm.x,palm.y,palm.z);
        }
        stack.multiply(joint.invert().mul(q),-sign/16f,10/16f,-2/16f);
        stack.translate(0,0,-slide*(1-carry));
    }
    // Command spin shares the exact same at-rest palm as the left-click strikes.
    private static void hold(MatrixStack m,int side,float x,float y,float z,float across,float down){
        m.translate(side*x,y,z);
        m.multiply(RotationAxis.POSITIVE_X.rotationDegrees(down));
        m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(side*across));
        m.translate(-side*BladeSwing.X,-BladeSwing.Y,-BladeSwing.Z);
    }
    public static void firstPerson(LivingEntity e,float delta,MatrixStack m){
        int side=e.getMainArm()==Arm.LEFT?-1:1;
        if(BladeSwing.draw(e.getId(),delta,side,m))return;
        var t=current(e);if(t==null)return;
        var move=t.cue.move();float u=t.phase(delta);
        if(move==CALL){
            float f=u*Score.duration(CALL),land=Choreography.ease((f-11)/3);
            float weight=Choreography.ease(f/3)*Choreography.ease((27-f)/6);
            hold(m,side,MathHelper.lerp(weight,BladeSwing.X,.19f+.06f*land),
                MathHelper.lerp(weight,BladeSwing.Y,-.07f-.96f*land),MathHelper.lerp(weight,BladeSwing.Z,-1.7f+.62f*land),
                720*Choreography.ease(f/10)+35.3f*weight,0);
        }else{
            float v=MathHelper.sin(MathHelper.PI*u);
            m.translate(0,-.14f*v,.08f*v);
            m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(18*v*side));
        }
    }
}


package dev.hongyuan.client;

import dev.hongyuan.Beast;
import dev.hongyuan.Retainer;
import dev.hongyuan.Signal;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.Perspective;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.BlockView;
import net.minecraft.world.RaycastContext;
import static dev.hongyuan.Signal.Move.*;

/** Local view only. Neither the player's aim nor the saved perspective is written. */
public final class DanceCamera {
    public record View(Vec3d eye,float yaw,float pitch) {}
    private static final class Shot {
        final LivingEntity actor;
        final Perspective original;
        final Signal.Move stage;
        final int startTick,span,partner,target;
        final Vec3d start,center;
        Vec3d side,mark,smoothed;
        double radius;
        float sample=-1;
        Shot(LivingEntity actor,Signal.Move stage,int partner,int target,Vec3d from,Vec3d to,int span){
            this.actor=actor;this.stage=stage;this.partner=partner;this.target=target;this.span=span;
            original=MinecraftClient.getInstance().options.getPerspective();
            startTick=CourtClient.clock;
            start=from.add(0,1,0);center=mark=to.add(0,1,0);
            side=new Vec3d(to.z-from.z,0,from.x-to.x).normalize();
            if(side.lengthSquared()<.5)side=new Vec3d(1,0,0);
        }
        boolean perspectiveChanged(MinecraftClient client){
            return client.getCameraEntity()!=actor || client.options.getPerspective()!=original;
        }
    }
    private static Shot shot;
    private static boolean filming,skipJoin;

    static void follow(Signal.DuetView cue){
        clear();
        var client=MinecraftClient.getInstance();
        var player=client.player;
        if(player==null || client.getCameraEntity()!=player || cue.duration()<=0){
            skipJoin=true;return;
        }
        shot=new Shot(player,DUET,cue.partner(),cue.target(),cue.from(),cue.to(),cue.duration());
    }

    // Use the actual second attack packet rather than a client timer. F5 opts out
    // of both parts, including when the perspective changed on the cut itself.
    static void begin(Signal.Cue cue){
        var client=MinecraftClient.getInstance();
        var player=client.player;
        Shot lead=shot!=null && shot.stage==DUET && cue.move()==GARDEN?shot:null;
        boolean declined=cue.move()==GARDEN && (skipJoin || lead!=null && lead.perspectiveChanged(client));
        if(declined || player==null || client.getCameraEntity()!=player){clear();return;}
        // Preserve the last rendered view until Camera.update draws the next one.
        skipJoin=false;
        shot=new Shot(player,cue.move(),lead==null?-1:lead.partner,-1,cue.from(),cue.to(),cue.duration());
        if(lead!=null && shot.side.dotProduct(lead.side)<0)shot.side=shot.side.multiply(-1);
    }

    private static Vec3d eye(BlockView world,Entity actor,Vec3d focus,Vec3d side,double radius,double height){
        Vec3d desired=focus.add(side.multiply(radius)).add(0,radius*height,0);
        var ray=world.raycast(new RaycastContext(focus,desired,RaycastContext.ShapeType.VISUAL,
                RaycastContext.FluidHandling.NONE,actor));
        if(ray.getType()==HitResult.Type.MISS)return desired;
        return ray.getPos().subtract(desired.subtract(focus).normalize().multiply(.32));
    }

    // Choose an open side once per shot. Do not orbit 180 degrees every time
    // the hare or the rooster crosses its victim.
    private static Vec3d openSide(Shot s,BlockView world,Vec3d focus,double height){
        Vec3d best=s.side;
        double score=0;
        for(int i=0;i<6;i++){
            double angle=(i%2==0?0:Math.PI)+(i>=4?-.65:i>=2?.65:0);
            var candidate=s.side.rotateY((float)angle);
            var pos=eye(world,s.actor,focus,candidate,6.55,height);
            double value=pos.distanceTo(focus)-.13*i;
            if(value>score){score=value;best=candidate;}
            if(score>=6.55)break;
        }
        return best;
    }

    // Match the renderers' interpolated dash and leap, not the delayed mob hitbox.
    private static Vec3d body(LivingEntity e,float partial){
        var pose=Motions.pose(e,partial);
        double jump=pose==null?0:Math.clamp(-pose.drop()/16.,0,1.65);
        return e.getLerpedPos(partial).add(Motions.entry(e,partial)).add(0,1.04+jump*.72,0);
    }
    private static View frame(Shot s,BlockView world,Vec3d focus,double distance,double yaw,double height,
                              float time,double damping){
        boolean first=s.sample<0;
        if(first)s.side=openSide(s,world,focus,height);
        // Measure lag in partial ticks. Multiple render passes at the same time
        // cannot make the camera pan faster. Bound the lag on long teleports.
        double dt=first?0:Math.max(0,time-s.sample);
        if(first || damping==0){
            s.smoothed=focus;s.radius=distance;
        }else{
            Vec3d lag=s.smoothed.subtract(focus).multiply(Math.exp(-dt/damping));
            if(lag.lengthSquared()>1.44)lag=lag.normalize().multiply(1.2);
            s.smoothed=focus.add(lag);
            s.radius=distance+(s.radius-distance)*Math.exp(-dt/(distance>s.radius?.8:3.2));
        }
        s.sample=time;
        double fov=Math.clamp(MinecraftClient.getInstance().options.getFov().getValue(),40,85);
        double lens=Math.tan(Math.toRadians(30))/Math.tan(Math.toRadians(fov*.5));
        // Wide FOV alone must never trip the close-wall fallback.
        Vec3d pos=eye(world,s.actor,s.smoothed,s.side.rotateY((float)yaw),Math.max(3.05,s.radius*lens),height);
        Vec3d d=s.smoothed.subtract(pos);
        if(d.lengthSquared()<8)return null;
        filming=true;
        return new View(pos,(float)Math.toDegrees(Math.atan2(-d.x,d.z)),
                (float)Math.toDegrees(Math.atan2(-d.y,d.horizontalLength())));
    }

    private static View opener(Shot s,BlockView world,Retainer ally,float time,float partial){
        Entity target=s.actor.getWorld().getEntityById(s.target);
        if(target!=null && target.isAlive() && target.squaredDistanceTo(s.actor)<24*24)
            s.mark=target.getLerpedPos(partial).add(0,Math.min(1,target.getHeight()*.52),0);
        Vec3d fighter=ally==null?s.start:body(ally,partial);
        double gap=fighter.distanceTo(s.mark);
        // Keep the fighter prominent in the wind-up. Leave space for the extended
        // serpent arm, while melee dashes carry the camera across the battlefield.
        boolean reach=ally!=null && ally.kind()==Beast.SERPENT;
        double lead=reach?.44:Math.min(.33,1.35/Math.max(.01,gap));
        Vec3d focus=fighter.lerp(s.mark,lead).add(0,.13,0);
        double progress=Choreography.ease(time/s.span);
        double distance=4.1+Math.max(0,Math.min(gap,reach?14:5)-2)*(reach?.61:.29);
        return frame(s,world,focus,distance+.32*(1-progress),.24-.36*progress,.20,time,1.5);
    }

    private static View dance(Shot s,BlockView world,Retainer ally,float time,float partial){
        boolean lone=s.stage==LONE;
        int first=lone?20:24;
        int jump=lone?62:54;
        float cross=Choreography.ease((time-first+4)/7);
        float lift=Choreography.ease((time-jump+4)/6)*Choreography.ease((jump+10-time)/6);
        Vec3d focus=s.center.lerp(s.start,(1-cross)*.47).add(0,.12+.68*lift,0);
        double yaw=.12*Math.sin(time*Math.PI*2/s.span);
        double opening=Math.max(0,s.start.distanceTo(s.center)-4)*.57*(1-cross);
        double distance=5.45+opening+lift*.85;
        if(ally!=null){
            Vec3d partner=body(ally,partial);
            Vec3d lord=s.actor.getLerpedPos(partial).add(Motions.entry(s.actor,partial)).add(0,1,0);
            // Widen the two-shot for a distant spear or a late arrival without
            // chasing the short back-and-forth slashes of either participant.
            double gap=partner.distanceTo(focus);
            focus=focus.lerp(partner,Math.clamp((gap-2.7)/11,0,.39));
            double extent=Math.max(focus.distanceTo(partner),focus.distanceTo(lord));
            distance=Math.max(distance,2.25+extent*1.12);
        }
        return frame(s,world,focus,distance,yaw,.31,time,lone?0:1.3);
    }

    public static View update(BlockView world,Entity actor,float partial){
        filming=false;
        Shot s=shot;
        if(s==null)return null;
        boolean opening=s.stage==DUET;
        if(s.actor!=actor || actor.getWorld()!=world || !actor.isAlive() || actor.isSpectator() ||
                s.perspectiveChanged(MinecraftClient.getInstance()) || actor.squaredDistanceTo(s.center)>(opening?32*32:20*20)){
            clear();skipJoin=opening;return null;
        }
        float time=CourtClient.clock-s.startTick+partial;
        // Bridge a small packet delay between the two shots, with a hard end if
        // the server stops sending updates. RESUME always cancels immediately.
        if(time>=s.span+(opening?6:0)){clear();return null;}
        Retainer ally=s.partner>=0 && actor.getWorld().getEntityById(s.partner) instanceof Retainer r && r.isAlive()?r:null;
        if(opening && ally==null && time>4)return null;
        return opening?opener(s,world,ally,time,partial):dance(s,world,ally,time,partial);
    }

    public static boolean filming(){return filming;}
    static void clear(){shot=null;filming=false;skipJoin=false;}
}

package dev.hongyuan.client;

import dev.hongyuan.*;
import net.minecraft.client.MinecraftClient;
import java.util.HashMap;
import java.util.Map;

/** Read-only timing trace. The recording never starts attacks from the client renderer. */
public final class TakeLog {
    private static final Map<Integer,Figure.Timing> last=new HashMap<>();
    public static void walk(net.minecraft.entity.LivingEntity e,int t){
        var pose=Motions.pose(e,0);
        System.out.printf(java.util.Locale.ROOT,"[COURT-QA] WALK %d %s speed=%.3f pitch=%.2f rush=%.2f stride=%.3f%n",
                t,Motions.rig(e),e.limbAnimator.getSpeed(),pose.body()[0],Motions.rush(e,0),Motions.stride(e,0));
    }
    // Inspect the last rendered transforms. Read-only, never part of the shipped model.
    public static void gait(net.minecraft.entity.LivingEntity e,int t){
        Object renderer=MinecraftClient.getInstance().getEntityRenderDispatcher().getRenderer(e);
        if(!(renderer instanceof net.minecraft.client.render.entity.LivingEntityRenderer<?,?> actor))return;
        Object model=actor.getModel();
        if(model instanceof net.minecraft.client.render.entity.model.PlayerEntityModel<?> player){
            boolean left=e.getMainArm()==net.minecraft.util.Arm.LEFT;
            var front=left?player.leftArm:player.rightArm;
            var rear=left?player.rightArm:player.leftArm;
            System.out.printf(java.util.Locale.ROOT,
                    "[COURT-QA] ARM %d %s speed=%.3f roll=%.3f pitch=%.3f rear=%.3f opposite=%.3f%n",
                    t,e.getMainArm().name(),e.limbAnimator.getSpeed(),front.roll,
                    front.pitch,rear.pitch,(left?player.rightLeg:player.leftLeg).pitch);
        }else if(model instanceof Figure<?> figure){
            try{
                var f=Figure.class.getDeclaredField("space");f.setAccessible(true);
                var parts=(Map<?,?>)f.get(figure);
                float worst=0,angle=0;
                for(String side:new String[]{"R","L"}){
                    var hip=(org.joml.Matrix4f)parts.get("thigh"+side);
                    var knee=(org.joml.Matrix4f)parts.get("calf"+side);
                    var foot=(org.joml.Matrix4f)parts.get("foot"+side);
                    var down=hip.getColumn(1,new org.joml.Vector4f());
                    worst=Math.max(worst,down.distance(knee.getColumn(1,new org.joml.Vector4f())));
                    worst=Math.max(worst,down.distance(foot.getColumn(1,new org.joml.Vector4f())));
                    if(side.equals("R"))angle=(float)Math.toDegrees(Math.atan2(down.z,down.y));
                }
                System.out.printf(java.util.Locale.ROOT,"[COURT-QA] LEGS %d %s pitch=%.3f drift=%.7f%n",
                        t,Motions.rig(e),angle,worst);
            }catch(ReflectiveOperationException ex){throw new IllegalStateException(ex);}
        }
    }
    public static void sample(MinecraftClient client,int frame){
        for(var e:client.world.getEntities()){
            if(!(e instanceof net.minecraft.entity.LivingEntity r) || !(e instanceof Retainer || e==client.player))continue;
            var timing=Motions.timing(r,0);var old=last.put(e.getId(),timing);
            if(frame>450 && r==client.player && "sword".equals(System.getProperty("hongyuan.scenario"))){
                var pose=Motions.pose(r,0);
                if(pose!=null)System.out.printf(java.util.Locale.ROOT,
                    "[COURT-QA] LINK %d carry=%.4f shoulder=%.2f heading=%.2f down=%.2f drop=%.2f%n",
                    frame,pose.carry(),pose.body()[1],pose.blade()[0],pose.blade()[1],pose.drop());
            }
            if(frame>=150 && frame<=179 && timing!=null && timing.move()==Signal.Move.HARE_ART &&
                    ("flight".equals(System.getProperty("hongyuan.scenario")) || "film".equals(System.getProperty("hongyuan.scenario")))){
                var pos=r.getLerpedPos(0);var draw=pos.add(Motions.entry(r,0));
                // The rehearsal moves its fixed test husk to (0.5, 80, 8.5) before summoning.
                System.out.printf(java.util.Locale.ROOT,"[COURT-QA] FLIGHT %d phase=%.2f base=%.3f draw=%.3f x=%.3f z=%.3f%n",
                    frame,timing.progress()*56,Math.hypot(pos.x-.5,pos.z-8.5),Math.hypot(draw.x-.5,draw.z-8.5),draw.x,draw.z);
            }
            if(timing!=null && (old==null || old.move()!=timing.move() || old.progress()>timing.progress())){
                System.out.println("[COURT-QA] POSE "+frame+" "+timing.move()+" "+timing.progress());
                if(r==client.player && "sword".equals(System.getProperty("hongyuan.scenario"))){
                    switch(timing.move()){
                        case CUT_A,CUT_B,CUT_C -> EdgeCheck.measure(e.getId(),r.getMainArm(),timing,frame);
                        default -> {}
                    }
                }
            }
        }
    }
}

package dev.hongyuan.client;

import dev.hongyuan.*;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.*;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.math.*;
import org.joml.Matrix4f;
import java.util.*;
import static dev.hongyuan.Signal.Move.*;

final class Effects {
    private static final int PEARL=0xffe4b3;
    private record Trace(Signal.Cue cue,int start,int length,Entity ghost,BladeSwing.Sweep sweep) {}
    private static final Deque<Trace> traces=new ArrayDeque<>();
    static void play(Signal.Cue e){
        int ticks=switch(e.move()){
            case CUT_A,CUT_B,CUT_C -> 6;
            case RAKE,BACKCUT,CHOP,STAB,CROSS -> 7;
            case TWIRL -> e.duration()>0?e.duration():8;
            case LAUNCH -> 7;
            case DROP -> 4;
            case EXIT,ENTRY,GUARD -> 8;
            case DASH,HIT ->5;
            case FINISH->13;
            case RING,REVIVE,QUAKE->15;
            case FLEET,VANISH,SHEATHE -> 8;
            case FLANK,GOLD_CUT,BRONZE_CUT,PINWHEEL,BREAK -> 6;
            case MARK -> Math.max(1,e.duration());
            case BURST -> 10;
            case RED_SLASH,RED_BACK,RED_THRUST,FIRE_CROSS,FIRE_SPIN,FIRE_BACK,RAM_TURN,RAM_SLAM -> 7;
            case FIRE_DRAW,KINDLE,WING_SWEEP,FIRE_LAND,RAM_BRAKE -> 9;
            case RED_RUSH,FIRE_STORM -> 10;
            case FIRE_FINISH,RAM_FINISH -> 13;
            case RAM_BRACE -> 4;
            case IRON_WHEEL,IRON_ROTATE,IRON_CUT,IRON_BACK,IRON_DOWN,IRON_SPARK,IRON_RISE,IRON_AIR -> 6;
            case IRON_WIND,IRON_SWIRL,IRON_MOON -> 9;
            case IRON_PIERCE -> 12;
            case SNAKE_ARC,SNAKE_THRUST,SNAKE_TWIST,SNAKE_PULSE,SNAKE_ECHO,SNAKE_PLANT,SNAKE_AIM -> 5;
            case SNAKE_DROP,SNAKE_RING,SNAKE_SPIN,SNAKE_SWEEP,SNAKE_RECOIL -> 7;
            case SNAKE_MOON,SNAKE_END -> 10;
            case SNAKE_SPEAR -> 13;
            case RAM_DRIVE,RAM_SWEEP,RAM_HOOK -> 6;
            default->0;
        };
        if(ticks==0)return;
        var w=MinecraftClient.getInstance().world;
        Entity ghost=e.move()==EXIT && w!=null?w.getEntityById(e.actor()):null;
        var sweep=switch(e.move()){
            case CUT_A,CUT_B,CUT_C,RAKE,BACKCUT,CHOP -> w!=null && w.getEntityById(e.actor()) instanceof LivingEntity wielder
                    ?BladeSwing.sweep(e.actor(),e.move(),wielder):null;
            default -> null;
        };
        // Begin the trail on the server-issued wind-up. The impact cue supplies the
        // final world anchor, but must never restart the same arc one frame later.
        int start=CourtClient.clock;
        if(sweep!=null){
            start=sweep.contact()-1;
            ticks=6;
            traces.removeIf(t->t.sweep!=null && t.cue.actor()==e.actor() && t.sweep.contact()==sweep.contact());
        }else if(e.move()==CUT_A || e.move()==CUT_B || e.move()==CUT_C)return;
        if(traces.size()>=112)traces.removeFirst();
        traces.addLast(new Trace(e,start,ticks,ghost,sweep));
    }
    static void clear(){traces.clear();}
    static void tick(){traces.removeIf(t->CourtClient.clock-t.start>=t.length);}
    static void draw(WorldRenderContext ctx){
        if(traces.isEmpty() || ctx.matrixStack()==null || ctx.consumers()==null)return;
        float delta=ctx.tickCounter().getTickDelta(false);
        var camera=ctx.camera().getPos();
        MatrixStack matrices=ctx.matrixStack();
        for(Trace t:traces)if(t.ghost!=null){
            float u=(CourtClient.clock-t.start+delta)/t.length;
            Vec3d p=t.cue.from().lerp(t.cue.to(),u*u).subtract(camera);
            if(u<.96f){
                matrices.push();
                matrices.translate(p.x,p.y,p.z);float k=1-u*u;matrices.scale(k,k,k);
                MinecraftClient.getInstance().getEntityRenderDispatcher().render(t.ghost,0,0,0,t.cue.yaw(),delta,matrices,ctx.consumers(),0xf000f0);
                matrices.pop();
            }
        }
        Matrix4f matrix=matrices.peek().getPositionMatrix();
        double angle=Math.toRadians(ctx.camera().getYaw());
        var right=new Vec3d(-Math.cos(angle),0,-Math.sin(angle));
        var eye=Vec3d.fromPolar(ctx.camera().getPitch(),ctx.camera().getYaw());
        var up=right.crossProduct(eye);
        for(int pass=0;pass<=1;pass++){
            var v=ctx.consumers().getBuffer(pass==0?RenderLayer.getDebugQuads():RenderLayer.getLightning());
            var brush=new Ink(matrix,v,right,up,eye,pass==1);
            for(Trace t:traces){
                var e=t.cue;
                // The same world-space ink arc is visible in either camera.
                double u=(CourtClient.clock-t.start+delta)/t.length;
                if(u<0 || u>=1)continue;
                if(t.sweep!=null && e.move()!=t.sweep.effect()){
                    var world=MinecraftClient.getInstance().world;
                    if(world==null || !(world.getEntityById(e.actor()) instanceof LivingEntity actor)
                            || !actor.isAlive() || !actor.getMainHandStack().isOf(Hongyuan.BLADE))continue;
                    var pos=actor.getLerpedPos(delta);
                    e=new Signal.Cue(e.actor(),t.sweep.effect(),e.kind(),pos,pos,actor.getYaw(delta),0);
                }
                if(e.from().squaredDistanceTo(camera)>64*64)continue;
                var origin=e.from().subtract(camera);var end=e.to().subtract(camera);
                brush.show(e,origin,end,u,t.length,t.sweep);
            }
        }
    }
}

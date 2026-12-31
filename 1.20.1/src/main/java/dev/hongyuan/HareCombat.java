package dev.hongyuan;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.*;
import net.minecraft.util.math.Vec3d;
import java.util.UUID;
import static dev.hongyuan.Signal.Move.*;

/** Combat tracks the same keys as the renderer. No client position or damage enters this class. */
final class HareCombat {
    private final Retainer self;
    private Signal.Move move;
    private long start, speakingUntil;
    private int span, previous;
    private UUID victim;
    private Vec3d point, axis;
    private boolean second, together, killed;
    private static final int[] CALL_LENGTH={64,142,40,40};

    HareCombat(Retainer self){this.self=self;}
    private long now(){return self.getWorld().getTime();}
    private void voice(String key,int length,float gain){
        if(now()<speakingUntil || self.hearingOrder())return;
        Sounds.speak(self,key,gain);speakingUntil=now()+length;
    }
    void greet(){
        int index=self.getRandom().nextInt(4);
        voice("hare_call"+(index+1),CALL_LENGTH[index],.9f);
    }
    void effort(){voice("hare_effort"+(1+self.getRandom().nextInt(5)),11,.72f);}
    void cancel(){move=null;victim=null;}
    boolean striking(){return move!=null && now()-start<span;}
    boolean ultimate(){return move==HARE_ART && striking();}
    int nextNormal(){return second?1:0;}
    void nextNormal(int step){second=(step&1)!=0;}
    int normal(LivingEntity target){
        Signal.Move swing=second?HARE_SECOND:HARE_FIRST;second=!second;
        int time=Score.duration(swing);
        begin(swing,target,target.getPos(),time,false);
        return time;
    }
    void begin(Signal.Move action,LivingEntity target,Vec3d aim,int duration,boolean duet){
        move=action;start=now();span=duration;previous=0;together=duet;killed=false;
        victim=target==null?null:target.getUuid();
        point=aim;
        axis=Arena.toward(self.getPos(),point);
        if(duet)axis=axis.rotateY(.94f);
        self.getNavigation().stop();
        self.setTarget(target);
        Arena.face(self,point);
        Signal.cue(self,move,self.getPos(),point,span);
    }
    boolean tick(LivingEntity owner){
        if(move==null)return false;
        int elapsed=(int)(now()-start);
        if(elapsed<0){cancel();return false;}
        var clip=Score.find(move);
        int current=Math.min(clip.length(),elapsed*clip.length()/span);
        LivingEntity target=Arena.resolve(self,victim);
        if(!Arena.enemy(owner,target) || owner.squaredDistanceTo(target)>26*26)target=null;
        // After placing the mark, finish at its location even if the enemy is killed first.
        if(target!=null && !together && (move!=HARE_ART || previous<clip.when(MARK)))point=target.getPos();
        if(point.squaredDistanceTo(owner.getPos())>28*28){cancel();return false;}
        self.getNavigation().stop();
        for(var b:clip.beats())if(previous<b.t() && b.t()<=current)beat(owner,target,b);
        previous=current;
        if(elapsed>=span){cancel();return false;}
        return true;
    }
    private void beat(LivingEntity owner,LivingEntity target,Score.Beat b){
        Vec3d origin=self.getPos();
        if(b.lane()!=0){
            Vec3d spot=point.add(axis.multiply(b.lane()));
            if(!Arena.blink(self,spot,true))Arena.blink(self,point.add(axis.multiply(.72*b.lane())),true);
            if(origin.squaredDistanceTo(self.getPos())>.25)
                Signal.cue(self,DASH,origin,self.getPos(),2);
        }
        Arena.face(self,point);
        int fxTime=b.effect()==MARK?Math.round((Score.find(move).when(BURST)-b.t())*span/(float)Score.duration(move)):0;
        Signal.cue(self,b.effect(),self.getPos(),point,fxTime);
        if(b.sound()!=null)Sounds.play(self,b.sound(),b.effect()==BURST?1.08f:.79f);
        if(b.effect()==FLEET){
            if(move==HARE_ART)voice("hare_effort",26,.77f);
            else if(self.getRandom().nextInt(3)==0)effort();
        }
        if(b.power()==0)return;
        if(self.squaredDistanceTo(point)<25){
            if(b.effect()==BURST){
                for(var l:Arena.around(owner,point,3.25))contact(l,b.power(),true);
            }else if(Arena.enemy(owner,target) && self.squaredDistanceTo(target)<23.04){
                contact(target,b.power(),false);
                if(target.isAlive() && b.effect()==MARK && !Arena.frozen(target)){
                    target.setVelocity(0,.38,0);target.velocityModified=true;
                }
            }
        }
        if(b.effect()==BURST && !killed)voice("hare_end",37,.9f);
    }
    private void contact(LivingEntity target,int power,boolean burst){
        if(!self.canSee(target) || !Arena.hit(self,target,power))return;
        Signal.cue(self,HIT,target.getPos(),target.getPos());
        if(!target.isAlive()){
            killed=true;voice("hare_kill",38,.9f);
        }else if(burst)target.addStatusEffect(new StatusEffectInstance(StatusEffects.WEAKNESS,75,1));
    }
}


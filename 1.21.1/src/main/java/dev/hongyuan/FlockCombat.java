package dev.hongyuan;

import net.minecraft.entity.LivingEntity;
import net.minecraft.util.math.Vec3d;
import net.minecraft.entity.effect.*;
import java.util.*;
import static dev.hongyuan.Signal.Move.*;

/** The 10714, 10313, 10114 and 10516 scores carry all authored timing, including re-timed duet beats. */
final class FlockCombat {
    private static final Signal.Move[] ROOSTER={ROOSTER_FIRST,ROOSTER_SECOND,ROOSTER_THIRD};
    private static final Signal.Move[] RAM={RAM_FIRST,RAM_SECOND};
    private static final Signal.Move[] HORSE={HORSE_FIRST,HORSE_SECOND,HORSE_THIRD};
    private static final Signal.Move[] SERPENT={SERPENT_FIRST,SERPENT_SECOND};
    private static final int[] HORSE_CALL={32,47}, SERPENT_CALL={51,67,61};
    private static final int[] ROOSTER_CALL={70,27}, RAM_CALL={204,59,16,32};
    private final Retainer self;
    private Signal.Move move;
    private long start, speakingUntil, praiseUntil;
    private int span, last, combo;
    private boolean together, greeting, singing, killed;
    private UUID victim, marked;
    private Vec3d point,axis;

    FlockCombat(Retainer self){this.self=self;}
    private boolean ram(){return self.kind()==Beast.RAM;}
    private long now(){return self.getWorld().getTime();}
    private String key(String suffix){return self.kind().key()+"_"+suffix;}
    private boolean voice(String file,int length,float volume){
        if(now()<speakingUntil || self.hearingOrder())return false;
        Sounds.speak(self,key(file),volume);
        speakingUntil=now()+length;return true;
    }
    void greet(){greeting=true;}
    private void announce(){
        int[] lengths=switch(self.kind()){
            case HORSE->HORSE_CALL; case SERPENT->SERPENT_CALL; case RAM->RAM_CALL;
            default->ROOSTER_CALL;
        };
        int choice=self.getRandom().nextInt(lengths.length);
        if(voice("call"+(choice+1),lengths[choice],.88f))greeting=false;
    }
    void fallen(){if(self.kind()!=Beast.HORSE)Sounds.speak(self,key("fall"),.82f);cancel();}
    void cancel(){move=null;victim=marked=null;singing=greeting=false;}
    boolean ultimate(){return (move==RAM_ART||move==ROOSTER_ART||move==HORSE_ART||move==SERPENT_ART||move==SERPENT_DUET) && now()-start<span;}
    Signal.Move current(){return move;}
    int nextNormal(){return combo;}
    void nextNormal(int step){combo=Math.max(0,step);}
    int normal(LivingEntity target){
        var order=switch(self.kind()){
            case HORSE->HORSE; case SERPENT->SERPENT; case RAM->RAM;
            default->ROOSTER;
        };
        var swing=order[combo%order.length];
        combo=(combo+1)%order.length;
        begin(swing,target,target.getPos(),Score.duration(swing),false);
        return span;
    }
    void art(LivingEntity target,Vec3d destination,int duration,boolean duet){
        var action=switch(self.kind()){
            case HORSE->HORSE_ART; case SERPENT->duet?SERPENT_DUET:SERPENT_ART;
            case RAM->RAM_ART; default->ROOSTER_ART;
        };
        if(self.kind()==Beast.SERPENT && self.squaredDistanceTo(destination)>12*12){
            Vec3d origin=self.getPos();
            var near=destination.add(Arena.toward(destination,origin).multiply(8));
            if(Arena.blink(self,near,true))Signal.cue(self,DASH,origin,self.getPos(),3);
        }
        begin(action,target,destination,duration,duet);
        // An unopposed first call uses a greeting. Against an enemy the full line takes priority.
        if(greeting && target==null)announce();
        else {greeting=false;singing=true;sing();}
    }
    private void sing(){
        if(!singing)return;
        singing=!switch(self.kind()){
            case RAM->voice("voice",48,.94f);
            case SERPENT->together?voice("duet",24,.92f):voice("voice",118,.94f);
            case HORSE->voice("voice",49,.93f);
            default->together?voice("voice",37,.93f):voice("start",113,.96f);
        };
    }
    private void begin(Signal.Move action,LivingEntity target,Vec3d aim,int duration,boolean duet){
        move=action;start=now();span=duration;last=0;together=duet;singing=killed=false;
        victim=marked=target==null?null:target.getUuid();
        point=aim;axis=Arena.toward(self.getPos(),point);
        if(duet)axis=axis.rotateY(.98f);
        self.getNavigation().stop();self.setTarget(target);
        Arena.face(self,point);
        Signal.cue(self,move,self.getPos(),point,span);
    }
    boolean tick(LivingEntity owner){
        if(praiseUntil>now() && !singing && voice("kill",ram()?33:self.kind()==Beast.HORSE?60:56,.88f))praiseUntil=0;
        if(move==null){
            if(greeting)announce();
            return false;
        }
        int elapsed=(int)(now()-start);
        if(elapsed<0||point.squaredDistanceTo(owner.getPos())>28*28){cancel();return false;}
        Score.Clip clip=Score.find(move);
        int frame=Math.min(clip.length(),elapsed*clip.length()/span);
        self.getNavigation().stop();
        // The short 10714 call shares the first syllables of the long one. They never play together.
        if(singing && frame<clip.length()/2)sing();
        else singing=false;
        for(var b:clip.beats())if(last<b.t() && b.t()<=frame)beat(owner,b);
        last=frame;
        if(elapsed>=span){cancel();return false;}
        return true;
    }
    private boolean usable(LivingEntity owner,LivingEntity enemy){
        return Arena.enemy(owner,enemy) && owner.squaredDistanceTo(enemy)<26*26 && self.canSee(enemy);
    }
    private LivingEntity choose(LivingEntity owner,Score.Beat beat){
        LivingEntity target=Arena.resolve(self,victim);
        if(!usable(owner,target))target=null;
        if(together){
            if(target!=null)point=target.getPos();
            return target;
        }
        // A charge veers to a different reachable enemy and comes back to the original mark at the finish.
        if(beat.effect()==RAM_FINISH){
            var first=Arena.resolve(self,marked);
            if(usable(owner,first)&&first.squaredDistanceTo(self)<14*14)target=first;
        }else if(move==RAM_ART && (beat.effect()==RAM_HOOK || beat.effect()==RAM_DRIVE)){
            var nearby=Arena.around(owner,self.getPos(),9);
            var old=target;
            nearby.removeIf(l->l==old||!usable(owner,l));
            if(!nearby.isEmpty())target=nearby.get(self.getRandom().nextInt(nearby.size()));
        }
        if(target==null && beat.power()>0 && marked!=null){
            target=Arena.nearest(owner,point,6);
            if(!usable(owner,target))target=null;
        }
        if(target!=null){
            if(!target.getUuid().equals(victim))axis=Arena.toward(self.getPos(),target.getPos());
            victim=target.getUuid();
            point=target.getPos();
        }
        return target;
    }
    private void beat(LivingEntity owner,Score.Beat b){
        LivingEntity target=choose(owner,b);
        Vec3d origin=self.getPos();
        float lane=b.lane();
        if(lane!=0){
            var direction=(move==RAM_ART && !together)?axis.rotateY((b.t()%3-1)*.56f):axis;
            if(!Arena.blink(self,point.add(direction.multiply(lane)),true))
                Arena.blink(self,point.add(direction.multiply(lane*.69)),true);
            if(self.squaredDistanceTo(origin)>.25)Signal.cue(self,DASH,origin,self.getPos(),2);
        }
        Arena.face(self,point);
        boolean snake=self.kind()==Beast.SERPENT;
        boolean end=b.effect()==RAM_FINISH || b.effect()==FIRE_FINISH || b.effect()==IRON_PIERCE || b.effect()==SNAKE_END;
        boolean close=self.squaredDistanceTo(point)<(snake?14*14:25);
        Vec3d where=close?point:self.getPos().add(Arena.forward(self).multiply(1.55));
        if(snake)where=close&&target!=null?target.getBoundingBox().getCenter():where.add(0,.85,0);
        Signal.cue(self,b.effect(),self.getPos(),where);
        if(b.sound()!=null)Sounds.play(self,b.sound(),end?1.04f:b.power()==0?.53f:.78f);
        if(b.power()==0)return;
        if(!ultimate() && last<b.t() && (last<=7||self.getRandom().nextInt(4)==0)){
            int variants=switch(self.kind()){case RAM,SERPENT->4;case HORSE->3;default->7;};
            voice("effort"+(1+self.getRandom().nextInt(variants)),snake?22:18,.69f);
        }
        if(!close)return;
        double radius=snake?(end?2.32:ultimate()?1.72:1.21):end?3.56:ram()?1.49:ultimate()?2.53:1.81;
        // All hit queries originate on the server and pass the same master/team checks as the polearm.
        for(var l:Arena.around(owner,point,radius)){
            if(l!=target && ram() && !end && !together && l.squaredDistanceTo(self)>10)continue;
            if(self.squaredDistanceTo(l)>(snake?14*14:36) || !self.canSee(l) || !Arena.hit(self,l,b.power()))continue;
            Signal.cue(self,HIT,l.getPos(),l.getPos());
            switch(self.kind()){
                case ROOSTER->{
                    l.setOnFireFor(Arena.normalTrial(owner)?1:ultimate()?6:4);
                    self.heal(ultimate()?2:1);
                }
                case SERPENT->l.addStatusEffect(new StatusEffectInstance(Hongyuan.VENOM,Arena.normalTrial(owner)?40:ultimate()?130:85,Arena.normalTrial(owner)?0:ultimate()?2:1));
                case HORSE->{
                    l.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS,ultimate()?110:64,ultimate()?3:1));
                    if(!Arena.frozen(l))l.takeKnockback(end?2.3:1.15,self.getX()-l.getX(),self.getZ()-l.getZ());
                }
                case RAM->{
                    if(!Arena.frozen(l)){
                        l.takeKnockback(end?2.6:ultimate()?.89:1.27,self.getX()-l.getX(),self.getZ()-l.getZ());
                        l.addVelocity(0,end?.36:.13,0);l.velocityModified=true;
                    }
                }
            }
            if(!l.isAlive() && !killed){praiseUntil=now()+72;killed=true;}
        }
    }
}

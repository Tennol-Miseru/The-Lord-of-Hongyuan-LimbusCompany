package dev.hongyuan;

import net.minecraft.entity.*;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.attribute.*;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.*;
import net.minecraft.entity.effect.*;
import net.minecraft.entity.mob.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.text.Text;
import net.minecraft.util.math.*;
import net.minecraft.world.World;

import java.util.*;
import static dev.hongyuan.Signal.Move.*;

public final class Retainer extends PathAwareEntity {
    public static final int AUTO_DELAY=300;
    private static final TrackedData<Integer> KIND=DataTracker.registerData(Retainer.class,TrackedDataHandlerRegistry.INTEGER);
    private UUID master;
    private long autoAt, next, ward, waiting, holdAuto;
    private int absent,healProgress;
    private boolean answerPending;
    private final HareCombat hare=new HareCombat(this);
    private final FlockCombat flock=new FlockCombat(this);
    public Retainer(EntityType<? extends Retainer> type,World world){
        super(type,world); setPersistent(); setCanPickUpLoot(false);
    }
    public static DefaultAttributeContainer.Builder attributes(){
        return MobEntity.createMobAttributes().add(EntityAttributes.GENERIC_MAX_HEALTH,Beast.MAX_HEALTH)
            .add(EntityAttributes.GENERIC_FOLLOW_RANGE,30).add(EntityAttributes.GENERIC_MOVEMENT_SPEED,.33)
            .add(EntityAttributes.GENERIC_ATTACK_DAMAGE,6).add(EntityAttributes.GENERIC_ARMOR,7)
            .add(EntityAttributes.GENERIC_STEP_HEIGHT,1.2).add(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE,.5);
    }
    @Override protected void initGoals(){goalSelector.add(0,new SwimGoal(this));}
    @Override protected void initDataTracker(DataTracker.Builder b){super.initDataTracker(b);b.add(KIND,0);}
    public Beast kind(){return Beast.of(dataTracker.get(KIND));}
    LivingEntity principal(){return Arena.resolve(this,master);}
    public boolean belongsTo(LivingEntity actor){return actor.getUuid().equals(master);}
    private boolean trialGuard;
    public void bind(LivingEntity owner,Beast kind){
        master=owner.getUuid();
        trialGuard=owner instanceof Monarch && Arena.normalTrial(owner);
        if(trialGuard)Monarch.balanceTrial(this);
        dataTracker.set(KIND,kind.ordinal());
        getAttributeInstance(EntityAttributes.GENERIC_MOVEMENT_SPEED).setBaseValue(kind.speed);
        setHealth(getMaxHealth());
        autoAt=getWorld().getTime()+AUTO_DELAY;
    }
    @Override public Text getName(){return hasCustomName()?super.getName():Text.literal("黑兽 · "+kind().title);}
    @Override public void writeCustomDataToNbt(NbtCompound tag){
        super.writeCustomDataToNbt(tag);if(master!=null)tag.putUuid("Lord",master);
        tag.putBoolean("TrialGuard",trialGuard);
        tag.putInt("Kind",kind().ordinal());
        writeProgress(tag);
    }
    @Override public void readCustomDataFromNbt(NbtCompound tag){
        super.readCustomDataFromNbt(tag); if(tag.containsUuid("Lord"))master=tag.getUuid("Lord");
        dataTracker.set(KIND,Beast.of(tag.getInt("Kind")).ordinal());
        // Old worlds store the previous 36–56 point base attribute on the
        // entity. Preserve the wounded fraction when upgrading an existing ally.
        var hp=getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH);
        trialGuard=tag.getBoolean("TrialGuard");
        if(trialGuard)Monarch.balanceTrial(this);
        else if(hp.getBaseValue()!=Beast.MAX_HEALTH){
            float ratio=getHealth()/Math.max(1f,getMaxHealth());
            hp.setBaseValue(Beast.MAX_HEALTH);
            setHealth(ratio*getMaxHealth());
        }
        readProgress(tag);
    }
    private void writeProgress(NbtCompound tag){
        tag.putLong("Auto",autoAt);
        tag.putLong("Ward",ward);
        tag.putLong("NextStrike",next);
        tag.putInt("NormalStep",kind()==Beast.HARE?hare.nextNormal():flock.nextNormal());
        tag.putInt("HealProgress",healProgress);
    }
    private void readProgress(NbtCompound tag){
        autoAt=tag.getLong("Auto");ward=tag.getLong("Ward");next=tag.getLong("NextStrike");
        if(kind()==Beast.HARE)hare.nextNormal(tag.getInt("NormalStep"));
        else flock.nextNormal(tag.getInt("NormalStep"));
        healProgress=MathHelper.clamp(tag.getInt("HealProgress"),0,39);
    }
    // Retire only combat state. Entity UUID, position, target, navigation and
    // unfinished attacks belong to the old appearance and must never be replayed.
    NbtCompound reserveState(){
        NbtCompound tag=new NbtCompound();
        writeProgress(tag);
        tag.putFloat("Health",getHealth());
        tag.putFloat("Absorption",getAbsorptionAmount());
        tag.putInt("Fire",getFireTicks());
        tag.putInt("Frozen",getFrozenTicks());
        tag.putInt("Air",getAir());
        NbtList effects=new NbtList();
        for(var effect:getStatusEffects())effects.add(effect.writeNbt());
        tag.put("Effects",effects);
        return tag;
    }
    void restoreState(NbtCompound tag){
        if(tag==null || !(tag.getFloat("Health")>0))return;
        readProgress(tag);
        var effects=tag.getList("Effects",NbtElement.COMPOUND_TYPE);
        for(int i=0;i<effects.size();i++){
            var effect=StatusEffectInstance.fromNbt(effects.getCompound(i));
            if(effect!=null)addStatusEffect(effect);
        }
        // Apply after effects, otherwise absorption and health boost refill on every swap.
        setHealth(tag.getFloat("Health"));
        setAbsorptionAmount(tag.getFloat("Absorption"));
        setFireTicks(tag.getInt("Fire"));
        setFrozenTicks(tag.getInt("Frozen"));
        if(tag.contains("Air"))setAir(tag.getInt("Air"));
    }
    private LivingEntity ownerForSave(){
        LivingEntity owner=Arena.resolve(this,master);
        return owner==null && master!=null?getServer().getPlayerManager().getPlayer(master):owner;
    }
    void preserveOnUnload(){
        if(getHealth()<=0 || master==null)return;
        var owner=ownerForSave();
        if(owner instanceof Bearer)Orders.get(owner).remember(this);
    }
    Vec3d formation(LivingEntity owner){
        // Leave the centreline behind the player open for vanilla's four-block chase camera.
        double angle=switch(kind()){case HARE->-1.32;case HORSE->1.32;case SERPENT->.55;case ROOSTER->-.68;case RAM->.68;};
        return owner.getPos().subtract(Arena.forward(owner).rotateY((float)angle).multiply(kind()==Beast.SERPENT?4.05:2.7));
    }
    void rejoin(LivingEntity owner){
        navigation.stop();
        if(!Arena.blink(this,formation(owner),false))Arena.blink(this,owner.getPos(),false);
        appear();
    }
    boolean hearingOrder(){
        LivingEntity owner=Arena.resolve(this,master);
        return owner instanceof Bearer && Orders.get(owner).speaking(getWorld().getTime());
    }
    private void answer(){
        answerPending=false;
        if(kind()==Beast.HARE)hare.greet();else flock.greet();
    }
    void enter(boolean greet){
        appear();
        if(greet){if(hearingOrder())answerPending=true;else answer();}
    }
    private void appear(){ Signal.cue(this,ENTRY,getPos().subtract(Arena.forward(this).multiply(5)).add(0,2.5,0),getPos()); }
    void retreat(){
        Signal.cue(this,EXIT,getPos(),getPos().add(Arena.forward(this).multiply(-6.5)).add(0,3.4,0));
        hare.cancel();flock.cancel();discard();
    }
    int remaining(){return (int)Math.max(0,autoAt-getWorld().getTime());}
    void releaseOrder(){waiting=holdAuto=0;}
    void reserve(long t,long end){
        if(flock.current()!=null || hare.striking())Signal.cue(this,RESUME);
        answerPending=false;waiting=t;holdAuto=end;next=0;hare.cancel();flock.cancel();navigation.stop();
    }
    @Override public void onDeath(DamageSource damage){
        if(!getWorld().isClient){
            if(kind()==Beast.HARE)Sounds.speak(this,"hare_fall",.86f);
            else flock.fallen();
            LivingEntity owner=ownerForSave();
            if(owner instanceof Bearer)Orders.get(owner).fallen(owner,this);
        }
        super.onDeath(damage);
    }
    public void ultimate(LivingEntity target,boolean command){
        long t=getWorld().getTime();
        if(!command && (t<autoAt || t<waiting || t<holdAuto))return;
        art(target,target==null?getPos().add(Arena.forward(this).multiply(3)):target.getPos(),kind().artDuration(),false);
    }
    void joinDance(LivingEntity target,Vec3d point,int time){art(target,point,time,true);}
    private void art(LivingEntity target,Vec3d point,int time,boolean duet){
        long start=getWorld().getTime();
        waiting=0;autoAt=start+AUTO_DELAY;next=start+time;
        navigation.stop();
        if(kind()==Beast.HARE)hare.begin(HARE_ART,target,point,time,duet);
        else flock.art(target,point,time,duet);
    }
    Signal.Move activeScore(){return flock.current();}
    boolean performingArt(){return kind()==Beast.HARE?hare.ultimate():flock.ultimate();}
    boolean guard(LivingEntity actor,DamageSource source,float amount){
        long t=getWorld().getTime();
        if(t<ward || squaredDistanceTo(actor)>12*12 || source.getAttacker()==this)return false;
        ward=t+55;
        Vec3d origin=getPos();
        if(source.getAttacker() instanceof LivingEntity l){
            if(Arena.enemy(actor,l))setTarget(l);
            Arena.blink(this,actor.getPos().add(Arena.toward(actor.getPos(),l.getPos()).multiply(1.25)),true);
            Arena.face(this,l);
        }
        Signal.cue(this,GUARD,origin,actor.getPos());
        Signal.cue(this,INTERCEPT,getPos(),actor.getPos(),Score.duration(INTERCEPT));
        if(!hare.striking())next=Math.max(next,t+Score.duration(INTERCEPT));
        hare.effort();
        damage(source,Math.max(.5f,amount*.45f));
        return true;
    }
    @Override public boolean damage(DamageSource source,float amount){
        if(!getWorld().isClient && source.getAttacker() instanceof LivingEntity l && (belongsTo(l) || ((l instanceof Retainer || l instanceof Monarch) && !Arena.opponents(l,this))))return false;
        return super.damage(source,amount);
    }
    @Override public boolean handleFallDamage(float distance,float multiplier,DamageSource source){return false;}
    @Override public void tick(){
        super.tick();
        if(getWorld().isClient || !isAlive())return;
        if(!kind().available()){discard();return;}
        LivingEntity owner=Arena.resolve(this,master);
        if(owner==null || !(owner instanceof Bearer)){
            navigation.stop();
            if(++absent>100)discard();
            return;
        }
        if(!trialGuard && owner instanceof Monarch && Arena.normalTrial(owner)){
            trialGuard=true;
            Monarch.balanceTrial(this);
        }
        absent=0;
        Orders orders=Orders.get(owner);
        if(!orders.owns(this)){discard();return;}
        if(owner.isSpectator()){navigation.stop();return;}
        long t=getWorld().getTime();
        if(kind()==Beast.ROOSTER && ++healProgress>=40){
            healProgress=0;
            if(getHealth()<getMaxHealth())heal(2);
        }
        if(squaredDistanceTo(owner)>30*30 || getY()<owner.getY()-9)rejoin(owner);
        if(t<=waiting){navigation.stop();return;}
        if(answerPending && !orders.speaking(t))answer();
        if(kind()==Beast.HARE){
            if(hare.tick(owner))return;
        }else{
            if(t>=autoAt && t>=holdAuto && Arena.enemy(owner,getTarget()) &&
                    owner.squaredDistanceTo(getTarget())<26*26 && canSee(getTarget()))ultimate(getTarget(),false);
            if(flock.tick(owner))return;
        }
        LivingEntity target=orders.focus(owner);
        if(target==null && Arena.enemy(owner,owner.getAttacker()) && owner.squaredDistanceTo(owner.getAttacker())<400)
            target=owner.getAttacker();
        if(target==null && Arena.enemy(owner,getTarget()) && getTarget().squaredDistanceTo(owner)<19*19)
            target=getTarget();
        if(target==null && age%6==0)target=Arena.nearest(owner,owner.getPos(),14);
        setTarget(target);
        if(target==null){
            Vec3d slot=formation(owner);
            if(squaredDistanceTo(owner)>16*16){rejoin(owner);return;}
            double gap=squaredDistanceTo(slot);
            if(gap>3.5 && age%6==0){
                // Pace the owner at close range. Long catch-up runs and combat retain full mobility.
                double pace=MathHelper.lerp(MathHelper.clamp((Math.sqrt(gap)-4)/5,0,1),
                        Math.min(1.0,.245/kind().speed),1.15);
                navigation.startMovingTo(slot.x,slot.y,slot.z,pace);
            }else if(gap<1.45)navigation.stop();
            if(navigation.isIdle())lookControl.lookAt(owner,22,22);
            return;
        }
        lookControl.lookAt(target,70,60);
        if(t>=autoAt && t>=holdAuto && canSee(target)){ultimate(target,false);return;}
        double d=squaredDistanceTo(target);
        if(d>kind().reach*kind().reach || !canSee(target)){
            if(age%4==0)navigation.startMovingTo(target,kind()==Beast.HARE?1.45:1.16);
            if(kind()==Beast.HARE && d>32 && age%16==0 && canSee(target))rush(target,1.6,false);
            if(kind()==Beast.RAM && d<64 && t>=next && canSee(target))standard(target,t);
            if(kind()==Beast.HORSE && d<64 && t>=next && canSee(target)){
                rush(target,1.35,false);
                if(squaredDistanceTo(target)<12)standard(target,t);
            }
        }else{
            navigation.stop();
            if(t>=next)standard(target,t);
        }
    }
    private void standard(LivingEntity target,long t){
        if(kind()==Beast.HARE){
            next=t+hare.normal(target)+2;return;
        }
        next=t+flock.normal(target)+2;
    }
    private void rush(LivingEntity target,double offset,boolean side){
        Vec3d start=getPos();
        Vec3d dir=Arena.toward(target.getPos(),start);
        if(side)dir=dir.rotateY(1.75f);
        if(Arena.blink(this,target.getPos().add(dir.multiply(offset)),true)){
            Arena.face(this,target); Signal.cue(this,DASH,start,getPos());
        }
    }

}


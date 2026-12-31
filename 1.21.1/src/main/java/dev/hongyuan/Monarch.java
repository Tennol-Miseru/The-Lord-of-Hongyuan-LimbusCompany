package dev.hongyuan;

import net.minecraft.entity.*;
import net.minecraft.entity.ai.goal.*;
import net.minecraft.entity.attribute.*;
import net.minecraft.entity.mob.*;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.world.World;
import static dev.hongyuan.Orders.Skill.*;

public final class Monarch extends PathAwareEntity implements Bearer {
    static final int MAX_HEALTH=300;
    private final Orders orders=new Orders();
    private boolean revivalUsed;
    private java.util.UUID challenger;
    java.util.UUID challenger(){return challenger;}
    static final int TRIAL_HEALTH=100;
    static void balanceTrial(LivingEntity unit){
        boolean boss=unit instanceof Monarch;
        float fraction=unit.getHealth()/Math.max(1f,unit.getMaxHealth());
        unit.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH).setBaseValue(TRIAL_HEALTH);
        unit.getAttributeInstance(EntityAttributes.GENERIC_ARMOR).setBaseValue(boss?4:2);
        unit.getAttributeInstance(EntityAttributes.GENERIC_ATTACK_DAMAGE).setBaseValue(boss?4:3);
        unit.setHealth(unit.getMaxHealth()*fraction);
    }
    private boolean bloodTrial;
    boolean normalTrial(){return challenger!=null && !bloodTrial;}
    void challenge(net.minecraft.server.network.ServerPlayerEntity player,boolean blood){
        bloodTrial=blood;
        challenger=player.getUuid();
        if(normalTrial())balanceTrial(this);
        setTarget(player);
        Arena.face(this,player);
        decision=getWorld().getTime()+36;
    }
    private long protectedUntil;
    boolean resurgent(){return getWorld().getTime()<protectedUntil;}
    boolean consumeRevival(){
        if(revivalUsed)return false;
        revivalUsed=true;
        if(challenger!=null){
            protectedUntil=getWorld().getTime()+30;
            var player=getWorld().getPlayerByUuid(challenger);
            if(player!=null)player.sendMessage(net.minecraft.text.Text.literal("君子不死！"),true);
        }
        getWorld().sendEntityStatus(this,(byte)35);
        return true;
    }
    private java.util.UUID provokedBy;
    private long pursuitEnd;
    boolean angryAt(LivingEntity e){
        return e!=null && e.getUuid().equals(provokedBy) && getWorld().getTime()<pursuitEnd;
    }
    LivingEntity pursuit(){
        if(provokedBy==null || getWorld().getTime()>=pursuitEnd)return null;
        var e=Arena.resolve(this,provokedBy);
        return e!=null && squaredDistanceTo(e)<=26*26 && Arena.enemy(this,e)?e:null;
    }
    void retaliate(LivingEntity e){
        provokedBy=e.getUuid();
        pursuitEnd=getWorld().getTime()+200;
        setTarget(e);
        for(var b:Beast.ROSTER){
            var ally=orders.find(this,b);
            if(ally!=null)ally.setTarget(e);
        }
    }
    private long decision;
    private int cycle;
    public Monarch(EntityType<? extends Monarch> type,World world){
        super(type,world);
        setPersistent();setCanPickUpLoot(false);
        equipStack(EquipmentSlot.MAINHAND,new ItemStack(Hongyuan.BLADE));setEquipmentDropChance(EquipmentSlot.MAINHAND,-2f);
    }
    public static DefaultAttributeContainer.Builder attributes(){
        return MobEntity.createMobAttributes().add(EntityAttributes.GENERIC_MAX_HEALTH,MAX_HEALTH)
            .add(EntityAttributes.GENERIC_MOVEMENT_SPEED,.34).add(EntityAttributes.GENERIC_ATTACK_DAMAGE,10)
            .add(EntityAttributes.GENERIC_ARMOR,14).add(EntityAttributes.GENERIC_FOLLOW_RANGE,26)
            .add(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE,.65);
    }
    @Override public Orders hongyuan$orders(){return orders;}
    @Override protected void initGoals(){
        goalSelector.add(0,new SwimGoal(this)); goalSelector.add(9,new LookAroundGoal(this));
    }
    @Override public void writeCustomDataToNbt(NbtCompound tag){
        super.writeCustomDataToNbt(tag); orders.save(this,tag);tag.putInt("Cycle",cycle);
        tag.putBoolean("BloodTrial",bloodTrial);
        tag.putBoolean("HongyuanRevivalUsed",revivalUsed);
        if(challenger!=null)tag.putUuid("Challenger",challenger);
    }
    @Override public void readCustomDataFromNbt(NbtCompound tag){
        super.readCustomDataFromNbt(tag);orders.load(tag);cycle=tag.getInt("Cycle");
        revivalUsed=tag.getBoolean("HongyuanRevivalUsed");
        challenger=tag.containsUuid("Challenger")?tag.getUuid("Challenger"):null;
        bloodTrial=tag.getBoolean("BloodTrial");
        if(normalTrial()){balanceTrial(this);orders.restrictTrialRoster();return;}
        // Upgrade the former default only. Preserve injuries and custom attributes.
        var hp=getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH);
        if(!tag.contains("HongyuanRevivalUsed") && hp.getBaseValue()==120){
            float ratio=getHealth()/Math.max(1f,getMaxHealth());
            hp.setBaseValue(MAX_HEALTH);
            setHealth(getMaxHealth()*ratio);
        }
    }
    @Override public void tick(){
        super.tick();
        if(getWorld().isClient || !isAlive() || isAiDisabled())return;
        if(challenger!=null && !Projection.active(this)){
            orders.dismiss(this,null);discard();return;
        }
        orders.tick(this);
        if(orders.busy()){navigation.stop();return;}
        var target=getTarget();
        var threat=pursuit();
        if(threat!=null){
            target=threat;setTarget(threat);
        }else if(challenger!=null){
            var player=getWorld().getPlayerByUuid(challenger);
            if(!Arena.enemy(this,player)){navigation.stop();return;}
            target=player;setTarget(target);
        }else if(!Arena.enemy(this,target) || squaredDistanceTo(target)>24*24){
            if(age%8!=0)return;
            target=Arena.nearest(this,getPos(),18);setTarget(target);
        }
        if(target==null){navigation.stop();return;}
        Arena.face(this,target);
        long t=getWorld().getTime();
        if(t>=decision && canSee(target)){
            var action=switch(cycle%6){
                case 0,3 -> RESPONSE;
                case 5 -> normalTrial()?PATH:MUSTER;
                default -> PATH;
            };
            int slot=Math.floorMod(cycle/3,Beast.ROSTER.size());
            Beast chosen=Beast.ROSTER.get(slot);
            for(int i=1;i<Beast.ROSTER.size() && orders.resummonIn(this,chosen)>0;i++)
                chosen=Beast.ROSTER.get((slot+i)%Beast.ROSTER.size());
            if(!orders.begin(this,action,chosen,target) && action!=PATH)orders.begin(this,PATH,chosen,target);
            decision=t+130;cycle++;return;
        }
        if(squaredDistanceTo(target)>12 || !canSee(target)){
            if(age%5==0)navigation.startMovingTo(target,1.12);
        }else{
            navigation.stop();orders.swing(this);
        }
    }
}

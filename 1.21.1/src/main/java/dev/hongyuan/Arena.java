package dev.hongyuan;

import net.minecraft.entity.*;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.mob.*;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.ProjectileEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;
import net.minecraft.world.RaycastContext;
import net.minecraft.util.hit.HitResult;

import java.util.*;

final public class Arena {
    private static final Map<Entity,Map<UUID,Long>> FROZEN=new WeakHashMap<>();
    public static boolean frozen(Entity e) {
        var effects=FROZEN.get(e);
        if(effects==null)return false;
        effects.values().removeIf(end->end<=e.getWorld().getTime());
        if(e.isAlive() && !effects.isEmpty())return true;
        FROZEN.remove(e);
        return false;
    }
    static void release(LivingEntity actor){
        FROZEN.values().removeIf(map->{map.remove(actor.getUuid());return map.isEmpty();});
    }
    static void stop(LivingEntity actor,Vec3d point,int ticks){
        long until=actor.getWorld().getTime()+ticks;
        for(var e:actor.getWorld().getOtherEntities(actor,Box.of(point,21,21,21))){
            if(e instanceof LivingEntity l && !(l instanceof PlayerEntity) && enemy(actor,l) || e instanceof ProjectileEntity proj
                && proj.getOwner() instanceof LivingEntity l2 && enemy(actor,l2)){
                FROZEN.computeIfAbsent(e,key->new HashMap<>()).merge(actor.getUuid(),until,Math::max);
            }
        }
        Signal.cue(actor,Signal.Move.STOP,actor.getPos(),point,ticks);
    }

    static LivingEntity principal(LivingEntity e){return e instanceof Retainer r?r.principal():e;}
    static boolean opponents(LivingEntity a,LivingEntity b){
        var x=principal(a);var y=principal(b);
        if(x==null || y==null || x==y || x.isTeammate(y))return false;
        if(x instanceof Monarch && y instanceof Monarch)return true;
        if(x instanceof Monarch m && y instanceof MobEntity)return m.angryAt(b);
        if(y instanceof Monarch m && x instanceof MobEntity)return m.angryAt(a);
        return (x instanceof Monarch left && y.getUuid().equals(left.challenger()))
            || (y instanceof Monarch right && x.getUuid().equals(right.challenger()));
    }
    static boolean normalTrial(LivingEntity e){return principal(e) instanceof Monarch m && m.normalTrial();}
    static boolean duelist(LivingEntity e){
        return principal(e) instanceof Monarch m && m.challenger()!=null;
    }
    private static boolean needsCrosshair(LivingEntity target){
        return !(target instanceof Monster) || target instanceof net.minecraft.entity.mob.Angerable
                || target instanceof PiglinEntity || target instanceof SpiderEntity;
    }
    static boolean enemy(LivingEntity master,LivingEntity target){
        return eligible(master,target,false);
    }
    // Only a player's skill may acquire a passive mob. AI follows the order
    // through its hits, but cannot independently pick another passive mob.
    private static boolean eligible(LivingEntity master,LivingEntity target,boolean selecting){
        if (target==null || target==master || !target.isAlive() || target.isRemoved() ||
            target.getWorld()!=master.getWorld() || target.isSpectator() || target.isInvulnerable()
            || master.isTeammate(target) || target instanceof TameableEntity t && t.isTamed())return false;
        if(master instanceof Monarch m && m.angryAt(target))return true;
        if(target instanceof Retainer || target instanceof Monarch || target instanceof PlayerEntity || duelist(master))
            return opponents(master,target);
        if(master instanceof PlayerEntity && target instanceof MobEntity && target.isAttackable()
                && (selecting || Orders.get(master).commanded(master,target)))return true;
        if(master instanceof PlayerEntity && needsCrosshair(target))return false;
        return target instanceof Monster || target instanceof MobEntity mob &&
            (mob.getTarget()==master || master.getAttacker()==mob || master.getAttacking()==mob);
    }
    static List<LivingEntity> around(LivingEntity master,Vec3d center,double range) {
        return master.getWorld().getEntitiesByClass(LivingEntity.class,Box.of(center,2*range,2*range,2*range),
            l->enemy(master,l) && l.getBoundingBox().squaredMagnitude(center)<=range*range);
    }
    // A player's deliberate sweep is not the AI hostility query. Keep the latter
    // narrow, so standing near a village never makes it a target for the court.
    static List<LivingEntity> bladeTargets(LivingEntity actor,Vec3d center,double range){
        if(!(actor instanceof PlayerEntity))return around(actor,center,range);
        var box=Box.of(center,2*range,2*range,2*range);
        return actor.getWorld().getEntitiesByClass(LivingEntity.class,box,l->
                l!=actor && l.isAlive() && !l.isRemoved() && !l.isSpectator() && !l.isInvulnerable()
                && l.isAttackable() && !(l instanceof PlayerEntity) && !actor.isTeammate(l)
                && !(l instanceof Retainer r && r.belongsTo(actor)) && (!duelist(l) || opponents(actor,l))
                && l.getBoundingBox().squaredMagnitude(center)<=range*range);
    }
    static LivingEntity nearest(LivingEntity master,Vec3d center,double range){
        return around(master,center,range).stream().filter(master::canSee)
            .min(Comparator.comparingDouble(l->l.squaredDistanceTo(center))).orElse(null);
    }
    static LivingEntity aim(LivingEntity user,double range,boolean fallback){
        if(user instanceof Monarch mob && enemy(mob,mob.getTarget()) && mob.canSee(mob.getTarget())
            && mob.squaredDistanceTo(mob.getTarget())<=range*range)return mob.getTarget();
        Vec3d origin=user.getEyePos(),look=user.getRotationVec(1),end=origin.add(look.multiply(range));
        if(user instanceof PlayerEntity){
            // Resolve the first crosshair hit before filtering allies. Never aim
            // through a wall, a pet or another entity at a passive target.
            var block=user.getWorld().raycast(new RaycastContext(origin,end,
                    RaycastContext.ShapeType.COLLIDER,RaycastContext.FluidHandling.NONE,user));
            Vec3d limit=block.getType()==HitResult.Type.MISS?end:block.getPos();
            var hit=net.minecraft.entity.projectile.ProjectileUtil.raycast(user,origin,limit,
                    new Box(origin,limit).expand(1),e->!e.isSpectator() && e.canHit(),
                    origin.squaredDistanceTo(limit));
            if(hit!=null && hit.getEntity() instanceof LivingEntity l && eligible(user,l,true))return l;
        }
        LivingEntity pick=null;double best=Double.MAX_VALUE;
        for(var l:around(user,user.getPos(),range)){
            if(user instanceof PlayerEntity && needsCrosshair(l) && !opponents(user,l))continue;
            if(!user.canSee(l))continue;
            Vec3d to=l.getBoundingBox().getCenter().subtract(origin);
            boolean aimed=l.getBoundingBox().expand(.45).raycast(origin,end).isPresent();
            double dot=to.normalize().dotProduct(look);
            if(!aimed && dot<.72 && !fallback)continue;
            double score=(aimed?0:dot>.72?20:45)+to.length()+5*(1-dot);
            if(score<best){pick=l;best=score;}
        }
        return pick;
    }
    static Vec3d forward(LivingEntity e){
        double r=Math.toRadians(e.getYaw());
        return new Vec3d(-Math.sin(r),0,Math.cos(r));
    }
    static Vec3d toward(Vec3d start,Vec3d end) {
        Vec3d delta=end.subtract(start).multiply(1,0,1);
        return delta.lengthSquared()<.001?new Vec3d(1,0,0):delta.normalize();
    }
    static void face(LivingEntity a,LivingEntity b) {
        face(a,b.getPos());
    }
    static void face(LivingEntity a,Vec3d point){
        Vec3d delta=point.subtract(a.getPos());
        float yaw=(float)Math.toDegrees(Math.atan2(-delta.x,delta.z));
        a.setYaw(yaw); a.setHeadYaw(yaw); a.setBodyYaw(yaw);
    }
    static boolean hit(LivingEntity source,LivingEntity victim,float amount){
        if(!victim.isAlive())return false;
        DamageSource damage=source instanceof PlayerEntity p?source.getDamageSources().playerAttack(p):source.getDamageSources().mobAttack(source);
        int old=victim.timeUntilRegen;
        victim.timeUntilRegen=0;
        // Scripted strikes bypass the attack attribute. Scale each beat once.
        if(normalTrial(source))amount=Math.min(source instanceof Monarch?4f:3f,amount*.25f);
        boolean ok=victim.damage(damage,amount);
        if(!ok)victim.timeUntilRegen=old;
        return ok;
    }

    // Search only loaded chunks. A blink requires a clear body-sized landing and a solid floor.
    static Vec3d ground(LivingEntity actor, Vec3d desired) {
        var w=actor.getWorld();
        for(int dy:new int[]{0,1,-1,2,-2}){
            Vec3d p=new Vec3d(desired.x,Math.floor(desired.y)+dy,desired.z);
            BlockPos pos=BlockPos.ofFloored(p);
            if(!w.isChunkLoaded(pos) || !w.getWorldBorder().contains(pos)
                || !w.getBlockState(pos.down()).isSideSolidFullSquare(w,pos.down(),Direction.UP)
                || !w.getFluidState(pos).isEmpty() || w.getBlockState(pos).isOf(net.minecraft.block.Blocks.FIRE)) continue;
            Box box=actor.getDimensions(actor.getPose()).getBoxAt(p);
            if(w.isSpaceEmpty(actor,box) && w.getWorldBorder().contains(box))return p;
        }
        return null;
    }
    static boolean blink(LivingEntity actor,Vec3d dest,boolean line){
        Vec3d p=ground(actor,dest);
        if(p==null || actor.hasVehicle() || actor.hasPassengers())return false;
        if(line && actor.getWorld().raycast(new RaycastContext(actor.getEyePos(),p.add(0,1.3,0),
            RaycastContext.ShapeType.COLLIDER,RaycastContext.FluidHandling.NONE,actor)).getType()!=HitResult.Type.MISS)return false;
        actor.requestTeleport(p.x,p.y,p.z);
        actor.fallDistance=0;
        actor.setVelocity(Vec3d.ZERO);
        return true;
    }
    static LivingEntity resolve(LivingEntity master,UUID id){
        return id!=null && master.getWorld() instanceof ServerWorld w && w.getEntity(id) instanceof LivingEntity l && l.isAlive()?l:null;
    }
}

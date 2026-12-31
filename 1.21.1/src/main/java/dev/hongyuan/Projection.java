package dev.hongyuan;

import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.block.*;
import net.minecraft.entity.*;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;
import net.minecraft.world.PersistentState;

import java.io.*;
import java.util.*;

/** An air-only overlay. Persist the exact positions, expected states and original air
 * variants before editing the world. Recover unfinished overlays on the next load,
 * even when the summoner has logged out or the mod's template has changed. */
public final class Projection extends PersistentState {
    private static final String KEY="hongyuan_projections";
    private static final Type<Projection> TYPE=new Type<>(Projection::new,(nbt,lookup)->read(nbt),null);
    private static final Map<ServerWorld,Projection> WORLDS=new java.util.concurrent.ConcurrentHashMap<>();
    private static final int FLAGS=Block.NOTIFY_LISTENERS|Block.FORCE_STATE|Block.SKIP_DROPS;
    private static final int RADIUS=25, HEIGHT=12;
    private record Tile(BlockPos offset,BlockState shown){}
    private static final class Template {
        static final List<Tile> TILES=load();
        private static List<Tile> load(){
            try(var in=Objects.requireNonNull(Projection.class.getResourceAsStream("/data/hongyuan/structure/courtyard.nbt"))){
                var root=NbtIo.readCompressed(in,NbtSizeTracker.of(4L<<20));
                List<BlockState> palette=palette(root);
                var list=root.getList("blocks",NbtElement.COMPOUND_TYPE);
                var tiles=new ArrayList<Tile>(list.size());
                var unique=new HashSet<BlockPos>();
                for(int i=0;i<list.size();i++){
                    var n=list.getCompound(i);
                    var v=n.getList("pos",NbtElement.INT_TYPE);
                    var pos=new BlockPos(v.getInt(0)-RADIUS,v.getInt(1),v.getInt(2)-RADIUS);
                    var state=palette.get(n.getInt("state"));
                    if(!unique.add(pos) || Math.abs(pos.getX())>RADIUS || Math.abs(pos.getZ())>RADIUS ||
                            pos.getY()<0 || pos.getY()>=HEIGHT || state.isAir() || state.hasBlockEntity())
                        throw new IOException("Invalid courtyard block at "+pos);
                    tiles.add(new Tile(pos,state));
                }
                if(tiles.size()!=6275)throw new IOException("Incomplete courtyard: "+tiles.size());
                return List.copyOf(tiles);
            }catch(IOException ex){throw new UncheckedIOException(ex);}
        }
    }
    private static List<BlockState> palette(NbtCompound data){
        var p=data.getList("palette",NbtElement.COMPOUND_TYPE);
        var states=new ArrayList<BlockState>();
        for(int i=0;i<p.size();i++)states.add(NbtHelper.toBlockState(Registries.BLOCK.getReadOnlyWrapper(),p.getCompound(i)));
        return states;
    }
    private record Change(BlockPos pos,BlockState before,BlockState shown){}
    private static final class Trial {
        final UUID owner,lord;
        final BlockPos floor,home;
        final List<Change> changes=new ArrayList<>();
        boolean recovery;
        int fade=-1;
        int fadeSize;
        int order(Change c){
            int x=c.pos.getX()-floor.getX(),z=c.pos.getZ()-floor.getZ();
            return (c.pos.getY()-floor.getY())*1400+x*x+z*z;
        }
        Trial(UUID owner,UUID lord,BlockPos floor,BlockPos home){
            this.owner=owner;this.lord=lord;this.floor=floor;this.home=home;
        }
        boolean contains(BlockPos pos,int radius){
            return Math.abs(pos.getX()-floor.getX())<=radius && Math.abs(pos.getZ()-floor.getZ())<=radius
                && pos.getY()>=floor.getY()-1 && pos.getY()<=floor.getY()+HEIGHT;
        }
        NbtCompound save(){
            var n=new NbtCompound();
            n.putUuid("Owner",owner);n.putUuid("Lord",lord);n.putLong("Floor",floor.asLong());n.putLong("Home",home.asLong());
            var palette=new LinkedHashMap<BlockState,Integer>();
            long[] positions=new long[changes.size()];
            int[] ids=new int[2*changes.size()];
            int i=0;
            for(var c:changes){
                positions[i]=c.pos.asLong();
                ids[i*2]=palette.computeIfAbsent(c.before,b->palette.size());
                ids[i*2+1]=palette.computeIfAbsent(c.shown,b->palette.size());i++;
            }
            var p=new NbtList();
            for(var state:palette.keySet())p.add(NbtHelper.fromBlockState(state));
            n.put("palette",p);n.putLongArray("Pos",positions);n.putIntArray("States",ids);
            return n;
        }
        static Trial load(NbtCompound n){
            var trial=new Trial(n.getUuid("Owner"),n.getUuid("Lord"),BlockPos.fromLong(n.getLong("Floor")),BlockPos.fromLong(n.getLong("Home")));
            var p=palette(n);
            int[] ids=n.getIntArray("States");long[] positions=n.getLongArray("Pos");
            for(int i=0;i<positions.length;i++){
                var pos=BlockPos.fromLong(positions[i]);
                var before=p.get(ids[2*i]);
                var shown=p.get(ids[2*i+1]);
                if(trial.contains(pos,RADIUS) && before.isAir() && !shown.isAir() && !shown.hasBlockEntity())
                    trial.changes.add(new Change(pos,before,shown));
            }
            trial.recovery=true;
            return trial;
        }
    }
    private final Map<UUID,Trial> trials=new LinkedHashMap<>();
    @Override public NbtCompound writeNbt(NbtCompound n,RegistryWrapper.WrapperLookup lookup){
        var list=new NbtList();for(var trial:trials.values())list.add(trial.save());
        n.put("Trials",list);return n;
    }
    static Projection read(NbtCompound n){
        var data=new Projection();
        var list=n.getList("Trials",NbtElement.COMPOUND_TYPE);
        for(int i=0;i<list.size();i++){
            var trial=Trial.load(list.getCompound(i));data.trials.put(trial.owner,trial);
        }
        return data;
    }
    static Projection of(ServerWorld world){
        return WORLDS.computeIfAbsent(world,w->w.getPersistentStateManager().getOrCreate(TYPE,KEY));
    }
    static void register(){
        ServerTickEvents.END_WORLD_TICK.register(w->of(w).check(w));
        ServerWorldEvents.UNLOAD.register((s,w)->WORLDS.remove(w));
        ServerLifecycleEvents.SERVER_STOPPING.register(server->{
            for(var world:server.getWorlds()){
                var d=of(world);
                for(var t:List.copyOf(d.trials.values()))d.close(world,t,false);
            }
        });
        PlayerBlockBreakEvents.BEFORE.register((w,p,pos,state,be)->!(w instanceof ServerWorld sw && protectedAt(sw,pos)));
    }
    public static boolean protectedAt(ServerWorld world,BlockPos pos){
        Projection data=WORLDS.get(world);
        if(data!=null && !data.trials.isEmpty())
            for(var t:data.trials.values())if(t.contains(pos,RADIUS))return true;
        return false;
    }
    static void use(ServerPlayerEntity p,boolean blood){
        var w=(ServerWorld)p.getWorld();
        var data=of(w);var existing=data.trials.get(p.getUuid());
        if(existing!=null){
            if(existing.fade>=0)return;
            if(p.isSneaking())data.close(w,existing,false);
            else Orders.tell(p,"潜行右键鸿园的镜可放弃挑战");
            return;
        }
        if(!p.isSneaking() && p.isAlive() && !p.isSpectator()){
            p.getItemCooldownManager().set(blood?Hongyuan.BLOOD_MIRROR:Hongyuan.MIRROR,20);
            data.open(w,p,blood);
        }
    }
    static void leave(ServerWorld w,UUID id){
        var data=of(w);var t=data.trials.get(id);
        if(t!=null)data.close(w,t,false);
    }
    static boolean active(Monarch lord){
        var t=of((ServerWorld)lord.getWorld()).trials.get(lord.challenger());
        return t!=null && t.lord.equals(lord.getUuid()) && !t.recovery;
    }
    static void defeated(Monarch lord,DamageSource source){
        var w=(ServerWorld)lord.getWorld();
        if(lord.challenger()!=null){
            var data=of(w);var t=data.trials.get(lord.challenger());
            if(t!=null && t.lord.equals(lord.getUuid()) && !t.recovery && t.fade<0){
                Arena.release(lord);
                t.changes.sort(Comparator.comparingInt(t::order));
                t.fadeSize=t.changes.size();
                t.fade=0;
                data.markDirty();
            }
        }else if(source.getAttacker() instanceof LivingEntity l && Arena.principal(l) instanceof PlayerEntity){
            lord.dropItem(Hongyuan.BLADE);lord.dropItem(Hongyuan.BRIDLE);lord.dropItem(Hongyuan.ROBE);
        }
    }
    private BlockPos site(ServerWorld w,ServerPlayerEntity p,BlockPos home){
        int x=home.getX(),z=home.getZ(),y=home.getY(),limit=Math.min(y+6,w.getTopY()-HEIGHT);
        if(p.hasVehicle() || p.hasPassengers() || !p.canModifyBlocks() || !w.getBlockState(home.down()).isSideSolidFullSquare(w,home.down(),Direction.UP))return null;
        for(var t:trials.values())if(Math.abs(t.floor.getX()-x)<=2*RADIUS+1 && Math.abs(t.floor.getZ()-z)<=2*RADIUS+1)return null;
        if(!w.getWorldBorder().contains(home.add(-RADIUS,0,-RADIUS)) || !w.getWorldBorder().contains(home.add(RADIUS,0,RADIUS)))return null;
        for(int xx=x-RADIUS;xx<=x+RADIUS;xx++)for(int zz=z-RADIUS;zz<=z+RADIUS;zz++){
            var q=new BlockPos(xx,y,zz);
            if(!w.isChunkLoaded(q) || !w.canPlayerModifyAt(p,q))return null;
        }
        // Avoid trapping other players, mobs and vehicles inside the projected floor or walls.
        var box=new Box(x-RADIUS,y,z-RADIUS,x+RADIUS+1,limit+HEIGHT,z+RADIUS+1);
        for(var e:w.getOtherEntities(p,box,e->!e.isSpectator() && !(e instanceof Retainer r && r.belongsTo(p)))){
            if(e instanceof LivingEntity || e.isCollidable())y=Math.max(y,MathHelper.ceil(e.getBoundingBox().maxY));
        }
        var cursor=new BlockPos.Mutable();
        // Every occupied cell lifts the whole plot. At most six lifts on uneven ground.
        while(y<=limit){
            int next=y;
            for(int xx=x-RADIUS;xx<=x+RADIUS;xx++)for(int zz=z-RADIUS;zz<=z+RADIUS;zz++)
                for(int yy=y+HEIGHT-1;yy>=y;yy--)if(!w.getBlockState(cursor.set(xx,yy,zz)).isAir()){
                    next=Math.max(next,yy+1);break;
                }
            if(next==y)return new BlockPos(x,y,z);
            y=next;
        }
        return null;
    }
    boolean open(ServerWorld w,ServerPlayerEntity p){return open(w,p,false);}
    boolean open(ServerWorld w,ServerPlayerEntity p,boolean blood){
        if(trials.containsKey(p.getUuid()))return false;
        var home=p.getBlockPos();var floor=site(w,p,home);
        if(floor==null){Orders.tell(p,"请站在空旷地面，留出 51 × 51 格的空间");return false;}
        var lord=Hongyuan.MONARCH.create(w);
        if(lord==null)return false;
        var trial=new Trial(p.getUuid(),lord.getUuid(),floor,home);
        for(var tile:Template.TILES){
            var pos=floor.add(tile.offset);var before=w.getBlockState(pos);
            if(!before.isAir())return false;
            trial.changes.add(new Change(pos,before,tile.shown));
        }
        trials.put(trial.owner,trial);
        markDirty();
        try{
            // Flush before the first block is written. No original build, fluid or inventory is removed.
            w.getPersistentStateManager().save();
            for(var c:trial.changes)if(!write(w,c.pos,c.shown)){
                close(w,trial,false);return false;
            }
            move(p,floor.up());
            for(var b:Beast.ROSTER){
                var ally=Orders.get(p).find(p,b);
                if(ally!=null)ally.rejoin(p);
            }
            var spawn=floor.up().offset(p.getHorizontalFacing(),8).toBottomCenterPos();
            lord.refreshPositionAndAngles(spawn.x,spawn.y,spawn.z,p.getYaw()+180,0);
            lord.challenge(p,blood);
            if(!w.spawnEntity(lord)){close(w,trial,false);return false;}
            Signal.cue(lord,Signal.Move.ENTRY,lord.getPos().add(0,3,0),lord.getPos());
            Orders.tell(p,"鸿园的君主  ·  潜行右键镜子可放弃");
            return true;
        }catch(RuntimeException ex){
            close(w,trial,false);throw ex;
        }
    }
    private static void move(ServerPlayerEntity p,BlockPos spot){
        p.requestTeleport(spot.getX()+.5,spot.getY(),spot.getZ()+.5);
        p.setVelocity(Vec3d.ZERO);p.fallDistance=0;
    }
    private void check(ServerWorld w){
        if(trials.isEmpty())return;
        for(var t:List.copyOf(trials.values())){
            if(t.fade>=0){dissolve(w,t);continue;}
            var owner=w.getPlayerByUuid(t.owner);var boss=w.getEntity(t.lord);
            if(t.recovery || owner==null || !owner.isAlive() || owner.isSpectator() || !t.contains(owner.getBlockPos(),RADIUS)
                || !(boss instanceof Monarch m) || !m.isAlive() || !t.contains(m.getBlockPos(),RADIUS))close(w,t,false);
        }
    }
    private void dissolve(ServerWorld w,Trial t){
        // Hold for the death animation, then peel the roof and walls downwards.
        int step=++t.fade-20;
        if(step<=0)return;
        if(step>=80){close(w,t,true);return;}
        var player=w.getPlayerByUuid(t.owner);
        if(player==null || !player.isAlive()){close(w,t,true);return;}
        int remaining=t.fadeSize*(80-step)/80;
        int sparks=0;
        while(t.changes.size()>remaining){
            var c=t.changes.get(t.changes.size()-1);
            // Leave the central platform until the challenger is returned home.
            if(t.order(c)<=9)break;
            t.changes.remove(t.changes.size()-1);
            if(w.getBlockState(c.pos)!=c.shown)continue;
            write(w,c.pos,c.before);
            if(sparks++%12==0)w.spawnParticles(net.minecraft.particle.ParticleTypes.END_ROD,
                    c.pos.getX()+.5,c.pos.getY()+.5,c.pos.getZ()+.5,1,.15,.12,.15,.018);
        }
        if(t.contains(player.getBlockPos(),RADIUS) && !player.isSpectator()
                && player.getY()<=t.floor.getY()+1.1 && w.getBlockState(player.getBlockPos().down()).isAir())
            move((ServerPlayerEntity)player,t.floor.up());
        markDirty();
    }
    private void close(ServerWorld w,Trial t,boolean won){
        won|=t.fade>=0;
        if(!trials.remove(t.owner,t))return;
        var boss=w.getEntity(t.lord);
        if(boss instanceof Monarch m){
            Arena.release(m);Orders.get(m).dismiss(m,null);
            if(!won)m.discard();
        }
        for(int i=t.changes.size()-1;i>=0;i--){
            var c=t.changes.get(i);
            if(w.getBlockState(c.pos)==c.shown)write(w,c.pos,c.before);
        }
        markDirty();
        if(w.getPlayerByUuid(t.owner) instanceof ServerPlayerEntity p && p.isAlive() && p.getWorld()==w){
            if(t.contains(p.getBlockPos(),RADIUS) && !p.isSpectator()){
                move(p,t.home);
                for(var b:Beast.ROSTER){
                    var ally=Orders.get(p).find(p,b);
                    if(ally!=null)ally.rejoin(p);
                }
            }
        }
        if(won){
            var p=w.getPlayerByUuid(t.owner);
            Vec3d drop=p!=null && p.isAlive()?p.getPos():new Vec3d(t.home.getX()+.5,t.home.getY(),t.home.getZ()+.5);
            for(var item:List.of(Hongyuan.BLADE,Hongyuan.BRIDLE,Hongyuan.ROBE)){
                    var reward=new ItemEntity(w,drop.x,drop.y+.25,drop.z,new ItemStack(item));
                    reward.setOwner(t.owner);reward.setToDefaultPickupDelay();w.spawnEntity(reward);
            }
        }
    }
    private static boolean write(ServerWorld world,BlockPos pos,BlockState state){
        var data=of(world);data.writing=pos;
        try{return world.setBlockState(pos,state,FLAGS);}finally{data.writing=null;}
    }
    private BlockPos writing;
    public static boolean locked(ServerWorld w,BlockPos pos){
        var d=WORLDS.get(w);
        return d!=null && !pos.equals(d.writing) && protectedAt(w,pos);
    }
}

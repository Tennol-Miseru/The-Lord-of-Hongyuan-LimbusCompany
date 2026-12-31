package dev.hongyuan;

import net.minecraft.entity.*;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.effect.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.*;

import java.util.*;
import static dev.hongyuan.Signal.Move.*;
import static dev.hongyuan.Orders.Skill.*;

public final class Orders {
    public static final int REVIVE_TICKS=2400, RESUMMON_TICKS=30*20;
    enum Skill {
        RESPONSE, PATH, MUSTER;

        String title(boolean solo){
            return switch(this){
                case RESPONSE -> "回应于我！";
                case PATH -> solo?"孑然一身，舍身取园。":"开辟君主之道吧！";
                case MUSTER -> "全体黑兽！回应于我！";
            };
        }
        int cooldown(boolean solo){
            return switch(this){
                case RESPONSE -> 60;
                case PATH -> solo?180:300;
                case MUSTER -> 900;
            };
        }
    }
    private final UUID[] allies=new UUID[Beast.ALL.length];
    // One independent reserve per owner and species, never attached to a tradable item.
    private final EnumMap<Beast,NbtCompound> reserves=new EnumMap<>(Beast.class);
    private final long[] ready=new long[Skill.values().length];
    private final long[] respawnAt=new long[Beast.ALL.length];
    private long revive, nextSwing, nextUse;
    private Skill mode=RESPONSE;
    Beast selected=Beast.ROSTER.get(0);
    private UUID marked;
    private long until;
    private Cast cast;
    private final Sounds.Whiffs whiffs=new Sounds.Whiffs();
    private final CommandVoice voice=new CommandVoice();
    boolean speaking(long time){return voice.speaking(time);}
    private void speak(LivingEntity actor,long now){
        if(actor instanceof Monarch)voice.tick(now,key->Sounds.speak(actor,key,1f));
    }
    private static final class Cast {
        final Skill move;
        final Beast partner;
        final Beast selectedAtStart;
        final boolean solo;
        final long start;
        final Vec3d origin;
        final net.minecraft.world.World world;
        Vec3d point;
        UUID focus;
        final Vec3d axis;
        List<Beast> muster=List.of();
        int turn;
        long nextTurn;
        Cast(LivingEntity user,Skill move,Beast partner,LivingEntity target){
            this.move=move; this.partner=partner; this.solo=move==PATH && partner==null;
            selectedAtStart=move==RESPONSE && user instanceof PlayerEntity p?Regalia.scan(p).selected():null;
            this.start=user.getWorld().getTime(); origin=user.getPos();
            world=user.getWorld();point=target==null?origin:target.getPos();
            if(target!=null)focus=target.getUuid();
            axis=target==null?Arena.forward(user):Arena.toward(origin,target.getPos());
        }
    }
    public static Orders get(LivingEntity e){return ((Bearer)e).hongyuan$orders();}
    void remember(Retainer ally){
        if(owns(ally) && ally.getHealth()>0)reserves.put(ally.kind(),ally.reserveState());
    }
    public void save(LivingEntity actor,NbtCompound parent){
        // Keep a copy for an escort that is still outside the loaded area at login.
        if(actor.getWorld() instanceof ServerWorld){
            for(Beast b:Beast.ROSTER){
                var r=find(actor,b);
                if(r!=null)remember(r);
            }
        }
        save(parent);
    }
    public void save(NbtCompound parent){
        NbtCompound tag=new NbtCompound(); tag.putLong("Revive",revive); tag.putInt("Mode",mode.ordinal());
        tag.putString("Selected",selected.key());
        tag.putLongArray("Ready",ready);
        tag.putLongArray("RetainerReady",respawnAt);
        var saved=new NbtCompound();
        reserves.forEach((b,state)->saved.put(b.key(),state.copy()));
        if(!saved.isEmpty())tag.put("Reserves",saved);
        for(Beast b:Beast.ALL) if(allies[b.ordinal()]!=null)tag.putUuid(b.key(),allies[b.ordinal()]);
        parent.put("Hongyuan",tag);
    }
    public void load(NbtCompound parent){
        NbtCompound tag=parent.getCompound("Hongyuan"); revive=tag.getLong("Revive");
        selected=Beast.ROSTER.stream().filter(b->b.key().equals(tag.getString("Selected"))).findFirst().orElse(Beast.ROSTER.get(0));
        int savedMode=tag.getInt("Mode");
        long[] times=tag.getLongArray("Ready");
        Arrays.fill(ready,0);
        if(times.length==4){
            // Through 1.4.2, solo and duet occupied separate slots. Keep the later deadline.
            mode=switch(savedMode){case 1,2 -> PATH; case 3 -> MUSTER; default -> RESPONSE;};
            ready[RESPONSE.ordinal()]=times[0];
            ready[PATH.ordinal()]=Math.max(times[1],times[2]);
            ready[MUSTER.ordinal()]=times[3];
        }else{
            mode=savedMode>=0 && savedMode<ready.length?Skill.values()[savedMode]:RESPONSE;
            if(times.length==ready.length)System.arraycopy(times,0,ready,0,ready.length);
        }
        // The old third selection now belongs to RESPONSE. Its cooldown is independent.
        if(mode==MUSTER)mode=RESPONSE;
        long[] returns=tag.getLongArray("RetainerReady");
        Arrays.fill(respawnAt,0);
        System.arraycopy(returns,0,respawnAt,0,Math.min(returns.length,respawnAt.length));
        reserves.clear();
        var saved=tag.getCompound("Reserves");
        for(Beast b:Beast.ALL){
            allies[b.ordinal()]=tag.containsUuid(b.key())?tag.getUuid(b.key()):null;
            var state=saved.getCompound(b.key());
            if(state.getFloat("Health")>0)reserves.put(b,state.copy());
        }
    }
    void restrictTrialRoster(){
        boolean kept=false;
        for(int i=0;i<allies.length;i++){
            if(allies[i]==null)continue;
            if(kept)allies[i]=null;
            kept=true;
        }
    }
    void copy(Orders other,boolean alive){
        revive=other.revive;mode=other.mode;selected=other.selected;
        System.arraycopy(other.ready,0,ready,0,ready.length);
        System.arraycopy(other.respawnAt,0,respawnAt,0,respawnAt.length);
        reserves.clear();
        other.reserves.forEach((b,state)->reserves.put(b,state.copy()));
        if(alive)System.arraycopy(other.allies,0,allies,0,allies.length);
    }
    static void tell(LivingEntity e,String message){
        if(e instanceof ServerPlayerEntity p)p.sendMessage(Text.literal(message).formatted(Formatting.GOLD),true);
    }
    private String currentTitle(ServerPlayerEntity p,Regalia.Pins pins){
        return mode.title(mode==PATH && companion(p,pins.selected())==null);
    }
    void describe(ServerPlayerEntity p){
        long t=p.getWorld().getTime(); var pins=Regalia.scan(p);
        p.sendMessage(Text.literal("鸿园  ·  "+currentTitle(p,pins)+" "+seconds(ready[mode.ordinal()]-t)+"   齐召 "+seconds(ready[MUSTER.ordinal()]-t)+"   辔头 "+Integer.bitCount(pins.bits())+"/"+Beast.ROSTER.size()+"   君子不死 "+seconds(revive-t)),false);
        for(Beast b:Beast.ALL){
            Retainer r=find(p,b);
            if(resummonIn(p,b)>0)p.sendMessage(Text.literal(b.title+"   再召唤 "+seconds(resummonIn(p,b))).formatted(b.tint),false);
            else if(r!=null)p.sendMessage(Text.literal(b.title+"   "+(int)Math.ceil(r.getHealth())+" HP   "+b.art+" "+seconds(r.remaining())).formatted(b.tint),false);
            else if(reserves.containsKey(b))
                p.sendMessage(Text.literal(b.title+"   待命   "+(int)Math.ceil(reserves.get(b).getFloat("Health"))+" HP").formatted(b.tint),false);
        }
    }
    static String seconds(long ticks){return ticks<=0?"就绪":((ticks+19)/20)+" 秒";}
    boolean owns(Retainer r){return r.getUuid().equals(allies[r.kind().ordinal()]);}
    long resummonIn(LivingEntity actor,Beast b){
        return Math.max(0,respawnAt[b.ordinal()]-actor.getWorld().getTime());
    }
    boolean blocked(LivingEntity actor,Beast b){
        long left=resummonIn(actor,b);
        if(left<=0)return false;
        if(!Arena.normalTrial(actor))tell(actor,b.title+"　"+seconds(left)+"后可再召唤");
        return true;
    }
    void fallen(LivingEntity actor,Retainer ally){
        // A discarded, replaced, unrelated or already processed entity cannot
        // put its successor on cooldown. Only onDeath calls this method.
        if(!owns(ally) || !ally.belongsTo(actor))return;
        Beast b=ally.kind();
        long now=actor.getWorld().getTime();
        allies[b.ordinal()]=null;
        reserves.remove(b);
        respawnAt[b.ordinal()]=Arena.normalTrial(actor)?Long.MAX_VALUE:now+RESUMMON_TICKS;
        if(actor instanceof PlayerEntity p)Regalia.advance(p,b);
        if(cast==null)return;
        if(cast.move==MUSTER){
            voice.skip(b);
            if(cast.turn>0 && cast.muster.get(cast.turn-1)==b)cast.nextTurn=now;
        }else if(cast.partner==b && cast.move==PATH){
            cancel(actor);
        }else if(cast.partner==b && cast.move==RESPONSE && now-cast.start<plantTick()){
            ready[RESPONSE.ordinal()]=now;
            cancel(actor);
        }
    }
    Retainer find(LivingEntity actor,Beast b){
        if(b==null)return null;
        LivingEntity entity=Arena.resolve(actor,allies[b.ordinal()]);
        return entity instanceof Retainer r && r.belongsTo(actor) && r.kind()==b ? r:null;
    }
    private Retainer companion(LivingEntity actor,Beast preferred){
        var r=find(actor,preferred);
        if(r!=null && r.squaredDistanceTo(actor)<32*32)return r;
        for(Beast b:Beast.ALL) {
            r=find(actor,b);
            if(r!=null && r.squaredDistanceTo(actor)<32*32)return r;
        }
        return null;
    }

    /** A hotkey recall must not interrupt an unrelated blade combo or solo time stop. */
    void recall(LivingEntity actor){
        boolean commanding=cast!=null && !cast.solo;
        if(!commanding && Arrays.stream(allies).allMatch(Objects::isNull))return;
        if(commanding)cancel(actor);
        voice.stop();
        retire(actor,null);
    }
    void dismiss(LivingEntity actor,Beast keep){
        if(keep==null){cancel(actor);voice.stop();}
        retire(actor,keep);
    }
    private void retire(LivingEntity actor,Beast keep){
        retireFrom(actor,(ServerWorld)actor.getWorld(),keep);
    }
    void retireFrom(LivingEntity actor,ServerWorld world,Beast keep){
        retireExcept(actor,world,keep==null?List.of():List.of(keep));
    }
    private void retireExcept(LivingEntity actor,ServerWorld world,List<Beast> keep){
        for(Beast b:Beast.ALL)if(!keep.contains(b)){
            UUID id=allies[b.ordinal()];
            if(id==null)continue;
            var r=world.getEntity(id) instanceof Retainer ally && ally.isAlive() &&
                    ally.belongsTo(actor) && ally.kind()==b?ally:null;
            if(r!=null)remember(r);
            allies[b.ordinal()]=null;
            if(r!=null)r.retreat();
        }
    }
    Retainer summon(LivingEntity actor,Beast b,boolean many){
        if(b==null || !b.available() || resummonIn(actor,b)>0)return null;
        if(Arena.normalTrial(actor))many=false;
        var old=find(actor,b);
        if(old!=null){
            if(!many)dismiss(actor,b);
            if(old.squaredDistanceTo(actor)>12*12)old.rejoin(actor);
            return old;
        }
        var world=(ServerWorld)actor.getWorld();
        var r=Hongyuan.RETAINER.create(world);
        if(r==null)return null;
        r.bind(actor,b);
        r.restoreState(reserves.get(b));
        Vec3d p=r.formation(actor);
        Vec3d feet=Arena.ground(r,p);
        if(feet==null)feet=actor.getPos();
        r.refreshPositionAndAngles(feet.x,feet.y,feet.z,actor.getYaw(),0);
        // Commit only after spawn succeeds. A blocked slot must not cost the old ally.
        if(!world.isSpaceEmpty(r,r.getBoundingBox()) || !world.spawnEntity(r))return null;
        if(!many)dismiss(actor,b);
        allies[b.ordinal()]=r.getUuid();
        remember(r);
        r.enter(!many);
        return r;
    }
    private void mark(LivingEntity actor,LivingEntity target){
        if(target!=null){marked=target.getUuid();until=actor.getWorld().getTime()+140;}
    }
    boolean commanded(LivingEntity actor,LivingEntity target){
        UUID id=target.getUuid();
        return (cast!=null && id.equals(cast.focus)) ||
                (id.equals(marked) && actor.getWorld().getTime()<=until);
    }
    LivingEntity focus(LivingEntity actor){
        if(actor instanceof Monarch lord){
            var threat=lord.pursuit();
            if(threat!=null)return threat;
        }
        if(actor.getWorld().getTime()>until)return null;
        var t=Arena.resolve(actor,marked);
        return Arena.enemy(actor,t) && actor.squaredDistanceTo(t)<26*26?t:null;
    }

    private Signal.Move strike,previous;
    private boolean buffered;
    private long swingStart,holdUntil,resetAt;
    // A held button is not a series of clicks. Only commit the next attack
    // at the boundary, so button-up can still stop it during follow-through.
    void holdAttack(PlayerEntity actor,boolean down){
        if(!down || cast!=null || actor.isUsingItem() || !actor.getMainHandStack().isOf(Hongyuan.BLADE)){
            holdUntil=0;return;
        }
        long now=actor.getWorld().getTime();
        holdUntil=now+12;
        if(strike==null)swing(actor);
    }
    private void endChain(){
        strike=previous=null;
        buffered=false;holdUntil=0;
    }
    private Signal.Move nextCut(LivingEntity actor,long now){
        // Only a fresh player attack gets the three short forward cuts.
        // The original heavy combo can loop without a second draw from idle.
        if(previous==null || now>=resetAt)return actor instanceof PlayerEntity?FRONT_A:CUT_A;
        return switch(previous){
            case FRONT_A->FRONT_B;
            case FRONT_B->FRONT_C;
            case CUT_A->CUT_B;
            case CUT_B->CUT_C;
            default->CUT_A;
        };
    }
    public void swing(LivingEntity actor){
        long now=actor.getWorld().getTime();
        if(cast!=null || !actor.isAlive() || actor.isSpectator() || actor.isUsingItem()
            || !actor.getMainHandStack().isOf(Hongyuan.BLADE))return;
        if(strike!=null){
            if(actor instanceof PlayerEntity && now-swingStart>=Math.min(4,Score.duration(strike)/2))buffered=true;
            return;
        }
        if(now<nextSwing)return;
        strike=nextCut(actor,now);
        previous=strike;
        var timeline=Score.find(strike);
        swingStart=now;nextSwing=now+timeline.length();
        // The client has 3/10 of a stroke of hold and 8/10 to settle.
        resetAt=nextSwing+(11*timeline.length()+9)/10;
        actor.swingHand(net.minecraft.util.Hand.MAIN_HAND,true);
        Signal.cue(actor,strike);
        for(var beat:timeline.beats())if(beat.instant()){
            resolveSwing(actor,beat);
        }
    }
    private void tickSwing(LivingEntity actor,long now){
        if(!actor.getMainHandStack().isOf(Hongyuan.BLADE) || actor.isUsingItem()){
            endChain();return;
        }
        if(strike==null){
            if(holdUntil>now && now>=nextSwing)swing(actor);
            return;
        }
        for(var beat:Score.find(strike).beats()){
            // The opening attack already dealt damage in the input callback.
            if(beat.instant())continue;
            if(now-swingStart==beat.t())resolveSwing(actor,beat);
        }
        if(now>=nextSwing){
            strike=null;
            if(buffered || holdUntil>now){buffered=false;swing(actor);}
        }
    }
    private void resolveSwing(LivingEntity actor,Score.Beat beat){
        boolean heavy=strike==CUT_C;
        double range=heavy?4.8:4.25;
        double cone=heavy?-.16:strike.plain()?.60:.28;
        Vec3d forward=Arena.forward(actor),eye=actor.getEyePos();
        Vec3d end=eye.add(actor.getRotationVec(1).multiply(range));
        LivingEntity lead=null;
        boolean hit=false;
        for(LivingEntity target:Arena.bladeTargets(actor,actor.getPos().add(0,1,0),range)){
            if(!actor.canSee(target))continue;
            boolean aimed=target.getBoundingBox().expand(.18).raycast(eye,end).isPresent();
            if(!aimed && Arena.toward(actor.getPos(),target.getPos()).dotProduct(forward)<cone)continue;
            if(Arena.hit(actor,target,beat.power())){
                hit=true;
                if((lead==null || aimed) && Arena.enemy(actor,target))lead=target;
                Signal.cue(actor,HIT,target.getPos(),target.getPos());
                if(heavy)target.takeKnockback(.82,actor.getX()-target.getX(),actor.getZ()-target.getZ());
            }
        }
        if(beat.effect()!=null)Signal.cue(actor,beat.effect(),actor.getPos(),actor.getPos().add(forward.multiply(2.15)));
        // Resolve the whole arc before selecting one sound, even for a crowd.
        if(hit)Sounds.play(actor,beat.sound(),1f);
        else Sounds.play(actor,whiffs.next(actor.getRandom()),.94f);
        mark(actor,lead);
    }
    void switchSkill(ServerPlayerEntity player){
        mode=mode==RESPONSE?PATH:RESPONSE;
        tell(player,currentTitle(player,Regalia.scan(player)));
    }
    public void use(ServerPlayerEntity player){
        use(player,player.isSneaking());
    }
    void use(ServerPlayerEntity player,boolean sneaking){
        long t=player.getWorld().getTime();
        if(t<nextUse || !player.isAlive())return;
        nextUse=t+5;
        Skill action=mode==RESPONSE && sneaking?MUSTER:mode;
        Beast choice=null;
        if(action!=MUSTER){
            var pins=Regalia.scan(player);
            choice=action==RESPONSE?Regalia.callChoice(player,pins):pins.selected();
            if(action==RESPONSE && choice==null){tell(player,"请先携带一枚辔头");return;}
        }
        begin(player,action,choice,Arena.aim(player,15,action!=PATH));
    }

    boolean begin(LivingEntity actor,Skill action,Beast selected,LivingEntity target){
        long t=actor.getWorld().getTime();
        if(cast!=null)return false;
        // Pick the form at the actual use, even if the formation changed after switching.
        Retainer partner=action==PATH?companion(actor,selected):null;
        boolean solo=action==PATH && partner==null;
        long left=ready[action.ordinal()]-t;
        if(left>0){tell(actor,action.title(solo)+"  "+seconds(left));return false;}
        if(action==RESPONSE && (selected==null || !selected.available() || blocked(actor,selected)))return false;
        if(action==MUSTER && Arena.normalTrial(actor))return false;
        if(action==PATH && target==null){tell(actor,"请瞄准 15 格内的目标");return false;}
        List<Beast> muster=List.of();
        if(action==MUSTER){
            // Snapshot carried species once. A duplicate bridle cannot add another fighter.
            var pins=actor instanceof PlayerEntity p?Regalia.scan(p):null;
            if(pins!=null && pins.bits()==0){tell(actor,"请先携带一枚辔头");return false;}
            var called=new ArrayList<Beast>();
            long minimum=Long.MAX_VALUE;
            for(Beast b:Beast.ROSTER){
                if(pins!=null && !pins.has(b))continue;
                minimum=Math.min(minimum,resummonIn(actor,b));
                if(summon(actor,b,true)!=null)called.add(b);
            }
            if(called.isEmpty()){
                tell(actor,minimum>0 && minimum<Long.MAX_VALUE?"黑兽待命中　"+seconds(minimum)+"后可再召唤":"黑兽没有落脚处");
                return false;
            }
            muster=List.copyOf(called);
            // Only retire an unrepresented escort once a replacement actually exists.
            if(pins!=null)retireExcept(actor,(ServerWorld)actor.getWorld(),muster);
        }
        endChain();
        ready[action.ordinal()]=t+action.cooldown(solo);
        Beast participant=action==RESPONSE?selected:partner==null?null:partner.kind();
        cast=new Cast(actor,action,participant,target);
        mark(actor,target);
        if(action==RESPONSE || action==MUSTER){
            Signal.cue(actor,CALL);
            if(action==MUSTER){
                cast.muster=muster;
                cast.nextTurn=t+plantTick();
                long at=cast.nextTurn,end=at+muster.stream().mapToInt(Beast::artDuration).sum();
                for(Beast b:muster){
                    find(actor,b).reserve(at,end);
                    at+=b.artDuration();
                }
            }
            if(actor instanceof Monarch){
                voice.begin(t,action==MUSTER?muster:List.of(selected),action==MUSTER);
                speak(actor,t);
            }
        }else if(cast.solo){
            startDance(actor,cast,target);
        }else{
            partner.ultimate(target,true);
            Signal.duet(actor,partner,target);
        }
        return true;
    }
    public static int plantTick(){return Score.find(CALL).when(RING);}
    private void startDance(LivingEntity actor,Cast c,LivingEntity target){
        if(target!=null)c.point=target.getPos();
        var main=c.solo?LONE:GARDEN;
        Arena.stop(actor,c.point,Score.duration(main));
        Signal.cue(actor,main,actor.getPos(),c.point,Score.duration(main));
    }
    private void slam(LivingEntity actor,int power){
        Vec3d impact=actor.getPos().add(Arena.forward(actor).multiply(.78));
        Signal.cue(actor,RING,impact,impact);
        for(var l:Arena.around(actor,actor.getPos(),4.8))if(actor.canSee(l)){
            Arena.hit(actor,l,power);
            l.takeKnockback(.48,actor.getX()-l.getX(),actor.getZ()-l.getZ());
        }
    }
    private void cancel(LivingEntity actor){
        if(cast!=null){
            if(cast.move==MUSTER || cast.move==RESPONSE)voice.stop();
            if(cast.move==MUSTER)for(Beast b:cast.muster){
                Retainer ally=find(actor,b);
                if(ally!=null)ally.releaseOrder();
            }
            Arena.release(actor);Signal.cue(actor,RESUME);cast=null;
        }
    }
    private void advance(LivingEntity actor,long now){
        Cast c=cast;
        int frame=(int)(now-c.start);
        if(actor.getWorld()!=c.world || frame<0 || !actor.getMainHandStack().isOf(Hongyuan.BLADE)){
            cancel(actor);return;
        }
        LivingEntity target=Arena.resolve(actor,c.focus);
        if(target!=null && (!Arena.enemy(actor,target)||actor.squaredDistanceTo(target)>24*24))target=null;
        if(c.move==RESPONSE || c.move==MUSTER){
            for(var beat:Score.find(CALL).beats())if(frame==beat.t()){
                Sounds.play(actor,beat.sound(),beat.effect()==RING?1.18f:.82f);
                if(beat.effect()==RING)slam(actor,beat.power());
                else if(beat.effect()!=null)Signal.cue(actor,beat.effect(),actor.getPos(),actor.getPos(),10);
            }
            if(c.move==RESPONSE){
                if(frame==plantTick()){
                    if(actor instanceof PlayerEntity p && !Regalia.scan(p).has(c.partner)){
                        ready[RESPONSE.ordinal()]=now;
                        cancel(actor);
                        return;
                    }
                    Retainer r=summon(actor,c.partner,false);
                    if(r!=null){
                        // This command still forces the entrance art. It does not
                        // refresh the creature's health, guard or status effects.
                        r.ultimate(target,true);
                        if(actor instanceof PlayerEntity player)Regalia.afterCall(player,c.partner,c.selectedAtStart);
                    }else {
                        voice.stop();ready[RESPONSE.ordinal()]=now;
                        if(!blocked(actor,c.partner))tell(actor,"黑兽没有落脚处");
                    }
                }
                if(frame>=Score.duration(CALL))cast=null;
            }else if(now>=c.nextTurn){
                // Skip a fallen member instead of waiting through a missing animation.
                while(c.turn<c.muster.size()){
                    Beast b=c.muster.get(c.turn++);
                    Retainer r=find(actor,b);
                    if(r==null)continue;
                    r.ultimate(target!=null && target.isAlive()?target:Arena.nearest(actor,actor.getPos(),19),true);
                    c.nextTurn=now+b.artDuration();
                    return;
                }
                for(Beast b:c.muster){
                    Retainer r=find(actor,b);
                    if(r!=null)r.releaseOrder();
                }
                cast=null;
            }
            return;
        }
        if(!c.solo){
            frame-=c.partner.artDuration();
            if(frame<0){if(target!=null)c.point=target.getPos();return;}
            if(frame==0){
                var ally=find(actor,c.partner);
                if(ally==null || actor.squaredDistanceTo(c.point)>18*18){cancel(actor);return;}
                startDance(actor,c,target);
                ally.joinDance(target,c.point,Score.duration(GARDEN));
            }
        }
        // Keep the original impact point even if an early blow kills the marked target.
        if(actor.squaredDistanceTo(c.point)>18*18){cancel(actor);return;}
        var clip=Score.find(c.solo?LONE:GARDEN);
        for(var beat:clip.beats())if(frame==beat.t())danceBeat(actor,c,beat);
        if(frame>=clip.length())cast=null;
    }

    private void danceBeat(LivingEntity actor,Cast c,Score.Beat b){
        Vec3d point=c.point, start=actor.getPos();
        boolean finalCut=b.effect()==FINISH;
        if(b.lane()!=0){
            Vec3d destination=point.add(c.axis.multiply(b.lane()));
            // Keep both feet on a valid floor. The leap is confined to the visual skeleton.
            if(!Arena.blink(actor,destination,true)){
                Vec3d closer=point.add(c.axis.multiply(b.lane()*.63));
                Arena.blink(actor,closer,true);
            }
            if(!(actor instanceof PlayerEntity))Arena.face(actor,point);
            if(start.squaredDistanceTo(actor.getPos())>.35)
                Signal.cue(actor,DASH,start,actor.getPos(),3);
        }
        if(b.sound()!=null)Sounds.play(actor,b.sound(),finalCut?1.13f:b.power()>0?.91f:.76f);
        if(b.effect()!=null){
            boolean spin=b.effect()==TWIRL;
            Signal.cue(actor,b.effect(),actor.getPos(),spin?actor.getPos():point,spin?6:0);
        }
        if(b.power()==0 || actor.squaredDistanceTo(point)>5*5)return;
        for(var l:Arena.around(actor,point,finalCut?4.4:2.8)){
            if(actor.canSee(l) && Arena.hit(actor,l,b.power())){
                Signal.cue(actor,HIT,l.getPos(),l.getPos());
                if(finalCut)l.takeKnockback(1.35,actor.getX()-l.getX(),actor.getZ()-l.getZ());
            }
        }
    }
    boolean busy(){return cast!=null;}
    void tick(LivingEntity actor){
        long t=actor.getWorld().getTime();
        if(actor.isSpectator()){cancel(actor);voice.stop();endChain();return;}
        // A companion at the edge of the simulation distance may still be loaded but not ticking.
        // Check idle escorts from the owner's side as well without loading distant chunks.
        if((t&3)==0)for(Beast kind:Beast.ROSTER){
            if(allies[kind.ordinal()]==null)continue;
            var r=find(actor,kind);
            if(r!=null && r.squaredDistanceTo(actor)>16*16 && r.getTarget()==null && !r.performingArt())
                r.rejoin(actor);
        }
        tickSwing(actor,t);
        if(cast!=null)advance(actor,t);
        // The animation lasts 27 ticks. The remaining two lines outlive the weapon animation.
        speak(actor,t);
    }
    int health(LivingEntity actor,Beast b){
        if(resummonIn(actor,b)>0)return 0;
        var ally=find(actor,b);
        var stored=reserves.get(b);
        return (int)Math.ceil(ally!=null?ally.getHealth():stored==null?Beast.MAX_HEALTH:stored.getFloat("Health"));
    }
    static boolean allowDamage(LivingEntity victim,DamageSource source,float amount){
        if(victim instanceof Monarch m && m.resurgent())return false;
        // Share the attack before a hare can intercept it. Never redirect to the
        // summoner, another member of the same court, or a spectator's pet.
        if(amount>0 && victim.isAlive() && Arena.principal(victim) instanceof Monarch lord
                && source.getAttacker() instanceof LivingEntity aggressor && aggressor!=victim){
            var leader=Arena.principal(aggressor);
            if(leader==null || leader==lord || lord.isTeammate(leader))return false;
            if(leader instanceof net.minecraft.entity.mob.MobEntity
                    && !(leader instanceof net.minecraft.entity.passive.TameableEntity pet && pet.isTamed()))
                lord.retaliate(aggressor);
            else if(leader instanceof PlayerEntity && (lord.challenger()==null || Arena.opponents(lord,aggressor)))
                lord.retaliate(aggressor);
        }
        if(source.getAttacker() instanceof LivingEntity attacker && (Arena.duelist(victim) || Arena.duelist(attacker))
                && !Arena.opponents(victim,attacker))return false;
        if(!(victim instanceof Bearer) || source.getAttacker()==null || amount<=0 || victim.isDead())return true;
        if(source.getAttacker() instanceof Retainer r && r.belongsTo(victim))return false;
        Orders o=get(victim);
        Retainer hare=o.find(victim,Beast.HARE);
        if(hare!=null && hare.guard(victim,source,amount))return false;
        return true;
    }
    static boolean allowDeath(LivingEntity victim,DamageSource source,float amount){
        if(victim instanceof Monarch lord){
            if(!lord.consumeRevival())return true;
            lord.timeUntilRegen=lord.resurgent()?20:0;
        }else if(victim instanceof PlayerEntity p && Regalia.hasBlade(p)){
            Orders o=get(p);
            long t=p.getWorld().getTime();
            if(t<o.revive)return true;
            o.revive=t+REVIVE_TICKS;
        }else return true;
        victim.setHealth(victim.getMaxHealth());victim.extinguish();victim.fallDistance=0;
        if(victim instanceof PlayerEntity)
            victim.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE,50,4,false,true,true));
        Signal.cue(victim,REVIVE);
        return false;
    }
}

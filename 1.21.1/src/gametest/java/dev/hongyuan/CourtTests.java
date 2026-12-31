package dev.hongyuan;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.*;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.potion.Potions;
import net.minecraft.recipe.RecipeType;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.component.type.PotionContentsComponent;
import net.minecraft.recipe.input.CraftingRecipeInput;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.test.*;
import net.minecraft.util.math.*;
import net.minecraft.world.GameMode;
import static dev.hongyuan.Orders.Skill.*;

public class CourtTests implements FabricGameTest {
    private static boolean mirrorFrom(TestContext c,int width,int top,int bottom,ItemStack bottle,boolean extra) {
        var slots=DefaultedList.ofSize(width*width,ItemStack.EMPTY);
        slots.set(top,new ItemStack(Items.AMETHYST_SHARD));
        slots.set(bottom,bottle);
        if(extra) slots.set(slots.size()-1,new ItemStack(Items.GOLD_INGOT));
        var input=CraftingRecipeInput.create(width,width,slots);
        var world=c.getWorld();
        return world.getRecipeManager().getFirstMatch(RecipeType.CRAFTING,input,world)
            .map(match->match.value().craft(input,world.getRegistryManager()))
            .filter(stack->stack.isOf(Hongyuan.MIRROR)&&stack.getCount()==1).isPresent();
    }

    @GameTest(templateName=EMPTY_STRUCTURE,batchId="mirror-water")
    public void waterBottleMirror(TestContext c){
        var water=PotionContentsComponent.createStack(Items.POTION,Potions.WATER);
        // All two positions in the player grid and six in a crafting table.
        for(int width=2;width<=3;width++) for(int i=0;i<width*(width-1);i++){
            c.assertTrue(mirrorFrom(c,width,i,i+width,water,false),"Missing mirror at "+width+"x"+width+" slot "+i);
        }
        c.assertTrue(!mirrorFrom(c,2,2,0,water,false),"Upside-down recipe");
        c.assertTrue(!mirrorFrom(c,2,0,1,water,false),"Horizontal recipe");
        c.assertTrue(!mirrorFrom(c,2,0,3,water,false),"Diagonal recipe");
        c.assertTrue(!mirrorFrom(c,3,1,7,water,false),"Gap between ingredients");
        c.assertTrue(!mirrorFrom(c,3,1,4,water,true),"Unexpected third ingredient");
        for(var invalid:new ItemStack[]{ItemStack.EMPTY,new ItemStack(Items.GLASS_BOTTLE),new ItemStack(Items.POTION),
                PotionContentsComponent.createStack(Items.POTION,Potions.HEALING),PotionContentsComponent.createStack(Items.POTION,Potions.AWKWARD),PotionContentsComponent.createStack(Items.SPLASH_POTION,Potions.WATER),PotionContentsComponent.createStack(Items.LINGERING_POTION,Potions.WATER)}){
            c.assertTrue(!mirrorFrom(c,2,0,2,invalid,false),"Accepted invalid bottle: "+invalid);
        }
        c.complete();
    }

    private static void floor(TestContext c){
        for(int i=0;i<8;i++)for(int j=0;j<8;j++)c.setBlockState(i,0,j,Blocks.STONE);
    }
    private static Monarch leader(TestContext c){
        floor(c);
        var l=c.spawnEntity(Hongyuan.MONARCH,3,1,3); l.setAiDisabled(true);l.setYaw(0);return l;
    }
    private static HuskEntity dummy(TestContext c){
        var e=c.spawnEntity(EntityType.HUSK,3,1,6);
        e.setAiDisabled(true);
        e.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH).setBaseValue(700);
        e.getAttributeInstance(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE).setBaseValue(1);
        e.setHealth(700);return e;
    }
    private static void run(TestContext c,LivingEntity m,int frames){
        for(int t=1;t<=frames;t++)c.runAtTick(t,()->Orders.get(m).tick(m));
    }

    @GameTest(templateName=EMPTY_STRUCTURE,batchId="rotate-call",tickLimit=165)
    public void rotateCall(TestContext c){
        floor(c);
        var p=c.createMockCreativeServerPlayerInWorld();
        var pos=c.getAbsolutePos(new BlockPos(3,1,3)).toBottomCenterPos();
        p.refreshPositionAndAngles(pos.x,pos.y,pos.z,0,0);
        p.equipStack(EquipmentSlot.MAINHAND,new ItemStack(Hongyuan.BLADE));
        var o=Orders.get(p);var inv=p.getInventory();
        inv.setStack(12,new ItemStack(Hongyuan.PINS[Beast.HARE.ordinal()]));
        inv.setStack(13,new ItemStack(Hongyuan.PINS[Beast.HARE.ordinal()]));
        inv.setStack(9,new ItemStack(Hongyuan.PINS[Beast.RAM.ordinal()]));
        Regalia.activate(p,inv.getStack(12));
        run(c,p,152);
        o.use(p);
        c.runAtTick(8,()->c.assertTrue(Regalia.scan(p).selected()==Beast.HARE,"advanced on wind-up"));
        c.runAtTick(19,()->{
            var r=o.find(p,Beast.HARE);
            c.assertTrue(r!=null && r.performingArt() && Regalia.scan(p).selected()==Beast.RAM,
                    "first call or skipped missing pins");
            var noGlint=new Regalia.Pins(Regalia.scan(p).bits(),null);
            c.assertTrue(Regalia.callChoice(p,noGlint)==Beast.RAM,"lost selection repeated the active hare");
            var single=new Regalia.Pins(1<<Beast.HARE.ordinal(),Beast.HARE);
            c.assertTrue(Regalia.callChoice(p,single)==Beast.HARE,"only available fighter should answer again");
            r.setHealth(73);
            r.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(StatusEffects.WEAKNESS,400,1));
        });
        c.runAtTick(62,()->o.use(p));
        c.runAtTick(81,()->{
            var r=o.find(p,Beast.RAM);
            c.assertTrue(o.find(p,Beast.HARE)==null && r!=null && r.performingArt(),"did not rotate to ram");
            c.assertTrue(Regalia.scan(p).selected()==Beast.HARE,"did not wrap to hare");
        });
        c.runAtTick(124,()->o.use(p));
        c.runAtTick(143,()->{
            var r=o.find(p,Beast.HARE);
            c.assertTrue(o.find(p,Beast.RAM)==null && r!=null && r.getHealth()==73,"swapping restored HP");
            c.assertTrue(r.performingArt() && r.remaining()>288,"return did not force the entry art");
            var weak=r.getStatusEffect(StatusEffects.WEAKNESS);
            c.assertTrue(weak!=null && weak.getAmplifier()==1 && weak.getDuration()<355 && weak.getDuration()>310,
                    "weakness refreshed or lost");
            o.recall(p);c.complete();
        });
    }
    @GameTest(templateName=EMPTY_STRUCTURE)
    public void reserveRoundTrip(TestContext c){
        var m=leader(c);var o=Orders.get(m);var b=Beast.HARE;
        var r=o.summon(m,b,false);
        c.assertTrue(r.guard(m,m.getDamageSources().generic(),2),"guard failed");
        r.setHealth(54.5f);r.setFireTicks(47);r.setFrozenTicks(8);r.setAir(115);
        r.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(StatusEffects.ABSORPTION,420,1));
        r.setAbsorptionAmount(2.5f);
        r.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(StatusEffects.POISON,95,2));
        o.recall(m);
        var tag=new NbtCompound();o.save(tag);
        var loaded=new Orders();loaded.load(tag);o.copy(loaded,false);
        var next=o.summon(m,b,false);
        c.assertTrue(next!=null && next!=r && next.getHealth()==54.5f && next.getAbsorptionAmount()==2.5f,
                "health or absorption changed");
        c.assertTrue(next.getFireTicks()==47 && next.getFrozenTicks()==8 && next.getAir()==115,"physical status refreshed");
        c.assertTrue(next.getStatusEffect(StatusEffects.POISON).getDuration()==95 && next.getStatusEffect(StatusEffects.POISON).getAmplifier()==2,
                "poison lost");
        c.assertFalse(next.guard(m,m.getDamageSources().generic(),1),"refreshed guard");
        c.assertTrue(next.remaining()==300 && next.belongsTo(m),"ownership or timer stale");
        o.recall(m);c.complete();
    }
    @GameTest(templateName=EMPTY_STRUCTURE,batchId="call-cancel",tickLimit=100)
    public void callSelectionAndCancel(TestContext c){
        floor(c);
        var p=c.createMockCreativeServerPlayerInWorld();var o=Orders.get(p);
        var pos=c.getAbsolutePos(new BlockPos(3,1,3)).toBottomCenterPos();
        p.refreshPositionAndAngles(pos.x,pos.y,pos.z,0,0);
        p.equipStack(EquipmentSlot.MAINHAND,new ItemStack(Hongyuan.BLADE));
        var inv=p.getInventory();
        inv.setStack(14,new ItemStack(Hongyuan.PINS[Beast.HARE.ordinal()]));
        inv.setStack(15,new ItemStack(Hongyuan.PINS[Beast.HORSE.ordinal()]));
        inv.setStack(16,new ItemStack(Hongyuan.PINS[Beast.SERPENT.ordinal()]));
        Regalia.activate(p,inv.getStack(15));
        var first=o.summon(p,Beast.HARE,false);first.setHealth(110);
        o.use(p);run(c,p,90);
        c.runAtTick(4,()->p.equipStack(EquipmentSlot.MAINHAND,ItemStack.EMPTY));
        c.runAtTick(21,()->{
            c.assertTrue(!o.busy() && o.find(p,Beast.HARE)==first && Regalia.scan(p).selected()==Beast.HORSE,
                    "cancel advanced bridle or retired hare");
            p.equipStack(EquipmentSlot.MAINHAND,new ItemStack(Hongyuan.BLADE));
        });
        c.runAtTick(62,()->o.use(p));
        c.runAtTick(67,()->Regalia.activate(p,inv.getStack(14)));
        c.runAtTick(83,()->{
            c.assertTrue(o.find(p,Beast.HORSE)!=null && Regalia.scan(p).selected()==Beast.HARE,
                    "manual bridle choice during casting overwritten");
            o.recall(p);c.complete();
        });
    }
    @GameTest(templateName=EMPTY_STRUCTURE)
    public void musterKeepsReserves(TestContext c){
        var m=leader(c);var o=Orders.get(m);
        for(var b:Beast.ROSTER){
            var r=o.summon(m,b,false);
            r.setHealth(25+b.ordinal()*32);
        }
        var tag=new NbtCompound();o.save(m,tag);
        o.find(m,Beast.RAM).discard();
        o.load(tag);
        c.assertTrue(o.begin(m,MUSTER,null,null),"muster failed");
        for(var b:Beast.ROSTER){
            var r=o.find(m,b);
            c.assertTrue(r!=null && r.getHealth()==25+b.ordinal()*32,"fresh or shared HP in muster "+b);
        }
        o.recall(m);
        for(var b:Beast.ROSTER){
            var r=o.summon(m,b,false);
            c.assertTrue(r.getHealth()==25+b.ordinal()*32,"recall reset "+b);
        }
        o.recall(m);c.complete();
    }

    @GameTest(templateName=EMPTY_STRUCTURE)
    public void fourMisses(TestContext c){
        var draws=new Sounds.Whiffs();
        var rng=net.minecraft.util.math.random.Random.create(42L);
        String previous="";
        for(int cycle=0;cycle<16;cycle++){
            var names=new java.util.HashSet<String>();
            for(int i=0;i<4;i++){
                String next=draws.next(rng);
                c.assertFalse(next.equals(previous),"repeated miss across groups");
                previous=next;names.add(next);
            }
            c.assertTrue(names.equals(java.util.Set.of("air","air_1","air_2","air_45")),"missing MP3 variant");
        }
        c.complete();
    }
    @GameTest(templateName=EMPTY_STRUCTURE)
    public void oldRetainerHealth(TestContext c){
        var m=leader(c);
        for(var b:Beast.ROSTER){
            var a=Hongyuan.RETAINER.create(c.getWorld());a.bind(m,b);
            c.assertTrue(a.getHealth()==250 && a.getMaxHealth()==250,"wrong initial HP for "+b);
            int old=new int[]{36,56,44,46,48}[b.ordinal()];
            a.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH).setBaseValue(old);
            a.setHealth(old*.5f);
            NbtCompound tag=new NbtCompound();a.writeCustomDataToNbt(tag);
            var upgraded=Hongyuan.RETAINER.create(c.getWorld());upgraded.readCustomDataFromNbt(tag);
            c.assertTrue(upgraded.kind()==b && upgraded.getHealth()==125 && upgraded.getMaxHealth()==250,
                "lost wounded fraction on load "+b+" / "+upgraded.getHealth());
            upgraded.setHealth(91);upgraded.writeCustomDataToNbt(tag);
            a.readCustomDataFromNbt(tag);
            c.assertTrue(a.getHealth()==91,"reloading healed ally");
        }
        c.complete();
    }
    @GameTest(templateName=EMPTY_STRUCTURE,tickLimit=610)
    public void deathTimer(TestContext c){
        var m=leader(c);var o=Orders.get(m);var b=Beast.HARE;
        var r=o.summon(m,b,false);
        c.runAtTick(1,()->{
            r.damage(r.getDamageSources().generic(),2000);
            c.assertTrue(!r.isAlive() && !o.owns(r) && o.resummonIn(m,b)==600,"no 30 second cooldown");
            c.assertTrue(o.summon(m,b,false)==null && !o.begin(m,RESPONSE,b,null),"bypassed death with call");
            var copy=new Orders();var saved=new NbtCompound();o.save(saved);copy.load(saved);
            var respawn=new Orders();respawn.copy(copy,false);
            c.assertTrue(respawn.resummonIn(m,b)==600,"cooldown lost at save/respawn");
            c.assertTrue(o.resummonIn(m,Beast.RAM)==0 && new Orders().resummonIn(m,b)==0,"cooldown shared");
            var other=o.summon(m,Beast.HORSE,false);
            c.assertTrue(other!=null && o.summon(m,b,false)==null && o.find(m,Beast.HORSE)==other,
                    "failed summon dismissed active ally");
            o.recall(m);
            c.assertTrue(o.resummonIn(m,Beast.HORSE)==0,"recall started cooldown");
        });
        c.runAtTick(600,()->c.assertTrue(o.resummonIn(m,b)==1 && o.summon(m,b,true)==null,"early summon"));
        c.runAtTick(601,()->{
            c.assertTrue(o.resummonIn(m,b)==0 && o.summon(m,b,false).getHealth()==250,"late or injured return");
            o.recall(m);c.complete();
        });
    }
    @GameTest(templateName=EMPTY_STRUCTURE,batchId="pin-advance")
    public void advanceAfterDeath(TestContext c){
        floor(c);
        var p=c.createMockCreativeServerPlayerInWorld();
        var pos=c.getAbsolutePos(new BlockPos(3,1,3)).toBottomCenterPos();
        p.refreshPositionAndAngles(pos.x,pos.y,pos.z,0,0);
        var inv=p.getInventory();var o=Orders.get(p);
        for(var b:java.util.List.of(Beast.HARE,Beast.SERPENT,Beast.ROOSTER,Beast.RAM)){
            inv.setStack(10-b.ordinal(),new ItemStack(Hongyuan.PINS[b.ordinal()]));
            c.assertTrue(o.summon(p,b,true)!=null,"no "+b);
        }
        Regalia.activate(p,inv.getStack(6)); // ram
        for(var b:new Beast[]{Beast.SERPENT,Beast.RAM,Beast.HARE,Beast.ROOSTER}){
            var r=o.find(p,b);r.damage(r.getDamageSources().generic(),2000);
            c.assertTrue(o.resummonIn(p,b)==600,"death did not notify player");
            var expected=b==Beast.SERPENT?Beast.RAM:b==Beast.RAM?Beast.HARE:Beast.ROOSTER;
            c.assertTrue(Regalia.scan(p).selected()==expected,"wrong active bridle after "+b);
        }
        c.assertFalse(Regalia.activate(p,inv.getStack(10)),"cooling bridle overrode selection");
        c.assertTrue(Regalia.scan(p).selected()==Beast.ROOSTER,"lost selection with no ready bridle");
        c.complete();
    }
    @GameTest(templateName=EMPTY_STRUCTURE,batchId="muster-skips",tickLimit=35)
    public void musterSkipsFallen(TestContext c){
        var m=leader(c);var o=Orders.get(m);
        var first=o.summon(m,Beast.HARE,false);
        first.damage(first.getDamageSources().generic(),2000);
        c.assertTrue(o.begin(m,MUSTER,null,null) && o.find(m,Beast.HARE)==null,"muster bypassed cooldown");
        run(c,m,27);
        c.runAtTick(17,()->{
            var horse=o.find(m,Beast.HORSE);
            c.assertTrue(horse.performingArt(),"waited for absent hare");
            var snake=o.find(m,Beast.SERPENT);
            snake.damage(snake.getDamageSources().generic(),2000);
            horse.damage(horse.getDamageSources().generic(),2000);
        });
        c.runAtTick(21,()->{
            c.assertTrue(o.find(m,Beast.ROOSTER).performingArt(),"muster waited for dead entries");
            o.recall(m);c.complete();
        });
    }

    @GameTest(templateName=EMPTY_STRUCTURE)
    public void commandsBelongToNpc(TestContext c){
        var tag=new NbtCompound();tag.putBoolean("SkillVoice",true);
        var legacy=new NbtCompound();legacy.put("Hongyuan",tag);
        var p=c.createMockPlayer(GameMode.SURVIVAL);var player=Orders.get(p);
        player.load(legacy);
        c.assertTrue(player.begin(p,RESPONSE,Beast.HARE,null),"silent player summon");
        c.assertFalse(player.speaking(p.getWorld().getTime()),"legacy save restored player voice");
        var save=new NbtCompound();player.save(save);
        c.assertFalse(save.getCompound("Hongyuan").contains("SkillVoice"),"retired option saved");
        player.recall(p);
        var npc=leader(c);var orders=Orders.get(npc);
        c.assertTrue(orders.begin(npc,RESPONSE,Beast.HARE,null) && orders.speaking(npc.getWorld().getTime()),"NPC command missing");
        orders.recall(npc);c.complete();
    }
    @GameTest(templateName=EMPTY_STRUCTURE)
    public void spokenOrder(TestContext c){
        var track=new CommandVoice();
        java.util.List<String> group=new java.util.ArrayList<>();group.add("order_open");
        long start=0;
        for(var b:Beast.ALL){
            var result=new java.util.ArrayList<String>();
            track.begin(start,b,false);
            for(long i=start;i<start+130;i++)track.tick(i,result::add);
            String name="name_"+b.key(),order="order_"+b.key();
            c.assertTrue(result.equals(java.util.List.of("order_open",name,order)),b+" command out of order");
            group.add(name);group.add(order);
            start+=140;
        }
        var result=new java.util.ArrayList<String>();
        track.begin(start,Beast.SERPENT,true);
        for(long i=start;i<start+Orders.plantTick()+Beast.fullDuration();i++)track.tick(i,result::add);
        c.assertTrue(result.equals(group),"the muster must say the opening once and give every order");
        c.complete();
    }
    @GameTest(templateName=EMPTY_STRUCTURE)
    public void interruptedOrders(TestContext c){
        var track=new CommandVoice();var log=new java.util.ArrayList<String>();
        track.begin(0,Beast.HARE,false);
        for(int i=0;i<60;i++)track.tick(i,log::add);
        c.assertTrue(log.equals(java.util.List.of("order_open","name_hare")),"opening too late or too early");
        track.begin(60,Beast.RAM,false);
        for(int i=60;i<200;i++)track.tick(i,log::add);
        c.assertTrue(log.equals(java.util.List.of("order_open","name_hare","order_open","name_ram","order_ram")),"stale command after change");
        log.clear();track.begin(210,Beast.HORSE,true);track.tick(210,log::add);track.stop();
        for(int i=211;i<620;i++)track.tick(i,log::add);
        c.assertTrue(log.equals(java.util.List.of("order_open")),"speech still queued after recall");c.complete();
    }
    @GameTest(templateName=EMPTY_STRUCTURE,batchId="recall-owner")
    public void ownerOnlyRecall(TestContext c){
        var a=leader(c);
        var b=c.spawnEntity(Hongyuan.MONARCH,6,1,6);b.setAiDisabled(true);
        var ra=Orders.get(a).summon(a,Beast.HARE,false);
        var rb=Orders.get(b).summon(b,Beast.HARE,false);
        c.assertTrue(ra!=null && rb!=null,"missing escorts");
        a.equipStack(EquipmentSlot.MAINHAND,ItemStack.EMPTY);
        Orders.get(a).recall(a);Orders.get(a).recall(a);
        c.assertTrue(ra.isRemoved() && !rb.isRemoved() && Orders.get(b).owns(rb),"recall affected another bearer");
        Orders.get(b).dismiss(b,null);
        c.complete();
    }
    @GameTest(templateName=EMPTY_STRUCTURE,batchId="recall-five",tickLimit=50)
    public void recallDuringMuster(TestContext c){
        var m=leader(c);var o=Orders.get(m);
        c.assertTrue(o.begin(m,MUSTER,null,null),"muster failed");
        var all=new java.util.ArrayList<Retainer>();
        for(var b:Beast.ALL)all.add(o.find(m,b));
        c.assertTrue(all.stream().allMatch(java.util.Objects::nonNull),"not all five arrived");
        run(c,m,38);
        c.runAtTick(23,()->{
            o.recall(m);
            c.assertTrue(!o.busy() && all.stream().allMatch(Entity::isRemoved),"muster was not ended by recall");
            c.assertFalse(o.begin(m,MUSTER,null,null),"recall reset cooldown");
        });
        c.runAtTick(39,()->{
            for(var b:Beast.ALL)c.assertTrue(o.find(m,b)==null,"reappeared after recall");
            c.complete();
        });
    }
    @GameTest(templateName=EMPTY_STRUCTURE,batchId="recall-duet",tickLimit=107)
    public void recallDuringDance(TestContext c){
        var m=leader(c);var o=Orders.get(m);var enemy=dummy(c);
        var r=o.summon(m,Beast.HARE,false);
        c.assertTrue(o.begin(m,PATH,Beast.HARE,enemy),"duet failed");run(c,m,72);
        c.runAtTick(65,()->{
            c.assertTrue(Arena.frozen(enemy),"duet never entered time stop");
            o.recall(m);
            c.assertTrue(r.isRemoved() && !o.busy() && !Arena.frozen(enemy),"recall left time frozen");
            c.assertFalse(o.begin(m,PATH,null,enemy),"recall bypassed the shared cooldown");
            o.dismiss(m,null);c.complete();
        });
    }
    @GameTest(templateName=EMPTY_STRUCTURE,batchId="mute-call",tickLimit=54)
    public void voiceSuppression(TestContext c){
        var m=c.createMockPlayer(GameMode.SURVIVAL);var o=Orders.get(m);
        c.assertTrue(o.begin(m,RESPONSE,Beast.HORSE,null),"player summon failed");
        c.assertFalse(o.speaking(m.getWorld().getTime()),"player was speaking");
        o.recall(m);run(c,m,43);
        c.runAtTick(44,()->{
            c.assertTrue(o.find(m,Beast.HORSE)==null && !o.busy(),"interrupted call still spawned a beast");
            c.complete();
        });
    }

    @GameTest(templateName=EMPTY_STRUCTURE)
    public void exchange(TestContext c){
        var m=leader(c); var o=Orders.get(m);
        var first=o.summon(m,Beast.HARE,false);
        c.assertTrue(first!=null && o.owns(first),"missing hare");
        c.assertTrue(first==o.summon(m,Beast.HARE,false),"duplicate on same call");
        var second=o.summon(m,Beast.HORSE,false);
        c.assertTrue(first.isRemoved() && o.find(m,Beast.HARE)==null && second!=null,"swap did not retire");
        var nbt=new NbtCompound();o.save(nbt);var restored=new Orders();restored.load(nbt);
        c.assertTrue(restored.owns(second),"roster lost on load");
        o.dismiss(m,null);c.assertTrue(second.isRemoved(),"dismiss");c.complete();
    }
    @GameTest(templateName=EMPTY_STRUCTURE)
    public void pinsAndDeath(TestContext c){
        floor(c);
        PlayerEntity p=c.createMockPlayer(GameMode.SURVIVAL);
        var inv=p.getInventory();
        for(int i=0;i<5;i++)inv.setStack(i,new ItemStack(Hongyuan.PINS[i]));
        c.assertTrue(Regalia.scan(p).full(),"all pins not detected");
        c.assertTrue(Regalia.activate(p,inv.getStack(0)) && Regalia.scan(p).selected()==Beast.HARE,"first pin");
        c.assertTrue(Regalia.activate(p,inv.getStack(3)) && Regalia.scan(p).selected()==Beast.ROOSTER
            && !Regalia.active(inv.getStack(0)),"old pin still enabled");
        c.assertFalse(Regalia.activate(p,new ItemStack(Hongyuan.PINS[0])),"unowned pin activated");
        c.assertTrue(Regalia.scan(p).selected()==Beast.ROOSTER,"unowned pin disabled selection");
        c.assertTrue(Orders.allowDeath(p,p.getDamageSources().generic(),60),"revival without blade");
        inv.setStack(4,new ItemStack(Hongyuan.PINS[0]));
        c.assertFalse(Regalia.scan(p).full(),"duplicate counted as fifth kind");
        inv.setStack(4,ItemStack.EMPTY);
        c.assertFalse(Regalia.scan(p).full(),"all unlocked early");
        inv.setStack(18,new ItemStack(Hongyuan.BLADE));
        p.setHealth(1);
        p.damage(p.getDamageSources().generic(),60);
        c.assertTrue(p.isAlive() && p.getHealth()==p.getMaxHealth(),"lethal hit was not cancelled");
        c.assertTrue(Orders.allowDeath(p,p.getDamageSources().generic(),200),"revive repeated");
        var save=new NbtCompound();Orders.get(p).save(save);
        c.assertTrue(save.getCompound("Hongyuan").getLong("Revive")==p.getWorld().getTime()+2400,"wrong cooldown");
        c.complete();
    }
    @GameTest(templateName=EMPTY_STRUCTURE)
    public void guard(TestContext c){
        var m=leader(c);var target=dummy(c);var o=Orders.get(m);
        var hare=o.summon(m,Beast.HARE,false);float before=m.getHealth();
        m.damage(m.getDamageSources().mobAttack(target),10);
        c.assertTrue(m.getHealth()==before && hare.getHealth()<hare.getMaxHealth(),"guard failed");
        m.damage(m.getDamageSources().mobAttack(target),10);
        c.assertTrue(m.getHealth()<before,"permanent immunity");
        c.complete();
    }
    @GameTest(templateName=EMPTY_STRUCTURE,tickLimit=128)
    public void lonely(TestContext c){
        var m=leader(c);var e=dummy(c);var o=Orders.get(m);
        c.assertTrue(o.begin(m,PATH,Beast.HARE,e) && Arena.frozen(e),"time stop not active");
        o.recall(m);
        c.assertTrue(o.busy() && Arena.frozen(e),"empty recall interrupted solo strike");
        run(c,m,86);
        float[] before={0};
        c.runAtTick(65,()->{before[0]=e.getHealth();c.assertTrue(before[0]<665,"missing cuts");});
        c.runAtTick(87,()->{
            c.assertTrue(before[0]-e.getHealth()>24,"solo finisher absent");
            c.assertFalse(Arena.frozen(e) || o.busy(),"stuck in time stop");
            c.assertTrue(o.summon(m,Beast.HARE,false)!=null,"missing guard");
            c.assertFalse(o.begin(m,PATH,Beast.HARE,e),"summoning bypassed the solo cooldown");c.complete();
        });
    }
    @GameTest(templateName=EMPTY_STRUCTURE,tickLimit=209)
    public void duet(TestContext c){
        var m=leader(c);var e=dummy(c);var o=Orders.get(m);
        var r=o.summon(m,Beast.SERPENT,false);
        c.assertTrue(o.begin(m,PATH,Beast.SERPENT,e),"duet refused");
        c.assertTrue(r.remaining()==300 && !Arena.frozen(e),"first order");
        int first=Score.duration(Signal.Move.SERPENT_ART);
        int end=first+Score.duration(Signal.Move.GARDEN);
        c.assertTrue(first==107 && Score.duration(Signal.Move.SERPENT_DUET)==40,"wrong reference clock");
        run(c,m,end+4);
        c.runAtTick(first-4,()->c.assertTrue(r.activeScore()==Signal.Move.SERPENT_ART && !Arena.frozen(e),
            "3-2 started before the first thrust returned"));
        c.runAtTick(first+4,()->{
            c.assertTrue(r.remaining()>292 && Arena.frozen(e) && r.activeScore()==Signal.Move.SERPENT_DUET,
                "3-2 not synchronized with the second order");
            c.assertTrue(e.hasStatusEffect(Hongyuan.VENOM),"no poison");
        });
        c.runAtTick(end+4,()->{c.assertTrue(!o.busy() && !Arena.frozen(e) && e.getHealth()<630,"duet damage");c.complete();});
    }
    @GameTest(templateName=EMPTY_STRUCTURE,tickLimit=420)
    public void fullCourt(TestContext c){
        var m=leader(c);var e=dummy(c);var o=Orders.get(m);
        c.assertTrue(o.begin(m,MUSTER,null,e),"cannot muster");
        int end=Orders.plantTick()+Beast.fullDuration();
        run(c,m,end+2);
        for(Beast b:Beast.ALL){
            var r=o.find(m,b); c.assertTrue(r!=null,"not present "+b);
            c.runAtTick(Orders.plantTick()+b.queueOffset()+2,()->{
                c.assertTrue(r.performingArt() && r.remaining()>=294,"wrong sequence "+b);
                for(Beast k:Beast.ALL)if(k!=b)c.assertFalse(o.find(m,k).performingArt(),"overlap "+b+" / "+k);
            });
        }
        c.runAtTick(end+3,()->{
            c.assertFalse(o.busy(),"muster stuck");
            for(Beast b:Beast.ALL)c.assertTrue(o.find(m,b)!=null,"left too early");
            o.summon(m,Beast.RAM,false);
            for(Beast b:Beast.ALL)c.assertTrue((o.find(m,b)!=null)==(b==Beast.RAM),"muster exit");
            c.complete();
        });
    }
    private static NbtCompound savedOrders(Orders o){
        var n=new NbtCompound();o.save(n);return n.getCompound("Hongyuan");
    }
    @GameTest(templateName=EMPTY_STRUCTURE,batchId="path-cast",tickLimit=42)
    public void adaptivePath(TestContext c){
        floor(c);
        var p=c.createMockCreativeServerPlayerInWorld();
        var pos=c.getAbsolutePos(new BlockPos(3,1,3)).toBottomCenterPos();
        p.refreshPositionAndAngles(pos.x,pos.y,pos.z,0,0);
        p.equipStack(EquipmentSlot.MAINHAND,new ItemStack(Hongyuan.BLADE));
        var o=Orders.get(p);var e=dummy(c);
        Signal.handle(p,new Signal.Input(Signal.Input.SWITCH_SKILL));
        c.assertTrue(savedOrders(o).getInt("Mode")==PATH.ordinal(),"first switch skipped the second skill");
        c.runAtTick(8,()->{
            var ally=o.summon(p,Beast.HORSE,false);
            Signal.handle(p,new Signal.Input(Signal.Input.SNEAK_USE));
            c.assertTrue(ally!=null && ally.performingArt() && !Arena.frozen(e),"failed to choose duet at cast time");
            c.assertTrue(savedOrders(o).getLongArray("Ready")[PATH.ordinal()]==p.getWorld().getTime()+300,"duet cooldown");
            o.recall(p);c.complete();
        });
    }
    @GameTest(templateName=EMPTY_STRUCTURE,batchId="skill-cycle")
    public void bladeSkillKey(TestContext c){
        floor(c);
        var p=c.createMockCreativeServerPlayerInWorld();
        var o=Orders.get(p);var inv=p.getInventory();
        var key=new Signal.Input(Signal.Input.SWITCH_SKILL);
        p.equipStack(EquipmentSlot.MAINHAND,ItemStack.EMPTY);
        Signal.handle(p,key);
        c.assertTrue(savedOrders(o).getInt("Mode")==RESPONSE.ordinal(),"unarmed switch");
        p.equipStack(EquipmentSlot.MAINHAND,new ItemStack(Hongyuan.BLADE));
        for(int i=0;i<=5;i++){
            if(i>0)inv.setStack(i+8,new ItemStack(Hongyuan.PINS[i-1]));
            Signal.handle(p,key);
            c.assertTrue(savedOrders(o).getInt("Mode")==PATH.ordinal(),"switch to path with "+i+" bridles");
            Signal.handle(p,key);
            c.assertTrue(savedOrders(o).getInt("Mode")==RESPONSE.ordinal() && !o.busy(),"muster entered rotation");
        }
        Signal.handle(p,new Signal.Input(Signal.Input.USE));
        c.assertTrue(o.busy() && savedOrders(o).getLongArray("Ready")[RESPONSE.ordinal()]>0,"switch delayed first cast");
        o.recall(p);c.complete();
    }
    @GameTest(templateName=EMPTY_STRUCTURE,batchId="partial-call",tickLimit=145)
    public void partialMuster(TestContext c){
        floor(c);
        var p=c.createMockCreativeServerPlayerInWorld();
        var pos=c.getAbsolutePos(new BlockPos(3,1,3)).toBottomCenterPos();
        p.refreshPositionAndAngles(pos.x,pos.y,pos.z,0,0);
        p.equipStack(EquipmentSlot.MAINHAND,new ItemStack(Hongyuan.BLADE));
        var o=Orders.get(p);var inv=p.getInventory();
        var horse=o.summon(p,Beast.HORSE,false);horse.setHealth(83);
        inv.setStack(9,new ItemStack(Hongyuan.PINS[Beast.RAM.ordinal()]));
        inv.setStack(10,new ItemStack(Hongyuan.PINS[Beast.RAM.ordinal()]));
        inv.setStack(40,new ItemStack(Hongyuan.PINS[Beast.HARE.ordinal()]));
        Regalia.activate(p,inv.getStack(9));
        long now=p.getWorld().getTime();
        Signal.handle(p,new Signal.Input(Signal.Input.SNEAK_USE));
        var a=o.find(p,Beast.HARE);var b=o.find(p,Beast.RAM);
        c.assertTrue(a!=null && b!=null && horse.isRemoved(),"partial muster did not match inventory");
        for(var k:Beast.ROSTER)if(k!=Beast.HARE && k!=Beast.RAM)c.assertTrue(o.find(p,k)==null,"absent bridle "+k);
        var saved=savedOrders(o);var ready=saved.getLongArray("Ready");
        c.assertTrue(saved.getInt("Mode")==RESPONSE.ordinal() && Regalia.scan(p).selected()==Beast.RAM,"changed skill or selection");
        c.assertTrue(ready[MUSTER.ordinal()]==now+900 && ready[RESPONSE.ordinal()]==0,"wrong call cooldown");
        int second=Orders.plantTick()+Beast.HARE.artDuration(),end=second+Beast.RAM.artDuration();
        run(c,p,end+3);
        c.runAtTick(Orders.plantTick()+2,()->c.assertTrue(a.performingArt() && !b.performingArt(),"hare should lead"));
        c.runAtTick(second+2,()->c.assertTrue(b.performingArt(),"missing species delayed ram"));
        c.runAtTick(end+3,()->{
            c.assertFalse(o.busy(),"duplicate bridle added a third art");
            o.recall(p);
            c.assertTrue(o.summon(p,Beast.HORSE,false).getHealth()==83,"retiring absent escort healed it");
            o.recall(p);c.complete();
        });
    }
    @GameTest(templateName=EMPTY_STRUCTURE,batchId="muster-empty",tickLimit=45)
    public void noEligibleBridle(TestContext c){
        floor(c);
        var p=c.createMockCreativeServerPlayerInWorld();
        var pos=c.getAbsolutePos(new BlockPos(3,1,3)).toBottomCenterPos();
        p.refreshPositionAndAngles(pos.x,pos.y,pos.z,0,0);
        p.equipStack(EquipmentSlot.MAINHAND,new ItemStack(Hongyuan.BLADE));
        var o=Orders.get(p);var inv=p.getInventory();
        p.setSneaking(true);o.use(p);p.setSneaking(false);
        c.assertFalse(o.busy(),"empty inventory allowed muster");
        inv.setStack(9,new ItemStack(Hongyuan.PINS[Beast.HARE.ordinal()]));
        var r=o.summon(p,Beast.HARE,false);
        r.damage(r.getDamageSources().generic(),2000);
        c.runAtTick(7,()->{
            Signal.handle(p,new Signal.Input(Signal.Input.SNEAK_USE));
            c.assertTrue(!o.busy() && savedOrders(o).getLongArray("Ready")[MUSTER.ordinal()]==0,"failed muster consumed cooldown");
        });
        c.runAtTick(14,()->{
            inv.setStack(12,new ItemStack(Hongyuan.PINS[Beast.HORSE.ordinal()]));
            Signal.handle(p,new Signal.Input(Signal.Input.SNEAK_USE));
            c.assertTrue(o.busy() && o.find(p,Beast.HORSE)!=null && o.find(p,Beast.HARE)==null,"one eligible fighter");
            o.recall(p);c.complete();
        });
    }
    @GameTest(templateName=EMPTY_STRUCTURE)
    public void legacyOrderSlots(TestContext c){
        for(int i=0;i<4;i++){
            var old=new NbtCompound();var root=new NbtCompound();root.put("Hongyuan",old);
            old.putInt("Mode",i);
            old.putLongArray("Ready",new long[]{60,200+i,202,900});
            var o=new Orders();o.load(root);
            var n=savedOrders(o);
            var expected=i==0 || i==3?RESPONSE:PATH;
            c.assertTrue(n.getInt("Mode")==expected.ordinal(),"legacy mode "+i);
            c.assertTrue(java.util.Arrays.equals(n.getLongArray("Ready"),new long[]{60,Math.max(200+i,202),900}),"legacy cooldowns");
            o.save(root);var back=new Orders();back.load(root);
            c.assertTrue(savedOrders(back).equals(n),"new slots changed after reloading");
        }
        var tag=new NbtCompound();var root=new NbtCompound();root.put("Hongyuan",tag);
        tag.putInt("Mode",2);tag.putLongArray("Ready",new long[]{35,170,780});
        var upgraded=new Orders();upgraded.load(root);
        c.assertTrue(savedOrders(upgraded).getInt("Mode")==RESPONSE.ordinal()
            && savedOrders(upgraded).getLongArray("Ready")[2]==780,"old third slot lost cooldown or stayed selectable");
        c.complete();
    }
    @GameTest(templateName=EMPTY_STRUCTURE,tickLimit=355)
    public void automaticAndOrdered(TestContext c){
        var m=leader(c);var e=dummy(c);var o=Orders.get(m);
        var r=o.summon(m,Beast.SERPENT,false);
        r.ultimate(e,true);
        c.runAtTick(16,()->{
            c.assertTrue(r.remaining()<298 && r.remaining()>269,"timer not advancing");
            r.ultimate(e,true);
            c.assertTrue(r.remaining()==300,"order did not override cooldown");
        });
        c.runAtTick(309,()->c.assertTrue(r.remaining()<=10,"autonomous ultimate was early: "+r.remaining()));
        c.runAtTick(321,()->{
            c.assertTrue(r.remaining()>=291 && r.remaining()<300,"no autonomous ultimate after 15s: "+r.remaining());
            c.complete();
        });
    }
    @GameTest(templateName=EMPTY_STRUCTURE,tickLimit=93)
    public void strikes(TestContext c){
        floor(c);
        var m=c.createMockPlayer(GameMode.SURVIVAL);
        var pos=c.getAbsolutePos(new BlockPos(3,1,3)).toBottomCenterPos();
        m.refreshPositionAndAngles(pos.x,pos.y,pos.z,0,0);
        m.equipStack(EquipmentSlot.MAINHAND,new ItemStack(Hongyuan.BLADE));
        var e=dummy(c);var o=Orders.get(m);
        Arena.face(m,e);
        float initial=e.getHealth();
        run(c,m,91);
        java.util.function.IntConsumer check=total->c.assertTrue(Math.abs(initial-e.getHealth()-total*.984f)<.02,
            "expected base damage "+total+" but husk health is "+e.getHealth());
        c.runAtTick(1,()->{
            o.swing(m);check.accept(6); // same callback, no intervening world tick
            o.swing(m);check.accept(6);
        });
        for(int t=1;t<=53;t+=4)c.runAtTick(t,()->o.holdAttack(m,true));
        c.runAtTick(6,()->check.accept(6));
        c.runAtTick(12,()->check.accept(12));
        c.runAtTick(20,()->check.accept(19));
        c.runAtTick(31,()->check.accept(27));
        c.runAtTick(41,()->check.accept(36));
        c.runAtTick(46,()->check.accept(36));
        c.runAtTick(50,()->check.accept(49));
        c.runAtTick(55,()->o.holdAttack(m,false));
        c.runAtTick(61,()->check.accept(57)); // loop straight from C to A
        c.runAtTick(75,()->{check.accept(57);o.swing(m);check.accept(63);});
        c.runAtTick(79,()->o.swing(m)); // a separate, buffered tap
        c.runAtTick(90,()->{check.accept(69);c.complete();});
    }
    @GameTest(templateName=EMPTY_STRUCTURE)
    public void manualTargets(TestContext c){
        floor(c);
        var p=c.createMockPlayer(GameMode.SURVIVAL);
        var pos=c.getAbsolutePos(new BlockPos(3,1,3)).toBottomCenterPos();
        p.refreshPositionAndAngles(pos.x,pos.y,pos.z,0,0);
        p.equipStack(EquipmentSlot.MAINHAND,new ItemStack(Hongyuan.BLADE));
        var cow=c.spawnEntity(EntityType.COW,3,1,6);
        var villager=c.spawnEntity(EntityType.VILLAGER,2,1,6);
        var rear=c.spawnEntity(EntityType.PIG,3,1,1);
        var ally=c.spawnEntity(Hongyuan.RETAINER,4,1,6);ally.bind(p,Beast.HARE);
        float hp=ally.getHealth(),a=cow.getHealth(),b=villager.getHealth(),d=rear.getHealth();
        Arena.face(p,cow);
        c.assertFalse(Arena.enemy(p,cow) || Arena.enemy(p,villager),"AI targeted peaceful mobs");
        Orders.get(p).swing(p);
        c.assertTrue(cow.getHealth()<a && villager.getHealth()<b,"manual strike missed friendly mobs");
        c.assertTrue(ally.getHealth()==hp && rear.getHealth()==d,"owner's beast or rear mob hit");
        c.complete();
    }
    @GameTest(templateName=EMPTY_STRUCTURE,tickLimit=156)
    public void hareSequence(TestContext c){
        var m=leader(c);var e=dummy(c);var o=Orders.get(m);
        var r=o.summon(m,Beast.HARE,false);
        var type=Signal.Move.HARE_ART;var score=Score.find(type);
        for(var ordinary:java.util.List.of(Signal.Move.HARE_FIRST,Signal.Move.HARE_SECOND))
            for(var beat:Score.find(ordinary).beats())
                c.assertTrue(beat.effect()!=Signal.Move.BREAK && beat.effect()!=Signal.Move.BURST,"unsealed in normal attack");
        c.assertTrue(score.when(Signal.Move.BREAK)<score.when(Signal.Move.MARK) &&
             score.when(Signal.Move.MARK)<score.when(Signal.Move.BURST) &&
             score.when(Signal.Move.BURST)<score.when(Signal.Move.SHEATHE),"wrong order of unseal and mark");
        c.assertTrue(o.begin(m,PATH,Beast.HARE,e),"duet with Mao refused");
        run(c,m,145);
        float[] hp={700,700};
        c.runAtTick(35,()->{
            hp[0]=e.getHealth();c.assertTrue(hp[0]<688 && r.performingArt(),"no spinning hits");
        });
        c.runAtTick(47,()->c.assertTrue(hp[0]-e.getHealth()>10,"missing detonation"));
        c.runAtTick(61,()->{
            hp[1]=e.getHealth();
            c.assertTrue(r.performingArt() && Arena.frozen(e) && r.remaining()>290,"second attack not synced");
        });
        c.runAtTick(122,()->{
            c.assertTrue(r.performingArt() && hp[1]-e.getHealth()>52,"no paired hit: "+(hp[1]-e.getHealth()));
        });
        c.runAtTick(138,()->{
            c.assertTrue(!r.performingArt() && !o.busy() && !Arena.frozen(e),"stuck after duet");c.complete();
        });
    }
    @GameTest(templateName=EMPTY_STRUCTURE,tickLimit=220)
    public void npcCommands(TestContext c){
        var m=leader(c);var e=dummy(c);
        m.setTarget(e);m.setAiDisabled(false);
        var orders=Orders.get(m);
        c.runAtTick(25,()->{
            var r=orders.find(m,Beast.HARE);
            c.assertTrue(r!=null && r.remaining()>265,"NPC did not summon and order its guard");
        });
        c.runAtTick(142,()->{
            var r=orders.find(m,Beast.HARE);
            c.assertTrue(orders.busy() && r!=null && r.remaining()>281,"NPC did not initiate duet");
        });
        c.runAtTick(194,()->{
            c.assertTrue(Arena.frozen(e) && e.getHealth()<680,"NPC did not join its guard's attack");c.complete();
        });
    }
    @GameTest(templateName=EMPTY_STRUCTURE,tickLimit=108)
    public void fireAndIce(TestContext c){
        var m=leader(c);var target=dummy(c);var o=Orders.get(m);
        var r=o.summon(m,Beast.ROOSTER,false);r.setHealth(18);r.ultimate(target,true);
        c.runAtTick(43,()->{
            c.assertTrue(!target.isOnFire() && target.getHealth()==700 && r.getHealth()==20,"damage before the blade was drawn");
        });
        c.runAtTick(50,()->{
            c.assertTrue(target.isOnFire() && r.getHealth()>20,"fire or self heal");
            var h=o.summon(m,Beast.HORSE,false);h.ultimate(target,true);
        });
        c.runAtTick(72,()->{c.assertTrue(target.hasStatusEffect(StatusEffects.SLOWNESS),"slow absent");c.complete();});
    }

    @GameTest(templateName=EMPTY_STRUCTURE,batchId="iron-cycle",tickLimit=335)
    public void horseCycle(TestContext c){
        var m=leader(c);var target=dummy(c);var r=Orders.get(m).summon(m,Beast.HORSE,false);
        var start=target.getPos().add(0,0,-2);
        r.refreshPositionAndAngles(start.x,start.y,start.z,0,0);r.setTarget(target);
        var order=new java.util.ArrayList<Signal.Move>();
        for(int t=1;t<299;t++)c.runAtTick(t,()->{
            var move=r.activeScore();
            if(move!=null && (order.isEmpty() || order.getLast()!=move))order.add(move);
            c.assertFalse(r.performingArt(),"10114skill4 fired before 15 seconds");
        });
        c.runAtTick(305,()->{
            var expected=java.util.List.of(Signal.Move.HORSE_FIRST,Signal.Move.HORSE_SECOND,
                Signal.Move.HORSE_THIRD,Signal.Move.HORSE_FIRST);
            c.assertTrue(order.size()>=4 && order.subList(0,4).equals(expected),"bad 10114 sequence "+order);
            c.assertTrue(r.activeScore()==Signal.Move.HORSE_ART && r.remaining()>=292,"10114skill4 absent");
        });
        c.runAtTick(317,()->{c.assertTrue(target.hasStatusEffect(StatusEffects.SLOWNESS),"no slow on charge");c.complete();});
    }

    @GameTest(templateName=EMPTY_STRUCTURE,batchId="serpent-cycle",tickLimit=150)
    public void serpentCycle(TestContext c){
        var m=leader(c);var target=dummy(c);var r=Orders.get(m).summon(m,Beast.SERPENT,false);
        // Keep both origins inside the 8x8 floor and out of the game-test controller block.
        var corner=target.getPos().add(3,0,.25);
        target.refreshPositionAndAngles(corner.x,corner.y,corner.z,0,0);
        var center=corner.add(-6,0,-6);
        r.refreshPositionAndAngles(center.x,center.y,center.z,0,0);r.setTarget(target);
        c.runAtTick(16,()->{
            c.assertTrue(r.activeScore()==Signal.Move.SERPENT_FIRST && target.hasStatusEffect(Hongyuan.VENOM),
                "no ranged venom, phase="+r.activeScore()+", distance="+r.distanceTo(target)+", visible="+r.canSee(target)+", hp="+target.getHealth());
            c.assertTrue(r.squaredDistanceTo(target)>49,"the serpent moved instead of extending the arm");
        });
        c.runAtTick(50,()->c.assertTrue(r.activeScore()==Signal.Move.SERPENT_SECOND,"10516skill2 absent"));
        c.runAtTick(112,()->{
            c.assertTrue(r.activeScore()==Signal.Move.SERPENT_FIRST,"10516skill1 not repeated");
            r.ultimate(target,true);
            c.assertTrue(r.activeScore()==Signal.Move.SERPENT_ART,"standalone order did not use skill3");c.complete();
        });
    }

    @GameTest(templateName=EMPTY_STRUCTURE,batchId="flock-rotation",tickLimit=330)
    public void roosterCycle(TestContext c){
        var m=leader(c);var target=dummy(c);var r=Orders.get(m).summon(m,Beast.ROOSTER,false);
        var start=target.getPos().add(0,0,-2);
        r.refreshPositionAndAngles(start.x,start.y,start.z,0,0);r.setTarget(target);
        var order=new java.util.ArrayList<Signal.Move>();
        for(int t=1;t<300;t++)c.runAtTick(t,()->{
            var move=r.activeScore();
            if(move!=null && (order.isEmpty() || order.getLast()!=move))order.add(move);
            c.assertFalse(r.performingArt(),"10714skill4 fired before 15 seconds");
        });
        c.runAtTick(305,()->{
            var expected=java.util.List.of(Signal.Move.ROOSTER_FIRST,Signal.Move.ROOSTER_SECOND,
                Signal.Move.ROOSTER_THIRD,Signal.Move.ROOSTER_FIRST);
            c.assertTrue(order.size()>=4 && order.subList(0,4).equals(expected),"bad 10714 sequence "+order);
            c.assertTrue(r.activeScore()==Signal.Move.ROOSTER_ART && r.remaining()>=292,"automatic ultimate #4 absent");
            c.complete();
        });
    }

    @GameTest(templateName=EMPTY_STRUCTURE,batchId="flock-duet",tickLimit=216)
    public void roosterDuet(TestContext c){
        var m=leader(c);var e=dummy(c);var o=Orders.get(m);
        var r=o.summon(m,Beast.ROOSTER,false);
        c.assertTrue(o.begin(m,PATH,Beast.ROOSTER,e),"cannot command 10714");
        run(c,m,194);
        c.runAtTick(103,()->c.assertTrue(r.activeScore()==Signal.Move.ROOSTER_ART && !Arena.frozen(e)
            && e.getHealth()<668,"first 10714skill4 was truncated"));
        c.runAtTick(111,()->c.assertTrue(r.activeScore()==Signal.Move.ROOSTER_ART && r.remaining()>292
            && Arena.frozen(e),"duet did not wait for 10714skill4"));
        c.runAtTick(189,()->{
            c.assertTrue(!r.performingArt() && !Arena.frozen(e) && !o.busy() && e.getHealth()<610,"duet timing or hits");
            c.complete();
        });
    }
    @GameTest(templateName=EMPTY_STRUCTURE,batchId="flock-charge",tickLimit=164)
    public void ramCharges(TestContext c){
        var m=leader(c);var a=dummy(c);var b=dummy(c);var o=Orders.get(m);
        var point=a.getPos().add(2,0,-2);
        b.refreshPositionAndAngles(point.x,point.y,point.z,0,0);
        var r=o.summon(m,Beast.RAM,false);
        c.assertTrue(Score.find(Signal.Move.RAM_ART).when(Signal.Move.RAM_FINISH)==27,"lost 10313 frame 7");
        r.ultimate(a,true);float[] hp={700};
        c.runAtTick(11,()->c.assertTrue(a.getHealth()<700 && b.getHealth()==700,"wrong first charge"));
        c.runAtTick(18,()->c.assertTrue(b.getHealth()<700,"failed to change target"));
        c.runAtTick(25,()->hp[0]=a.getHealth());
        c.runAtTick(31,()->c.assertTrue(hp[0]-a.getHealth()>13 && r.performingArt(),"lost last charge"));
        c.runAtTick(43,()->{
            c.assertTrue(!r.performingArt(),"charge never finished");
            c.assertTrue(o.begin(m,PATH,Beast.RAM,a),"cannot command 10313");
        });
        run(c,m,161);
        c.runAtTick(83,()->c.assertTrue(r.activeScore()==Signal.Move.RAM_ART && Arena.frozen(a),"no second charge"));
        c.runAtTick(160,()->{
            c.assertTrue(!o.busy() && !Arena.frozen(a) && !r.performingArt(),"stuck after 10313 duet");
            c.complete();
        });
    }

    @GameTest(templateName=EMPTY_STRUCTURE,batchId="stop-interruption")
    public void interruption(TestContext c){
        var m=leader(c);var e=dummy(c);var o=Orders.get(m);
        c.assertTrue(o.begin(m,PATH,null,e) && Arena.frozen(e),"missing initial stop");
        m.equipStack(EquipmentSlot.MAINHAND,ItemStack.EMPTY);
        o.tick(m);
        c.assertFalse(o.busy() || Arena.frozen(e),"sheathing failed to release time");
        c.complete();
    }

    @GameTest(templateName=EMPTY_STRUCTURE,batchId="monarch-revival")
    public void monarchRevival(TestContext c){
        var m=leader(c);
        c.assertTrue(m.getMaxHealth()==300 && m.getHealth()==300,"wrong starting HP");
        m.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH).setBaseValue(120);
        m.setHealth(30);
        var legacy=new NbtCompound();m.writeCustomDataToNbt(legacy);legacy.remove("HongyuanRevivalUsed");
        m.readCustomDataFromNbt(legacy);
        c.assertTrue(m.getMaxHealth()==300 && m.getHealth()==75,"old monarch injury not preserved");
        m.damage(m.getDamageSources().generic(),2000);
        c.assertTrue(m.isAlive() && m.getHealth()==300 && !m.hasStatusEffect(StatusEffects.RESISTANCE),"first lethal blow");
        var saved=new NbtCompound();m.writeCustomDataToNbt(saved);
        var restored=Hongyuan.MONARCH.create(c.getWorld());
        restored.readCustomDataFromNbt(saved);
        c.assertTrue(restored.getHealth()==300 && Orders.allowDeath(restored,restored.getDamageSources().generic(),2000),
            "reloading refreshed the one-use passive");
        m.damage(m.getDamageSources().generic(),2000);
        c.assertFalse(m.isAlive(),"second lethal blow also blocked");c.complete();
    }
    @GameTest(templateName=EMPTY_STRUCTURE,batchId="stop-stacking")
    public void twoCasters(TestContext c){
        var m=leader(c);var e=dummy(c);
        var n=c.spawnEntity(Hongyuan.MONARCH,5,1,3);n.setAiDisabled(true);
        c.assertTrue(Orders.get(m).begin(m,PATH,null,e) && Orders.get(n).begin(n,PATH,null,e),"second caster");
        var guard=Orders.get(m).summon(m,Beast.HARE,false);
        m.damage(m.getDamageSources().generic(),5000);
        c.assertTrue(m.getHealth()==300 && guard.isAlive() && Orders.get(m).busy(),"revival dismissed the guard or interrupted the dance");
        m.damage(m.getDamageSources().generic(),5000);
        c.assertTrue(!m.isAlive() && guard.isRemoved() && !Orders.get(m).busy(),"death did not dismiss");
        c.assertTrue(Arena.frozen(e),"one owner released another owner's freeze");
        n.damage(n.getDamageSources().generic(),5000);
        c.assertTrue(n.getHealth()==300 && Arena.frozen(e),"revival shared between NPCs");
        n.damage(n.getDamageSources().generic(),5000);
        c.assertFalse(Arena.frozen(e),"death left enemies frozen");
        c.complete();
    }

    @GameTest(templateName=EMPTY_STRUCTURE,batchId="owner-moved",tickLimit=40)
    public void returnToFormation(TestContext c){
        // An idle escort must not acquire a target from a nearby, earlier combat fixture.
        var m=leader(c);var o=Orders.get(m);
        var isolated=m.getBlockPos().up(60);
        var platform=new java.util.HashMap<BlockPos,net.minecraft.block.BlockState>();
        for(int x=-3;x<=3;x++)for(int z=-3;z<=3;z++){
            var spot=isolated.add(x,-1,z);
            platform.put(spot,c.getWorld().getBlockState(spot));
            c.getWorld().setBlockState(spot,Blocks.STONE.getDefaultState());
        }
        m.refreshPositionAndAngles(isolated.getX()+.5,isolated.getY(),isolated.getZ()+.5,0,0);
        for(var kind:Beast.ALL){
            var ally=o.summon(m,kind,false);
            var offset=ally.formation(m).subtract(m.getPos());
            c.assertTrue(Math.abs(offset.x)>1.5,"summon obstructs third-person camera "+kind);
        }
        var r=o.summon(m,Beast.HORSE,false);
        // Keep the teleport within the ticking column. An adjacent chunk in a GameTest may be absent.
        var point=m.getPos().add(2,18,0);
        r.refreshPositionAndAngles(point.x,point.y,point.z,0,0);
        c.assertTrue(r.distanceTo(m)>18,"too close before regroup");
        run(c,m,7);
        c.runAtTick(7,()->{
            c.assertTrue(o.find(m,Beast.HORSE)==r && r.squaredDistanceTo(m)<16,"ally failed to rejoin at 18 blocks");
            c.assertTrue(r.isAlive() && r.getTarget()==null,"idle escort targeted "+r.getTarget());
            o.dismiss(m,null);m.discard();platform.forEach((pos,state)->c.getWorld().setBlockState(pos,state));c.complete();
        });
    }
    @GameTest(templateName=EMPTY_STRUCTURE,batchId="ally-separation",tickLimit=50)
    public void twoLeaders(TestContext c){
        var m=leader(c);var n=c.spawnEntity(Hongyuan.MONARCH,5,1,4);n.setAiDisabled(true);
        var a=Orders.get(m);var b=Orders.get(n);
        var first=a.summon(m,Beast.ROOSTER,false);
        var second=b.summon(n,Beast.ROOSTER,false);
        c.assertTrue(first!=second && first.belongsTo(m) && second.belongsTo(n),"summons shared across masters");
        c.assertFalse(Arena.enemy(m,second) || Arena.enemy(m,n),"friendly fire on another retinue");
        a.dismiss(m,null);
        c.runAtTick(8,()->{
            c.assertTrue(first.isRemoved() && second.isAlive() && b.find(n,Beast.ROOSTER)==second,"dismiss crossed owners");
            b.dismiss(n,null);c.complete();
        });
    }
    @GameTest(templateName=EMPTY_STRUCTURE,batchId="muster-gate",tickLimit=60)
    public void rosterAndRecall(TestContext c){
        var m=leader(c);var e=dummy(c);var o=Orders.get(m);
        var player=c.createMockPlayer(GameMode.SURVIVAL);
        c.assertFalse(Orders.get(player).begin(player,MUSTER,Beast.SERPENT,e),"selected species bypassed empty inventory");
        c.assertFalse(o.begin(m,PATH,Beast.HARE,null),"missing target accepted");
        c.assertTrue(o.begin(m,MUSTER,Beast.SERPENT,e),"muster failed");
        m.equipStack(EquipmentSlot.MAINHAND,ItemStack.EMPTY);
        o.tick(m);
        c.assertFalse(o.busy(),"muster not interrupted");
        var r=o.find(m,Beast.SERPENT);
        c.assertTrue(r!=null,"missing serpent");
        r.setTarget(e);
        c.runAtTick(11,()->{
            c.assertTrue(r.activeScore()==Signal.Move.SERPENT_FIRST,"cancelled queue continued to block ordinary attacks");
            o.dismiss(m,null);
            for(var k:Beast.ALL)c.assertTrue(o.find(m,k)==null,"recall left a companion");
            c.complete();
        });
    }
    @GameTest(templateName=EMPTY_STRUCTURE,batchId="civilian",tickLimit=68)
    public void avoidBystanders(TestContext c){
        var m=leader(c);var e=dummy(c);var o=Orders.get(m);
        var cow=c.spawnEntity(EntityType.COW,4,1,6);cow.setAiDisabled(true);
        c.assertFalse(Arena.enemy(m,cow),"passive animal targeted");
        c.assertTrue(o.begin(m,PATH,null,e),"no strike");
        c.assertTrue(Arena.frozen(e) && !Arena.frozen(cow),"time stop affected bystander");
        run(c,m,53);
        c.runAtTick(55,()->{
            c.assertTrue(e.getHealth()<700 && cow.getHealth()==cow.getMaxHealth(),"area damage hit bystander");
            o.dismiss(m,null);c.complete();
        });
    }

    @GameTest(templateName=EMPTY_STRUCTURE,batchId="empty-call",tickLimit=130)
    public void idleCall(TestContext c){
        var m=leader(c);var o=Orders.get(m);
        c.assertTrue(o.begin(m,RESPONSE,Beast.HARE,null),"a target should not be required to summon");
        run(c,m,107);
        c.runAtTick(Orders.plantTick()-2,()->c.assertTrue(o.find(m,Beast.HARE)==null,"summoned before impact"));
        Retainer[] first=new Retainer[1];
        c.runAtTick(24,()->{
            first[0]=o.find(m,Beast.HARE);
            c.assertTrue(first[0]!=null && first[0].performingArt(),"no fly-in without an enemy");
        });
        c.runAtTick(77,()->{
            c.assertTrue(o.begin(m,RESPONSE,Beast.HARE,null),"repeat call blocked");
        });
        c.runAtTick(101,()->{
            c.assertTrue(o.find(m,Beast.HARE)==first[0] && first[0].performingArt(),"repeat did not order same ally");
            o.dismiss(m,null);c.complete();
        });
    }
    @GameTest(templateName=EMPTY_STRUCTURE,batchId="bridle-roster")
    public void singleBridle(TestContext c){
        floor(c);var p=c.createMockCreativeServerPlayerInWorld();
        var feet=c.getAbsolutePos(new BlockPos(3,1,3)).toBottomCenterPos();
        p.refreshPositionAndAngles(feet.x,feet.y,feet.z,0,0);
        var o=Orders.get(p);
        Signal.handle(p,new Signal.Input(Signal.Input.CHOOSE-Beast.ROOSTER.ordinal()));
        c.assertTrue(o.selected==Beast.HARE,"selection accepted without a bridle");
        p.getInventory().setStack(9,new ItemStack(Hongyuan.BRIDLE));
        p.getInventory().setStack(10,new ItemStack(Hongyuan.BRIDLE));
        c.assertTrue(Regalia.scan(p).full(),"one bridle should offer the full roster");
        Signal.handle(p,new Signal.Input(Signal.Input.CHOOSE-Beast.ROOSTER.ordinal()));
        var state=Signal.snapshot(p,true);
        c.assertTrue(state.open() && state.selected()==Beast.ROOSTER.ordinal() && state.deployed()==0,"roster did not reflect choice");
        var fighter=o.summon(p,Beast.ROOSTER,false);fighter.setHealth(97);
        Signal.handle(p,new Signal.Input(Signal.Input.RECALL_MENU));
        c.assertTrue(o.find(p,Beast.ROOSTER)==null && Signal.snapshot(p,false).state()[3]==97,"menu recall lost HP");
        var stored=new NbtCompound();o.save(stored);
        var n=new Orders();n.load(stored);
        c.assertTrue(n.selected==Beast.ROOSTER && n.health(p,Beast.ROOSTER)==97,"save lost bridle state");
        var restored=o.summon(p,Beast.ROOSTER,false);
        c.assertTrue(restored.getHealth()==97,"menu restored a fresh fighter");
        restored.damage(restored.getDamageSources().generic(),2000);
        c.assertTrue(Signal.snapshot(p,false).state()[3]==-30 && o.selected==Beast.RAM,"death timer or advance");
        Signal.handle(p,new Signal.Input(Signal.Input.CHOOSE-Beast.ROOSTER.ordinal()));
        c.assertTrue(o.selected==Beast.RAM,"cooling choice was accepted");
        c.complete();
    }
    @GameTest(templateName=EMPTY_STRUCTURE,batchId="bridle-upgrade")
    public void upgradeBridles(TestContext c){
        var p=c.createMockCreativeServerPlayerInWorld();var inv=p.getInventory();
        inv.setStack(0,new ItemStack(Hongyuan.PINS[0]));
        c.assertTrue(!Regalia.fuse(p,inv.getStack(0)) && inv.getStack(0).isOf(Hongyuan.PINS[0]),"partial set consumed");
        for(var b:Beast.ROSTER)inv.setStack(b.ordinal()+1,new ItemStack(Hongyuan.PINS[b.ordinal()]));
        Regalia.activate(p,inv.getStack(2));
        c.assertTrue(Regalia.fuse(p,inv.getStack(0)),"complete set rejected");
        c.assertTrue(inv.getStack(0).isOf(Hongyuan.BRIDLE) && inv.getStack(1).isOf(Hongyuan.PINS[0])
                && inv.getStack(2).isEmpty() && Regalia.scan(p).selected()==Beast.HORSE,"lost duplicate, slot or active species");
        c.complete();
    }
    private static net.minecraft.server.network.ServerPlayerEntity challenger(TestContext c){
        var p=c.createMockCreativeServerPlayerInWorld();
        var w=c.getWorld();var feet=c.getAbsolutePos(new BlockPos(3,28,3));
        for(int x=-32;x<=32;x+=16)for(int z=-32;z<=32;z+=16)w.getChunk(feet.add(x,0,z));
        w.setBlockState(feet.down(),Blocks.GOLD_BLOCK.getDefaultState());
        p.refreshPositionAndAngles(feet.getX()+.5,feet.getY(),feet.getZ()+.5,0,0);
        return p;
    }
    private static Monarch trialLord(net.minecraft.server.network.ServerPlayerEntity p){
        return p.getWorld().getEntitiesByClass(Monarch.class,p.getBoundingBox().expand(18),m->p.getUuid().equals(m.challenger())).stream().findFirst().orElseThrow();
    }
    @GameTest(templateName=EMPTY_STRUCTURE,batchId="mirror-win",tickLimit=190)
    public void defeatLord(TestContext c){
        var p=challenger(c);var w=c.getWorld();var start=p.getBlockPos();var data=Projection.of(w);
        c.assertTrue(data.open(w,p),"could not project");
        var m=trialLord(p);var floor=p.getBlockPos().down();
        c.assertTrue(!w.getBlockState(floor).isAir() && m.getTarget()==p && m.getHealth()==100,"missing floor or challenge");
        c.assertTrue(Arena.enemy(p,m) && Arena.enemy(m,p),"duel target rejected");
        var other=c.createMockCreativeServerPlayerInWorld();
        c.assertFalse(Arena.enemy(m,other) || Arena.enemy(other,m),"bystander targeted");
        var ally=Orders.get(p).summon(p,Beast.RAM,false);
        var foe=Orders.get(m).summon(m,Beast.HORSE,false);
        c.assertTrue(Arena.enemy(p,foe) && Arena.enemy(m,ally) && !Arena.enemy(p,ally),"bad retainer teams");
        c.assertTrue(Arena.hit(ally,foe,9) && !Arena.hit(m,foe,9),"retainer damage filters");
        c.assertFalse(w.setBlockState(floor,Blocks.DIAMOND_BLOCK.getDefaultState()),"floor could be edited");
        var hit=p.getDamageSources().playerAttack(p);
        m.damage(hit,2000);
        c.assertTrue(m.isAlive() && m.getHealth()==100 && Projection.active(m),"revival incorrectly ended challenge");
        m.damage(hit,2000);
        c.assertTrue(m.isAlive() && m.getHealth()==100,"same-tick combo bypassed revival");
        m.setAiDisabled(true);
        c.runAtTick(32,()->{
            m.damage(hit,2000);
            c.assertTrue(!m.isAlive() && Projection.protectedAt(w,floor),"after second blow: hp="+m.getHealth()+" protected="+Projection.protectedAt(w,floor)+" grace="+m.resurgent()+" player="+p.getBlockPos()+" start="+start+" regen="+m.timeUntilRegen+" age="+m.age);
        });
        c.runAtTick(90,()->c.assertTrue(!w.getBlockState(floor).isAir(),"central floor removed too early"));
        c.runAtTick(133,()->{
        c.assertTrue(!m.isAlive() && !Projection.protectedAt(w,floor) && w.getBlockState(floor).isAir(),"victory did not restore court");
        c.assertTrue(p.getBlockPos().equals(start) && w.getBlockState(start.down()).isOf(Blocks.GOLD_BLOCK),"return damaged terrain");
        var drops=w.getEntitiesByClass(ItemEntity.class,p.getBoundingBox().expand(4),e->true);
        for(var item:new net.minecraft.item.Item[]{Hongyuan.BLADE,Hongyuan.BRIDLE,Hongyuan.ROBE})
            c.assertTrue(drops.stream().filter(e->e.getStack().isOf(item)).mapToInt(e->e.getStack().getCount()).sum()==1,"wrong guaranteed drop: "+item);
        c.assertTrue(foe.isRemoved() && !ally.isRemoved(),"wrong team dismissed");
        Orders.get(p).recall(p);drops.forEach(Entity::discard);
        c.assertTrue(data.open(w,p,true),"blood mirror could not open");
        var full=trialLord(p);
        c.assertTrue(full.getMaxHealth()==300 && !full.normalTrial(),"wrong blood trial health");
        var escort=Orders.get(full).summon(full,Beast.HORSE,false);
        c.assertTrue(escort!=null && escort.getMaxHealth()==250,"wrong blood escort");
        var rival=Hongyuan.MONARCH.create(w);
        rival.refreshPositionAndAngles(full.getX()+2,full.getY(),full.getZ(),0,0);
        w.spawnEntity(rival);
        c.assertTrue(Arena.hit(rival,full,2) && full.getTarget()==rival && escort.getTarget()==rival
            && Orders.get(full).focus(full)==rival && !Arena.enemy(full,escort),"shared aggro");
        rival.discard();
        Projection.leave(w,p.getUuid());
        w.setBlockState(start.down(),Blocks.AIR.getDefaultState());c.complete();
        });
    }
    @GameTest(templateName=EMPTY_STRUCTURE,batchId="mirror-cancel")
    public void abandonCourt(TestContext c){
        var p=challenger(c);var w=c.getWorld();var home=p.getBlockPos();
        w.setBlockState(home.add(12,0,0),Blocks.CHEST.getDefaultState());
        var chest=w.getBlockEntity(home.add(12,0,0));
        c.assertTrue(Projection.of(w).open(w,p),"no room above a chest");
        var m=trialLord(p);
        c.assertFalse(Projection.of(w).open(w,p),"nested challenge");
        var n=Projection.of(w).writeNbt(new NbtCompound(),w.getRegistryManager());
        var roundTrip=Projection.read(n).writeNbt(new NbtCompound(),w.getRegistryManager());
        c.assertTrue(n.equals(roundTrip) && n.getList("Trials",10).getCompound(0).getLongArray("Pos").length==6275,"incomplete recovery journal");
        p.setSneaking(true);Projection.use(p,false);p.setSneaking(false);
        c.assertTrue(m.isRemoved() && w.getBlockEntity(home.add(12,0,0))==chest,"cleanup changed the chest");
        c.assertTrue(w.getEntitiesByClass(ItemEntity.class,p.getBoundingBox().expand(10),e->true).isEmpty(),"withdrawing awarded loot");
        for(long packed:n.getList("Trials",10).getCompound(0).getLongArray("Pos"))
            c.assertTrue(w.getBlockState(BlockPos.fromLong(packed)).isAir(),"temporary block left behind");
        w.setBlockState(home.add(12,0,0),Blocks.AIR.getDefaultState());
        w.setBlockState(home.down(),Blocks.AIR.getDefaultState());c.complete();
    }
    @GameTest(templateName=EMPTY_STRUCTURE,batchId="mirror-blocked")
    public void obstructedCourt(TestContext c){
        var p=challenger(c);var w=c.getWorld();var home=p.getBlockPos();
        var blocker=home.add(14,7,9);
        w.setBlockState(blocker,Blocks.OBSIDIAN.getDefaultState());
        c.assertFalse(Projection.of(w).open(w,p),"obstructed projection was allowed");
        c.assertTrue(w.getBlockState(blocker).isOf(Blocks.OBSIDIAN) && w.getBlockState(home).isAir() &&
                     !Projection.protectedAt(w,home),"obstructed cast left changes");
        w.setBlockState(blocker,Blocks.AIR.getDefaultState());
        w.setBlockState(home.down(),Blocks.AIR.getDefaultState());c.complete();
    }
    @GameTest(templateName=EMPTY_STRUCTURE,batchId="mirror-blast")
    public void blastAndEscape(TestContext c){
        var p=challenger(c);var w=c.getWorld();var home=p.getBlockPos();
        c.assertTrue(Projection.of(w).open(w,p),"could not project");
        var m=trialLord(p);
        var tile=p.getBlockPos().down().add(11,0,0);
        var state=w.getBlockState(tile);
        c.assertFalse(state.isAir() || w.breakBlock(tile,true),"projected block could be mined");
        w.createExplosion(null,tile.getX()+.5,tile.getY()+.5,tile.getZ()+.5,2.0f,net.minecraft.world.World.ExplosionSourceType.TNT);
        c.assertTrue(w.getBlockState(tile)==state && w.getEntitiesByClass(ItemEntity.class,new Box(tile).expand(6),e->true).isEmpty(),
            "explosion affected the projection or produced loot");
        p.refreshPositionAndAngles(home.getX()+29.5,home.getY()+1,home.getZ()+.5,0,0);
        c.runAtTick(3,()->{
            c.assertTrue(m.isRemoved() && !Projection.protectedAt(w,tile) && w.getBlockState(tile).isAir(),"leaving did not remove the court");
            c.assertTrue(w.getEntitiesByClass(ItemEntity.class,new Box(home).expand(34),e->e.getStack().isOf(Hongyuan.BLADE)
                || e.getStack().isOf(Hongyuan.BRIDLE)).isEmpty(),"leaving paid out rewards");
            w.setBlockState(home.down(),Blocks.AIR.getDefaultState());c.complete();
        });
    }
}

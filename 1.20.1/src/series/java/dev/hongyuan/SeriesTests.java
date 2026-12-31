package dev.hongyuan;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.*;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.inventory.CraftingInventory;
import net.minecraft.item.*;
import net.minecraft.network.message.MessageType;
import net.minecraft.network.message.SignedMessage;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.recipe.RecipeType;
import net.minecraft.registry.Registries;
import net.minecraft.test.*;
import net.minecraft.util.Identifier;
import net.minecraft.util.collection.DefaultedList;

/** Optional black-box tests, run only when the other five production mods are present. */
public class SeriesTests implements FabricGameTest {
    private static Item item(String id){
        var result=Registries.ITEM.get(new Identifier(id));
        if(result==Items.AIR)throw new IllegalArgumentException("Missing item "+id);
        return result;
    }

    private static MobEntity mob(TestContext c,String id,int x){
        c.setBlockState(x,0,3,Blocks.STONE);
        var entity=(MobEntity)c.spawnEntity(Registries.ENTITY_TYPE.get(new Identifier(id)),x,1,3);
        c.assertTrue(Registries.ENTITY_TYPE.getId(entity.getType()).toString().equals(id) && entity.getHealth()>0,id);
        entity.setAiDisabled(true);
        return entity;
    }

    @GameTest(templateName=EMPTY_STRUCTURE,batchId="series-crafting")
    public void recipes(TestContext c){
        var manager=c.getWorld().getRecipeManager();
        for(String id:new String[]{"starblades:three_thousand_worlds","starblades:golden_chain","starblades:di_hui_star_blade",
                "starblades:tian_sha_star_blade","starblades:renketsuen_sheath","callisto:ring_finger_body_pie_artwork",
                "oraclearsenal:prescript_pager","oraclearsenal:rien_mask","valencina:duel","hongyuan:mirror"}){
            c.assertTrue(manager.get(new Identifier(id)).isPresent(),"Missing recipe "+id);
        }
        c.assertTrue(manager.values().stream().filter(r->r.getId().getNamespace().equals("hongyuan")).count()==1,"Only the mirror should be craftable");
        c.complete();
    }

    @GameTest(templateName=EMPTY_STRUCTURE,batchId="series-starblades")
    public void starbladesRemainders(TestContext c){
        var world=c.getWorld();
        var manager=world.getRecipeManager();
        var p=c.createMockCreativeServerPlayerInWorld();
        var slots=DefaultedList.ofSize(9,ItemStack.EMPTY);
        slots.set(0,new ItemStack(item("starblades:golden_chain")));
        slots.set(1,new ItemStack(item("starblades:di_hui_star_blade")));
        slots.get(1).getOrCreateNbt().putInt("fixture",77);
        for (String name : new String[]{"renketsuen_sheath","three_thousand_worlds"}){
            boolean awakened=name.equals("three_thousand_worlds");
            if (awakened) slots.set(2,new ItemStack(item("starblades:tian_sha_star_blade")));
            var input=new CraftingInventory(p.playerScreenHandler,3,3,slots);
            var recipe=manager.getFirstMatch(RecipeType.CRAFTING,input,world).orElseThrow();
            c.assertTrue(recipe.craft(input,world.getRegistryManager()).isOf(item("starblades:"+name)),"Wrong special recipe");
            var rem=recipe.getRemainder(input);
            c.assertTrue(rem.get(0).isEmpty() && ItemStack.areEqual(rem.get(1),slots.get(1)) &&
                    ItemStack.areEqual(rem.get(2),slots.get(2)) && rem.get(1)!=slots.get(1),"Lost blade NBT or duplicated the chain");
        }
        c.complete();
    }

    @GameTest(templateName=EMPTY_STRUCTURE,batchId="series-callisto")
    public void axeSmash(TestContext c){
        var p=c.createMockCreativeServerPlayerInWorld();
        var hat=item("callisto:callisto_hat");
        for(int trial=0;trial<3;trial++){
            var target=mob(c,"callisto:callisto",2+trial*2);
            c.assertTrue(target.getEquippedStack(EquipmentSlot.HEAD).isOf(hat),"No hat on spawn");
            p.equipStack(EquipmentSlot.MAINHAND,new ItemStack(trial==1?Items.DIAMOND_SWORD:Items.DIAMOND_AXE));
            p.setOnGround(trial==0);
            p.fallDistance=trial==0?0:3;
            c.assertTrue(target.damage(p.getDamageSources().playerAttack(p),4),"Attack was rejected");
            c.assertTrue(target.getEquippedStack(EquipmentSlot.HEAD).isEmpty()==(trial==2),"Hat check "+trial);
        }
        c.complete();
    }

    @GameTest(templateName=EMPTY_STRUCTURE,batchId="series-matthias")
    public void matthiasVariants(TestContext c){
        var sealed=mob(c,"laevatein:matthias",2);
        var released=mob(c,"laevatein:matthias_released",5);
        c.runAtTick(4,()->{
            for (var m:new MobEntity[]{sealed,released}){
                var stack=m.getMainHandStack();
                c.assertTrue(stack.isOf(item("laevatein:laevatein")),"Missing Laevatein");
                var save=ItemStack.fromNbt(stack.writeNbt(new NbtCompound()));
                var state=save.getSubNbt("laevatein");
                c.assertTrue(state!=null && state.contains("mode") && state.contains("shell_stage") &&
                        state.getInt("shell_stage")== (m==sealed?3:0),"Wrong sword state "+state);
            }
            c.complete();
        });
    }

    @GameTest(templateName=EMPTY_STRUCTURE,batchId="series-rien")
    public void rienEquipmentAndSave(TestContext c){
        var m=mob(c,"oraclearsenal:rien",3);
        c.assertTrue(m.getMainHandStack().isOf(item("oraclearsenal:twin_serpent_staff")),"Missing twin serpent staff");
        var mask=new ItemStack(item("oraclearsenal:rien_mask"));
        c.assertTrue(mask.getMaxDamage()==132 && MobEntity.getPreferredEquipmentSlot(mask)==EquipmentSlot.HEAD,"Incorrect mask stats");
        var p=c.createMockCreativeServerPlayerInWorld();
        var saved=p.writeNbt(new NbtCompound());
        saved.putInt("oraclearsenal_prescript_count",2);
        saved.putLong("oraclearsenal_crescendo_ready_epoch_ms",777777L);
        p.readNbt(saved);
        var again=p.writeNbt(new NbtCompound());
        c.assertTrue(again.getInt("oraclearsenal_prescript_count")==2 &&
                again.getLong("oraclearsenal_crescendo_ready_epoch_ms")==777777L,"Lost cooldown or prescripts");
        c.complete();
    }

    @GameTest(templateName=EMPTY_STRUCTURE,batchId="series-valencina")
    public void valencinaEquipment(TestContext c){
        var m=mob(c,"valencina:valencina",3);
        c.assertTrue(m.getEquippedStack(EquipmentSlot.HEAD).isOf(item("valencina:valencina_hat")),"Duelist spawned without hat");
        c.assertTrue(m.getMainHandStack().isEmpty() && m.getOffHandStack().isEmpty(),"Duelist should sheath blades until combat");
        for(String id:new String[]{"palermo_straight","palermo_curved","duel"})
            c.assertTrue(!item("valencina:"+id).getDefaultStack().isEmpty(),"Missing "+id);
        c.complete();
    }
    @GameTest(templateName=EMPTY_STRUCTURE,batchId="series-burn")
    public void burningBladeImpact(TestContext c){
        var p=c.createMockCreativeServerPlayerInWorld();
        var w=c.getWorld();
        var victim=c.spawnEntity(EntityType.HUSK,4,1,3);
        victim.setAiDisabled(true);
        var key=net.minecraft.registry.RegistryKey.of(net.minecraft.registry.RegistryKeys.DAMAGE_TYPE,
            new Identifier("laevatein:burning_blade"));
        var type=w.getRegistryManager().get(net.minecraft.registry.RegistryKeys.DAMAGE_TYPE).entryOf(key);
        var fire=new net.minecraft.entity.damage.DamageSource(type,p,p);
        victim.setVelocity(net.minecraft.util.math.Vec3d.ZERO);
        c.assertTrue(victim.damage(fire,2) && victim.getHealth()<victim.getMaxHealth(),"Blade did not hurt the target");
        c.assertTrue(victim.getVelocity().lengthSquared()<1e-9,"Attached blade moved the target");
        victim.timeUntilRegen=0;
        c.assertTrue(victim.damage(p.getDamageSources().playerAttack(p),2) && victim.getVelocity().lengthSquared()>0,
            "Regular melee lost its knockback");
        c.complete();
    }

    // Optional integration tests use the regular server chat listener and the same
    // item-validated button handler as the C2S receiver. No dependencies in the base mod.
    private static void chat(ServerPlayerEntity player, String message) {
        ServerMessageEvents.CHAT_MESSAGE.invoker().onChatMessage(
                SignedMessage.ofUnsigned(player.getUuid(), message), player, MessageType.params(MessageType.CHAT,player));
    }

    private static int callistosNear(ServerPlayerEntity player) {
        return player.getServerWorld().getEntitiesByClass(MobEntity.class,
                player.getBoundingBox().expand(12), entity -> entity.isAlive()
                        && Registries.ENTITY_TYPE.getId(entity.getType()).toString().equals("callisto:callisto")).size();
    }

    @GameTest(templateName=EMPTY_STRUCTURE,batchId="series-chat")
    public void chatSummonSwitches(TestContext c) throws Exception {
        var handler=Class.forName("com.miseru.starblades.BladePackets")
                .getDeclaredMethod("handleChatSetting",ServerPlayerEntity.class,int.class);
        handler.setAccessible(true);
        var switches=Class.forName("com.miseru.starblades.data.ChatSummon");
        var status=switches.getMethod("status");
        var callisto=switches.getField("CALLISTO").get(null);
        var matthias=switches.getField("MATTHIAS").get(null);
        int startC=(int)status.invoke(callisto), startM=(int)status.invoke(matthias);
        c.assertTrue(startC>=0 && startM>=0,"Missing optional summon controls");
        var pendingField=Class.forName("com.laevatein.combat.MatthiasRevengeProtocol").getDeclaredField("PENDING");
        pendingField.setAccessible(true);
        var pending=(java.util.Map<?,?>)pendingField.get(null);
        var p=c.createMockCreativeServerPlayerInWorld();
        var world=c.getWorld();
        var server=world.getServer();
        var difficulty=world.getDifficulty();
        var centre=c.getAbsolutePos(new BlockPos(4,60,4));
        var floor=new java.util.HashMap<BlockPos,net.minecraft.block.BlockState>();
        var control=new ItemStack(item("starblades:spider_nest_suffering"));
        try {
            for(int x=-7;x<=7;x++)for(int z=-7;z<=7;z++){
                var spot=centre.add(x,-1,z);
                floor.put(spot,world.getBlockState(spot));
                world.setBlockState(spot,Blocks.STONE.getDefaultState());
            }
            if(difficulty==net.minecraft.world.Difficulty.PEACEFUL)server.setDifficulty(net.minecraft.world.Difficulty.NORMAL,true);
            p.refreshPositionAndAngles(centre.getX()+.5,centre.getY(),centre.getZ()+.5,0,0);
            p.setStackInHand(Hand.MAIN_HAND,control);
            var mserver=world.getServer();
            chat(p,"马蒂亚斯");
            c.assertTrue(pending.containsKey(mserver)==(startM==1),"Server-start setting was not applied");
            handler.invoke(null,p,50); // cancel any pending warning
            handler.invoke(null,p,49);
            handler.invoke(null,p,51);
            p.setStackInHand(Hand.MAIN_HAND,ItemStack.EMPTY);
            handler.invoke(null,p,48);
            handler.invoke(null,p,50);
            c.assertTrue((int)status.invoke(callisto)==1 && (int)status.invoke(matthias)==1,"Settings changed without the item");
            p.setStackInHand(Hand.OFF_HAND,control);
            handler.invoke(null,p,48);
            handler.invoke(null,p,48);
            c.assertTrue((int)status.invoke(callisto)==0 && (int)status.invoke(matthias)==1,"Callisto did not disable independently");
            var file=net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("starblades-spider-nest-damage.json");
            var saved=com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(file)).getAsJsonObject();
            c.assertTrue(!saved.get("callisto_chat_summon").getAsBoolean() && saved.get("matthias_chat_summon").getAsBoolean(),
                    "Chat flags not saved independently");
            chat(p,"A+");
            c.assertTrue(callistosNear(p)==0,"Disabled art grade spawned Callisto");
            chat(p,"马蒂亚斯");
            c.assertTrue(pending.containsKey(mserver),"Enabled Matthias did not queue");
            handler.invoke(null,p,50);
            c.assertFalse(pending.containsKey(mserver),"Warning survived disabling");
            chat(p,"马蒂亚斯");
            c.assertFalse(pending.containsKey(mserver),"Disabled Matthias still queues");
            handler.invoke(null,p,49);
            chat(p,"B+");
            c.assertTrue(callistosNear(p)==1 && (int)status.invoke(matthias)==0,"Callisto did not re-enable independently");
            handler.invoke(null,p,48);
            c.assertTrue(callistosNear(p)==1,"Turning off a summon erased a live entity");
            var npc=mob(c,"laevatein:matthias",2);
            c.assertTrue(npc.isAlive(),"Manual spawn blocked");
            npc.discard();
            handler.invoke(null,p,51);
            chat(p,"马蒂亚斯");
            c.assertTrue(pending.containsKey(mserver),"Cancelling a warning charged a cooldown");
        } finally {
            p.setStackInHand(Hand.MAIN_HAND,control);
            handler.invoke(null,p,50);
            handler.invoke(null,p,48+startC);
            handler.invoke(null,p,50+startM);
            if (world.getDifficulty()!=difficulty)server.setDifficulty(difficulty,true);
            for (var npc:world.getEntitiesByClass(MobEntity.class,new Box(centre).expand(12),entity ->
                    Registries.ENTITY_TYPE.getId(entity.getType()).toString().equals("callisto:callisto")))npc.discard();
            floor.forEach((pos,state)->world.setBlockState(pos,state));
        }
        c.complete();
    }
}

package dev.hongyuan;

import com.mojang.brigadier.Command;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.entity.*;
import net.minecraft.item.*;
import net.minecraft.registry.*;
import net.minecraft.server.command.CommandManager;
import net.minecraft.text.Text;
import net.minecraft.util.*;

public final class Hongyuan implements ModInitializer {
    public static final String MOD="hongyuan";
    public static Identifier id(String path){return Identifier.of(MOD,path);}
    public static final EntityType<Retainer> RETAINER = Registry.register(Registries.ENTITY_TYPE,id("black_beast"),
        EntityType.Builder.create(Retainer::new,SpawnGroup.CREATURE).dimensions(.62f,1.86f)
            .maxTrackingRange(10).trackingTickInterval(1).build(null));
    public static final EntityType<Monarch> MONARCH = Registry.register(Registries.ENTITY_TYPE,id("monarch"),
        EntityType.Builder.create(Monarch::new,SpawnGroup.CREATURE).dimensions(.6f,1.86f)
            .maxTrackingRange(10).trackingTickInterval(1).build(null));
    public static final net.minecraft.registry.entry.RegistryEntry<net.minecraft.entity.effect.StatusEffect> VENOM=Registry.registerReference(Registries.STATUS_EFFECT,id("venom"),new Venom());
    public static final Item BLADE=add("blade",new Regalia.Blade());
    public static final Item BLOOD_MIRROR=add("blood_mirror",new Regalia.Mirror());
    public static final Item MIRROR=add("mirror",new Regalia.Mirror());
    public static final Item BRIDLE=add("bridle",new Regalia.Bridle());
    public static final Item ROBE=add("robe",new ArmorItem(ArmorMaterials.NETHERITE,ArmorItem.Type.CHESTPLATE,
        new Item.Settings().maxCount(1).fireproof().rarity(Rarity.EPIC)));
    public static final Item EGG=add("monarch_spawn_egg",new SpawnEggItem(MONARCH,0x191523,0xd32142,new Item.Settings()));
    public static final Item[] PINS = new Item[Beast.ALL.length];
    static {
        for(Beast b:Beast.ROSTER) PINS[b.ordinal()]=add(b.key()+"_pin",new Regalia.Pin(b));
    }
    static Item add(String name,Item item){return Registry.register(Registries.ITEM,id(name),item);}

    @Override public void onInitialize(){
        FabricDefaultAttributeRegistry.register(RETAINER,Retainer.attributes());
        FabricDefaultAttributeRegistry.register(MONARCH,Monarch.attributes());
        Signal.register();
        Projection.register();
        Sounds.register();
        Registry.register(Registries.ITEM_GROUP,id("court"),FabricItemGroup.builder().displayName(Text.translatable("itemGroup.hongyuan.court"))
            .icon(()->new ItemStack(BLADE)).entries((context,entries)->{
                entries.add(MIRROR); entries.add(BLOOD_MIRROR); entries.add(BLADE); entries.add(BRIDLE); entries.add(ROBE);
                entries.add(EGG);
            }).build());
        ServerTickEvents.END_SERVER_TICK.register(server->{
            for(var p:server.getPlayerManager().getPlayerList()) if (p.isAlive()) Orders.get(p).tick(p);
        });
        ServerLivingEntityEvents.ALLOW_DAMAGE.register(Orders::allowDamage);
        ServerLivingEntityEvents.ALLOW_DEATH.register(Orders::allowDeath);
        ServerLivingEntityEvents.AFTER_DEATH.register((entity,source)->{
            if(entity instanceof Bearer)Orders.get(entity).dismiss(entity,null);
            if(entity instanceof Monarch lord)Projection.defeated(lord,source);
            if(entity instanceof net.minecraft.server.network.ServerPlayerEntity p)
                Projection.leave((net.minecraft.server.world.ServerWorld)p.getWorld(),p.getUuid());
        });
        ServerEntityEvents.ENTITY_UNLOAD.register((entity,world)->{
            if(entity instanceof Retainer r && r.getRemovalReason()==Entity.RemovalReason.UNLOADED_TO_CHUNK)
                r.preserveOnUnload();
        });
        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player,origin,destination)->{
            Orders.get(player).retireFrom(player,origin,null);
            Projection.leave(origin,player.getUuid());
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler,server)->{
            Arena.release(handler.player);
            Projection.leave((net.minecraft.server.world.ServerWorld)handler.player.getWorld(),handler.player.getUuid());
        });
        ServerPlayerEvents.COPY_FROM.register((old,p,alive)->Orders.get(p).copy(Orders.get(old),alive));
        CommandRegistrationCallback.EVENT.register((dispatcher,registry,environment)->dispatcher.register(
            CommandManager.literal("hongyuan")
                .then(CommandManager.literal("kit").requires(s->s.hasPermissionLevel(2)).executes(c->{
                    var p=c.getSource().getPlayerOrThrow();
                    for(Item item:new Item[]{MIRROR,BLOOD_MIRROR,BLADE,BRIDLE,ROBE,EGG})p.getInventory().offerOrDrop(new ItemStack(item));
                    return Command.SINGLE_SUCCESS;
                }))
                .then(CommandManager.literal("dismiss").executes(c->{
                    var p=c.getSource().getPlayerOrThrow(); Orders.get(p).recall(p);return 1;
                }))
                .then(CommandManager.literal("status").executes(c->{
                    var p=c.getSource().getPlayerOrThrow(); Orders.get(p).describe(p);return 1;
                }))
        ));
    }
}


package dev.hongyuan;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.block.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.option.Perspective;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.entity.*;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.mob.HuskEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.resource.DataConfiguration;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.*;
import net.minecraft.world.gen.*;
import net.minecraft.world.level.LevelInfo;
import java.util.function.Consumer;

// Development-only in-process integration test, never a release entrypoint.
public class Rehearsal implements ClientModInitializer {
    boolean started; int frame,timeout;
    private static final String SCENARIO=System.getProperty("hongyuan.scenario","catalog");
    private net.minecraft.client.util.SkinTextures original;
    static void log(String s){System.out.println("[COURT-QA] "+s);}
    static void server(MinecraftClient m,Consumer<ServerPlayerEntity> action){
        var server=m.getServer();var id=m.player.getUuid();
        server.execute(()->{var p=server.getPlayerManager().getPlayer(id);if(p!=null)action.accept(p);});
    }
    static void shot(MinecraftClient m,String n){
        ScreenshotRecorder.saveScreenshot(m.runDirectory,SCENARIO+"-"+n+".png",m.getFramebuffer(),msg->log("shot "+n));
    }
    static void key(KeyBinding key){ KeyBinding.onKeyPressed(key.getDefaultKey()); }
    static void switchSkillKey(MinecraftClient m){
        for(var binding:m.options.allKeys)if(binding.getTranslationKey().equals("key.hongyuan.switch_skill")){
            key(binding);return;
        }
        throw new IllegalStateException("Missing skill key");
    }
    static void setup(ServerPlayerEntity p){
        var w=p.getServerWorld();w.setTimeOfDay(11320);
        w.getGameRules().get(GameRules.DO_MOB_SPAWNING).set(false,w.getServer());
        w.getGameRules().get(GameRules.DO_DAYLIGHT_CYCLE).set(false,w.getServer());
        w.getGameRules().get(GameRules.DO_WEATHER_CYCLE).set(false,w.getServer());
        new Backdrop(w).draw();
        p.teleport(w,.5,80,.5,0,3);
        p.getInventory().setStack(0,new ItemStack(Hongyuan.BLADE));
        for(int i=0;i<5;i++)if(Hongyuan.PINS[i]!=null)p.getInventory().setStack(1+i,new ItemStack(Hongyuan.PINS[i]));
        p.equipStack(EquipmentSlot.CHEST,new ItemStack(Hongyuan.ROBE));
        p.getInventory().setStack(7,new ItemStack(Hongyuan.EGG));
        p.currentScreenHandler.sendContentUpdates();log("setup complete");
    }
    static HuskEntity enemy(ServerPlayerEntity p){
        var w=p.getServerWorld();
        HuskEntity e=EntityType.HUSK.create(w);
        e.setPosition(.5,80,8.5);e.setAiDisabled(true);e.setPersistent();
        e.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH).setBaseValue(1000);
        e.getAttributeInstance(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE).setBaseValue(1);
        e.setHealth(1000);w.spawnEntity(e);return e;
    }
    static void end(MinecraftClient m) {
        Film.finish();
        log("finished");
        m.world.disconnect();
        m.disconnect();
        m.scheduleStop();
    }
    private void wardrobe(MinecraftClient m,int t){
        switch(t){
            case 3 -> server(m,p->{
                setup(p);
                p.teleport(p.getServerWorld(),.5,80,.5,18,6);
                p.equipStack(EquipmentSlot.CHEST,ItemStack.EMPTY);
            });
            case 36 -> {
                m.options.setPerspective(Perspective.THIRD_PERSON_FRONT);
                m.options.getFov().setValue(45);
                m.options.hudHidden=true;
            }
            case 67 -> {
                original=m.player.getSkinTextures();
                log("original skin "+original.texture()+" "+original.model());
                shot(m,"before");
            }
            case 72 -> server(m,p->p.equipStack(EquipmentSlot.CHEST,new ItemStack(Hongyuan.ROBE)));
            case 91 -> {
                log("worn "+m.player.getEquippedStack(EquipmentSlot.CHEST)+" skin equals original "+original.equals(m.player.getSkinTextures()));
                shot(m,"worn");
            }
            case 95 -> {m.options.setPerspective(Perspective.THIRD_PERSON_BACK);m.player.setPitch(8);}
            case 111 -> shot(m,"back");
            case 118 -> {
                m.options.setPerspective(Perspective.FIRST_PERSON);m.options.getFov().setValue(70);
                m.options.hudHidden=false;
                server(m,p->{p.getInventory().selectedSlot=0;p.getInventory().setStack(0,ItemStack.EMPTY);});
            }
            case 134 -> shot(m,"hand");
            case 141 -> {
                m.options.setPerspective(Perspective.THIRD_PERSON_FRONT);
                m.options.getFov().setValue(45);m.options.hudHidden=true;m.player.setPitch(6);
                server(m,p->{
                    p.getInventory().setStack(0,new ItemStack(Hongyuan.BLADE));
                    p.equipStack(EquipmentSlot.CHEST,ItemStack.EMPTY);
                });
            }
            case 164 -> {log("removed "+m.player.getEquippedStack(EquipmentSlot.CHEST)+" skin equals original "+original.equals(m.player.getSkinTextures()));shot(m,"after");}
            case 185 -> end(m);
        }
    }
    private static void point(Retainer r,float yaw){
        if(r==null)return;
        r.setYaw(yaw);r.setHeadYaw(yaw);r.setBodyYaw(yaw);
    }
    static void lens(MinecraftClient m,float yaw,float pitch,int fov){
        m.player.setYaw(yaw);m.player.setPitch(pitch);m.options.getFov().setValue(fov);
    }
    private void catalog(MinecraftClient m,int t){
        switch(t){
            case 3 -> server(m,p->{
                setup(p);
                p.getInventory().setStack(0,ItemStack.EMPTY);
                p.teleport(p.getServerWorld(),.5,80,.5,0,6);
                var r=Orders.get(p).summon(p,Beast.HARE,false);
                if(r!=null){
                    r.reserve(p.getWorld().getTime()+500,p.getWorld().getTime()+500);r.setAiDisabled(true);
                    r.refreshPositionAndAngles(.5,80,5.2,180,0);point(r,180);
                }
            });
            case 33 -> {m.options.hudHidden=true;m.options.setPerspective(Perspective.FIRST_PERSON);lens(m,0,6,35);}
            case 62 -> shot(m,"front");
            case 67 -> {lens(m,0,1,30);server(m,p->p.teleport(p.getServerWorld(),.5,80,2.4,0,1));}
            case 82 -> shot(m,"eye");
            case 86 -> server(m,p->{
                p.teleport(p.getServerWorld(),4,80,1.7,45,6);point(Orders.get(p).find(p,Beast.HARE),180);
            });
            case 90 -> lens(m,45,6,36);
            case 104 -> shot(m,"profile");
            case 108 -> server(m,p->p.teleport(p.getServerWorld(),.5,80,10,180,6));
            case 121 -> shot(m,"back");
            case 124 -> {lens(m,90,1,45);server(m,p->{
                p.teleport(p.getServerWorld(),6.15,80,5.2,90,1);
                var r=Orders.get(p).find(p,Beast.HARE);point(r,180);
                Signal.cue(r,Signal.Move.HARE_ART,r.getPos(),r.getPos().add(0,0,-3),56);
            });}
            case 131,143,149,157,171,175 -> shot(m,"art-"+t);
            case 182 -> {lens(m,0,5,35);server(m,p->{
                Orders.get(p).dismiss(p,null);
                p.teleport(p.getServerWorld(),.5,80,.5,0,5);
                var lord=Hongyuan.MONARCH.create(p.getServerWorld());
                lord.setAiDisabled(true);lord.refreshPositionAndAngles(.5,80,5.2,180,0);
                lord.setHeadYaw(180);lord.setBodyYaw(180);p.getServerWorld().spawnEntity(lord);
            });}
            case 202 -> shot(m,"npc");
            case 203 -> {lens(m,0,1,31);server(m,p->p.teleport(p.getServerWorld(),.5,80,2.33,0,1));}
            case 206 -> shot(m,"npc-eye");
            case 207 -> server(m,p->{
                for(var e:p.getServerWorld().getEntitiesByClass(Monarch.class,p.getBoundingBox().expand(11),x->true))e.discard();
                Orders.get(p).dismiss(p,null);
                p.getInventory().setStack(0,new ItemStack(Hongyuan.BLADE));
                p.teleport(p.getServerWorld(),.5,80,.5,15,9);
            });
            case 216 -> {m.options.setPerspective(Perspective.THIRD_PERSON_FRONT);lens(m,10,1,49);}
            case 226 -> shot(m,"lord");
            case 229 -> key(m.options.attackKey);
            case 234,238 -> shot(m,"swing-"+t);
            case 245 -> {m.options.setPerspective(Perspective.FIRST_PERSON);m.options.hudHidden=false;lens(m,0,4,70);}
            case 260 -> shot(m,"palm");
            case 268 -> {m.options.setPerspective(Perspective.THIRD_PERSON_BACK);m.options.hudHidden=true;lens(m,0,13,52);}
            case 281 -> shot(m,"train");
            case 288 -> end(m);
        }
    }
    private final int captureEvery=Integer.getInteger("hongyuan.capture",4);
    private HuskEntity foe;
    private Monarch companion;
    private Retainer escort;
    private net.minecraft.client.sound.SoundInstance trackedLine;
    private void track(MinecraftClient m){
        m.getSoundManager().registerListener((instance,weighted,length)->{
            if(!instance.getId().getNamespace().equals(Hongyuan.MOD))return;
            log("AUDIO "+frame+" "+instance.getId().getPath()+" "+instance.getVolume()+" "+instance.getPitch());
            if(instance instanceof net.minecraft.client.sound.EntityTrackingSoundInstance)trackedLine=instance;
        });
        m.options.getEnableVsync().setValue(false);
    }
    private void mark(MinecraftClient m,int t){
        boolean filming=dev.hongyuan.client.DanceCamera.filming();
        log("VIEW "+t+" "+filming+" "+m.options.getPerspective());
        server(m,p->{
            var r=Orders.get(p).find(p,Beast.HARE);
            log("STATE "+t+" hp "+p.getHealth()+" mode "+Regalia.scan(p)+" atk "+Orders.get(p).busy()+
                " hare "+(r==null?"-":r.getHealth()+"/"+r.remaining())+" foe "+(foe==null?"-":foe.getHealth())+
                " npc "+(companion==null?"-":Orders.get(companion).busy())+
                " frozen "+(foe!=null&&Arena.frozen(foe)));
        });
    }
    // One take for the complete hare duet; a second order checks that switching
    // perspective during the serpent's opening also opts out of the joint shot.
    private void duetCamera(MinecraftClient m,int t){
        if(t==2)track(m);
        dev.hongyuan.client.TakeLog.sample(m,t);
        if(t>=40 && t<=Film.LAST)Film.save(m,t);
        if(t>=48 && t<=209 || t>=362 && t<=510){
            var cam=m.gameRenderer.getCamera();
            log("CAM "+t+" "+dev.hongyuan.client.DanceCamera.filming()+" "+m.options.getPerspective()+" "+cam.getPos());
        }
        switch(t){
            case 3->server(m,p->{setup(p);foe=enemy(p);});
            case 24->{m.options.setPerspective(Perspective.FIRST_PERSON);m.options.hudHidden=false;lens(m,0,4,70);}
            case 29,346->server(m,p->{
                var o=Orders.get(p);o.recall(p);
                p.teleport(p.getServerWorld(),.5,80,1.5,0,4);
                foe.requestTeleport(.5,80,8.5);
                var r=o.summon(p,t==29?Beast.HARE:Beast.SERPENT,false);
                long after=p.getWorld().getTime()+60;
                r.reserve(after,after);
            });
            case 58,370->server(m,p->{
                var kind=t==58?Beast.HARE:Beast.SERPENT;
                if(!Orders.get(p).begin(p,Orders.Skill.PATH,kind,foe))throw new IllegalStateException("duet refused "+kind);
                log("command "+t+" "+kind);
            });
            case 75,105,126,185,203,400,490->mark(m,t);
            case 418->shot(m,"serpent");
            case 442->m.options.setPerspective(Perspective.THIRD_PERSON_BACK);
            case 512->end(m);
        }
    }
    private void review(MinecraftClient m,int t){
        dev.hongyuan.client.TakeLog.sample(m,t);
        if(t==2)track(m);
        if(t>=40&&t<=942&&SCENARIO.equals("film"))Film.save(m,t);
        else if(t>=40&&t<=942&&captureEvery>0&&t%captureEvery==0)
            ScreenshotRecorder.saveScreenshot(m.runDirectory,SCENARIO+"-"+String.format("%04d",t)+".png",m.getFramebuffer(),msg->{});
        switch(t){
            case 3 -> server(m,p->{
                setup(p);
                foe=enemy(p);foe.requestTeleport(.5,80,3.95);
            });
            case 28 -> {m.options.setPerspective(Perspective.FIRST_PERSON);m.options.hudHidden=false;lens(m,0,5,70);}
            case 43 -> m.setScreen(new InventoryScreen(m.player));
            case 52 -> {
                if(m.currentScreen instanceof InventoryScreen inv){
                    var slot=inv.getScreenHandler().getSlot(37);
                    log("inventory "+slot.getStack());
                    inv.mouseClicked((inv.width-176)/2+slot.x+8,(inv.height-166)/2+slot.y+8,1);
                }
            }
            case 64 -> {m.setScreen(null);lens(m,0,5,70);}
            case 72 -> {m.options.setPerspective(Perspective.THIRD_PERSON_BACK);m.options.hudHidden=true;lens(m,-10,9,47);}
            case 83,91,101 -> key(m.options.attackKey);
            case 115 -> {
                server(m,p->{foe.requestTeleport(.5,80,8.5);foe.setVelocity(0,0,0);});
                m.options.setPerspective(Perspective.THIRD_PERSON_FRONT);lens(m,-18,0,57);
            }
            case 128 -> key(m.options.useKey);
            case 151 -> {
                m.options.setPerspective(Perspective.FIRST_PERSON);lens(m,90,0,49);
                server(m,p->p.teleport(p.getServerWorld(),6.7,80,8.5,90,1));
            }
            case 198 -> lens(m,90,5,41);
            case 250 -> {
                m.options.setPerspective(Perspective.THIRD_PERSON_BACK);lens(m,90,10,53);
                server(m,p->p.teleport(p.getServerWorld(),4.55,80,8.5,90,10));
            }
            case 254 -> server(m,p->p.damage(p.getDamageSources().mobAttack(foe),10));
            case 262 -> {m.options.hudHidden=false;lens(m,90,7,58);}
            case 260 -> switchSkillKey(m);
            case 290,598 -> key(m.options.useKey);
            case 294 -> {
                m.options.hudHidden=true;m.options.setPerspective(Perspective.FIRST_PERSON);
                server(m,p->p.teleport(p.getServerWorld(),6.65,80,8.5,90,3));
                lens(m,90,3,51);
            }
            case 343 -> {m.options.hudHidden=false;lens(m,90,6,60);}
            case 438 -> {
                server(m,p->{
                    Orders.get(p).dismiss(p,null);
                    p.teleport(p.getServerWorld(),.5,80,1.25,0,6);
                });
                lens(m,0,6,60);
            }
            case 589 -> server(m,p->p.damage(p.getDamageSources().generic(),600));
            case 615 -> {
                m.options.hudHidden=true;lens(m,90,5,50);
                server(m,p->{
                    Orders.get(p).dismiss(p,null);p.clearStatusEffects();
                    p.teleport(p.getServerWorld(),7.2,80,5.5,90,5);
                    p.getInventory().setStack(0,ItemStack.EMPTY);
                    foe.requestTeleport(.5,80,8.5);
                    companion=Hongyuan.MONARCH.create(p.getServerWorld());
                    companion.refreshPositionAndAngles(.5,80,2.5,-90,0);
                    companion.setHeadYaw(-90);companion.setBodyYaw(-90);
                    companion.setAiDisabled(true);p.getServerWorld().spawnEntity(companion);
                });
            }
            case 642 -> server(m,p->companion.setAiDisabled(false));
            case 682 -> lens(m,79,3,53);
            case 765 -> lens(m,67,3,48);
            case 943 -> {
                m.options.hudHidden=false;
                server(m,p->{
                    if(companion!=null){Orders.get(companion).dismiss(companion,null);companion.discard();}
                    Orders.get(p).dismiss(p,null);
                    p.getInventory().setStack(0,new ItemStack(Hongyuan.BLADE));
                    p.teleport(p.getServerWorld(),.5,80,.5,0,5);
                });
            }
            case 951 -> server(m,p->log("interruption begin "+Orders.get(p).begin(p,Orders.Skill.PATH,null,foe)));
            case 956 -> log("camera before F5 "+dev.hongyuan.client.DanceCamera.filming());
            case 957 -> m.options.setPerspective(Perspective.THIRD_PERSON_BACK);
            case 962 -> {
                log("camera after F5 "+dev.hongyuan.client.DanceCamera.filming()+" "+m.options.getPerspective());
                server(m,p->p.getInventory().setStack(0,ItemStack.EMPTY));
            }
            case 968 -> server(m,p->log("cancelled "+(!Orders.get(p).busy()&&!Arena.frozen(foe))));
            // Check that a held slash does not mine the scenery. Confirm the same
            // instant-break target can still be mined after the blade is put away.
            case 979 -> {
                m.options.setPerspective(Perspective.FIRST_PERSON);lens(m,0,5,70);
                server(m,p->{
                    p.getInventory().setStack(0,new ItemStack(Hongyuan.BLADE));
                    p.getServerWorld().setBlockState(new BlockPos(0,81,2),Blocks.SLIME_BLOCK.getDefaultState());
                });
            }
            case 988,1008 -> {key(m.options.attackKey);m.options.attackKey.setPressed(true);}
            case 1000,1014 -> m.options.attackKey.setPressed(false);
            case 1001 -> server(m,p->{
                log("held attack preserved block "+p.getServerWorld().getBlockState(new BlockPos(0,81,2)).isOf(Blocks.SLIME_BLOCK));
                p.getInventory().setStack(0,ItemStack.EMPTY);
            });
            case 1016 -> server(m,p->log("normal mining restored "+p.getServerWorld().isAir(new BlockPos(0,81,2))));
            // Cross two loaded court chunks with the real integrated-server player after filming.
            case 1020 -> server(m,p->{
                if(foe!=null){foe.discard();foe=null;}
                p.teleport(p.getServerWorld(),-9,80,3.5,0,2);
                escort=Orders.get(p).summon(p,Beast.HORSE,false);
                if(escort==null)throw new IllegalStateException("escort did not appear");
            });
            case 1037 -> server(m,p->{
                p.teleport(p.getServerWorld(),9,80,3.5,0,2);
                log("before crossing "+escort.distanceTo(p));
            });
            case 1050 -> server(m,p->{
                boolean returned=Orders.get(p).find(p,Beast.HORSE)==escort && escort.distanceTo(p)<4;
                log("same escort returned "+returned+" distance="+escort.distanceTo(p));
                if(!returned)throw new IllegalStateException("escort fell behind the owner");
            });
            case 1056 -> end(m);
        }
        if(t%20==0||t==248||t==428||t==573||t==591)mark(m,t);
    }
    private static void angle(MinecraftClient m,double x,double z,float y,float tilt,int zoom){
        m.options.setPerspective(Perspective.FIRST_PERSON);
        m.options.hudHidden=true;
        lens(m,y,tilt,zoom);
        server(m,p->p.teleport(p.getServerWorld(),x,80,z,y,tilt));
    }
    private static void pin(MinecraftClient m,Beast kind){
        if(!(m.currentScreen instanceof InventoryScreen inv))throw new IllegalStateException("Inventory closed");
        var slot=inv.getScreenHandler().getSlot(37+kind.ordinal());
        log("slot "+kind+" "+slot.getStack());
        inv.mouseClicked((inv.width-176)/2+slot.x+8,(inv.height-166)/2+slot.y+8,1);
    }
    private void portrait(ServerPlayerEntity p,Beast b){
        var r=Orders.get(p).summon(p,b,false);
        r.reserve(p.getWorld().getTime()+200,p.getWorld().getTime()+200);r.setAiDisabled(true);
        r.refreshPositionAndAngles(.5,80,5.35,180,0);point(r,180);
    }
    private void flock(MinecraftClient m,int t){
        dev.hongyuan.client.TakeLog.sample(m,t);
        if(t==2)track(m);
        if(t>=40&&t<=Film.LAST)Film.save(m,t);
        switch(t){
            case 3->server(m,p->{
                setup(p);
                // Exercise the two-mode UI with an incomplete inventory in the full build.
                p.getInventory().setStack(2,ItemStack.EMPTY);
                p.getInventory().setStack(3,ItemStack.EMPTY);
                p.currentScreenHandler.sendContentUpdates();
            });
            case 37->server(m,p->portrait(p,Beast.ROOSTER));
            case 29->angle(m,.5,.51,0,4,35);
            case 60->angle(m,4.55,3.01,60,4,37);
            case 82->angle(m,3.42,9.35,144,4,36);
            case 101->{
                angle(m,.5,1.23,0,5,57);
                m.setScreen(new InventoryScreen(m.player));
            }
            case 106->pin(m,Beast.ROOSTER);
            case 111->{
                m.setScreen(null);
                m.options.setPerspective(Perspective.THIRD_PERSON_BACK);
                lens(m,0,6,52);
                server(m,p->{
                    Orders.get(p).find(p,Beast.ROOSTER).setAiDisabled(false);
                    foe=enemy(p);
                });
            }
            case 116,649,1020->key(m.options.useKey);
            case 135->angle(m,5.58,5.59,90,4,44);
            case 158->angle(m,6.32,6.69,90,3,47);
            case 176->angle(m,7.14,8.5,90,2,47);
            case 239,328->angle(m,6.54,8.5,90,4,45);
            case 279->angle(m,5.65,10.14,108,5,47);
            case 398->{
                angle(m,6.74,8.5,90,5,51);m.options.hudHidden=false;
            }
            case 403,635,808->switchSkillKey(m);
            case 427,832->key(m.options.useKey);
            case 430->{
                m.options.hudHidden=true;
                angle(m,6.54,8.5,90,4,47);
            }
            case 469->angle(m,6.91,8.5,90,4,51);
            case 529,868->m.options.hudHidden=false;
            case 613->m.options.hudHidden=true;
            case 616->{
                angle(m,.5,1.35,0,6,52);m.options.hudHidden=false;
                m.setScreen(new InventoryScreen(m.player));
            }
            case 622->pin(m,Beast.RAM);
            case 628->m.setScreen(null);
            case 645->{
                m.options.setPerspective(Perspective.THIRD_PERSON_BACK);lens(m,0,8,52);
            }
            case 667->{
                angle(m,8.45,3.86,89,5,51);
                server(m,p->foe.extinguish());
            }
            case 675->angle(m,6.5,8.5,90,6,45);
            case 701->angle(m,5.76,8.5,90,6,44);
            case 744->angle(m,5.93,6.94,74,7,45);
            case 793->{
                angle(m,6.36,8.5,90,4,51);
                m.options.hudHidden=false;
            }
            case 835->angle(m,6.34,8.5,90,5,46);
            case 950->{
                angle(m,.5,.51,0,7,31);
                server(m,p->{foe.discard();foe=null;portrait(p,Beast.RAM);});
            }
            case 975->angle(m,4.22,2.23,50,7,32);
            case 995->angle(m,3.42,9.35,144,8,31);
            case 1008->switchSkillKey(m);
            case 1014->{
                angle(m,.5,1.54,0,5,56);
                server(m,p->{
                    Orders.get(p).find(p,Beast.RAM).setAiDisabled(false);
                    foe=enemy(p);
                    var extra=enemy(p);extra.requestTeleport(-1.5,80,6.5);
                    var third=enemy(p);third.requestTeleport(2.7,80,7.05);
                    for(var l:java.util.List.of(foe,extra,third))l.getAttributeInstance(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE).setBaseValue(.37);
                });
            }
            case 1021->m.options.setPerspective(Perspective.THIRD_PERSON_BACK);
            case 1036->angle(m,8.67,7.67,90,6,51);
            case 1081->{
                m.options.setPerspective(Perspective.THIRD_PERSON_FRONT);lens(m,187,4,47);
                server(m,p->{
                    for(var h:p.getServerWorld().getEntitiesByClass(HuskEntity.class,p.getBoundingBox().expand(27),x->true))h.discard();
                    foe=null;p.teleport(p.getServerWorld(),1.26,80,5.55,180,3);
                    var r=Orders.get(p).find(p,Beast.RAM);
                    r.reserve(p.getWorld().getTime()+52,p.getWorld().getTime()+52);r.setAiDisabled(true);
                    r.refreshPositionAndAngles(-.65,80,5.84,180,0);point(r,180);
                });
            }
            case 1125->{end(m);return;}
        }
        if(t%10==0 || t==135 || t==665 || t==871){
            log("VIEW "+t+" "+dev.hongyuan.client.DanceCamera.filming()+" "+m.options.getPerspective());
            server(m,p->{
                var o=Orders.get(p);
                var a=o.find(p,Beast.ROOSTER);var b=o.find(p,Beast.RAM);
                var r=a==null?b:a;
                log("PAIR "+t+" pin="+Regalia.scan(p).selected()+" active="+(a!=null && b!=null?"BOTH":r==null?"-":r.kind())+
                    " score="+(r==null?"-":r.activeScore())+" hp="+(foe==null?"-":foe.getHealth())+
                    " frozen="+(foe!=null&&Arena.frozen(foe))+" cast="+o.busy()+" player="+p.getHealth());
            });
        }
    }
    // Descriptive stills from the live renderer. Keep the same lens and distance for each face.
    private void portraits(MinecraftClient m,int t){
        if(t==2)track(m);
        if(t==3)server(m,Rehearsal::setup);
        if(t==29){
            angle(m,.5,.8,0,10,70);m.options.hudHidden=false;
            key(m.options.hotbarKeys[2]);
        }
        if(t==45)shot(m,"rope-palm");
        if(t==47){m.options.setPerspective(Perspective.THIRD_PERSON_FRONT);lens(m,160,-6,47);m.options.hudHidden=true;}
        if(t==59)shot(m,"rope-front");
        if(t==61){angle(m,.5,1.23,0,4,60);m.options.hudHidden=false;m.setScreen(new InventoryScreen(m.player));}
        if(t==66)pin(m,Beast.SERPENT);
        if(t==71)shot(m,"rope-chosen");
        if(t==73){m.setScreen(null);key(m.options.hotbarKeys[0]);}
        if(t>=79 && t<79+Beast.ALL.length*56){
            Beast b=Beast.ALL[(t-79)/56];int f=(t-79)%56;
            switch(f){
                case 0->{
                    if(b==Beast.HORSE)angle(m,.5,-.92,6,8,42);
                    else if(b==Beast.SERPENT)angle(m,.5,.1,0,1,40);
                    else angle(m,.5,.43,0,6,b==Beast.ROOSTER?38:35);
                    server(m,p->portrait(p,b));
                }
                case 15->shot(m,b.key()+"-front");
                case 16->angle(m,.5,3.68,0,0,30);
                case 27->shot(m,b.key()+"-face");
                case 28->angle(m,4.32,2.13,50,b==Beast.SERPENT?1:6,b==Beast.SERPENT?43:38);
                case 40->shot(m,b.key()+"-angle");
                case 41->angle(m,.5,10.29,180,b==Beast.SERPENT?1:6,b==Beast.SERPENT?43:38);
                case 54->shot(m,b.key()+"-back");
            }
        }
        if(t==362){
            angle(m,.5,.5,0,5,35);
            server(m,p->{
                Orders.get(p).dismiss(p,null);
                companion=Hongyuan.MONARCH.create(p.getServerWorld());
                companion.setAiDisabled(true);companion.refreshPositionAndAngles(.5,80,5.2,180,0);
                companion.setHeadYaw(180);companion.setBodyYaw(180);p.getServerWorld().spawnEntity(companion);
            });
        }
        if(t==379)shot(m,"npc");
        if(t==381)angle(m,.5,2.33,0,1,31);
        if(t==394)shot(m,"npc-eye");
        if(t==396){
            server(m,p->{companion.discard();p.teleport(p.getServerWorld(),.5,80,1.25,16,5);});
            m.options.setPerspective(Perspective.THIRD_PERSON_FRONT);lens(m,16,-9,50);
        }
        if(t==411)shot(m,"lord");
        if(t==412){m.options.setPerspective(Perspective.THIRD_PERSON_BACK);lens(m,0,13,54);}
        if(t==423)shot(m,"train");
        if(t==424){m.options.setPerspective(Perspective.FIRST_PERSON);lens(m,0,4,70);m.options.hudHidden=false;}
        if(t==439)shot(m,"palm");
        if(t==444){
            angle(m,.5,3.68,0,0,30);
            server(m,p->portrait(p,Beast.HARE));
        }
        if(t==461)shot(m,"hare-rest");
        if(t==463)angle(m,1.45,3.96,34,0,31);
        if(t==476)shot(m,"hare-threequarter");
        if(t==478)angle(m,-.63,4.09,-42,1,31);
        if(t==490)shot(m,"hare-opposite");
        if(t==493)angle(m,2.22,4.89,75,0,30);
        if(t==505)shot(m,"hare-profile");
        if(t==507)angle(m,.5,2.13,0,2,31);
        if(t==520)shot(m,"hare-scarf");
        if(t==532)end(m);
    }
    private void zodiac(MinecraftClient m,int t){
        if(t==2)track(m);
        if(t>=40 && t<=Film.LAST)Film.save(m,t);
        dev.hongyuan.client.TakeLog.sample(m,t);
        switch(t){
            case 3->server(m,Rehearsal::setup);
            case 29->angle(m,.5,.38,0,3,38);
            case 36->server(m,p->portrait(p,Beast.HORSE));
            case 59->angle(m,4.93,2.36,56,5,46);
            case 76->angle(m,4.96,8.65,126,4,43);
            case 89->{
                server(m,p->Orders.get(p).dismiss(p,null));
                angle(m,.5,.84,0,13,60);m.options.hudHidden=false;
                key(m.options.hotbarKeys[2]);
            }
            case 110->{m.options.setPerspective(Perspective.THIRD_PERSON_FRONT);lens(m,165,-8,44);m.options.hudHidden=true;}
            case 128->{angle(m,.5,1.45,0,5,55);m.options.hudHidden=false;m.setScreen(new InventoryScreen(m.player));}
            case 133->pin(m,Beast.HORSE);
            case 138->{m.setScreen(null);key(m.options.hotbarKeys[0]);server(m,p->foe=enemy(p));}
            case 141->m.options.setPerspective(Perspective.THIRD_PERSON_BACK);
            case 145,370,602,855,1073->key(m.options.useKey);
            case 164->angle(m,8.41,4.44,89,5,46);
            case 174->angle(m,6.66,8.5,90,2,44);
            case 203->angle(m,7.84,9.63,99,4,43);
            case 237->angle(m,7.64,6.57,75,6,45);
            case 262->angle(m,7.76,8.52,90,4,44);
            case 294->angle(m,6.65,9.94,103,6,47);
            case 339,829->{angle(m,7.48,8.5,90,5,50);m.options.hudHidden=false;}
            case 346,522,834,1053->switchSkillKey(m);
            case 1068->m.options.sneakKey.setPressed(true);
            case 1078->m.options.sneakKey.setPressed(false);
            case 373->angle(m,7.69,8.5,90,3,50);
            case 410->angle(m,6.65,7.21,79,4,54);
            case 421,958->m.options.hudHidden=false;
            case 506->{
                angle(m,.5,.18,0,-3,46);
                server(m,p->{foe.discard();foe=null;portrait(p,Beast.SERPENT);});
            }
            case 528->angle(m,4.45,2.34,54,-5,47);
            case 547->angle(m,4.23,9.82,139,-3,45);
            case 565->{
                server(m,p->Orders.get(p).dismiss(p,null));
                angle(m,.5,2.41,0,7,54);m.options.hudHidden=false;
                m.setScreen(new InventoryScreen(m.player));
            }
            case 572->pin(m,Beast.SERPENT);
            case 578->{m.setScreen(null);server(m,p->foe=enemy(p));}
            case 587->m.options.setPerspective(Perspective.THIRD_PERSON_BACK);
            case 621->angle(m,8.48,3.68,90,3,52);
            case 642->angle(m,7.86,1.72,79,4,55);
            case 657->angle(m,8.46,3.66,90,3,51);
            case 683->angle(m,8.12,3.68,90,4,52);
            case 712->angle(m,7.53,.91,75,3,55);
            case 753->angle(m,8.29,3.65,90,3,52);
            case 786->angle(m,7.91,1.75,80,4,53);
            case 802->angle(m,8.57,3.62,90,4,50);
            case 858->angle(m,8.82,3.72,90,3,50);
            case 886->angle(m,8.65,5.63,101,5,51);
            case 917->angle(m,8.16,3.63,90,4,52);
            case 1044->{
                angle(m,.5,1.69,0,6,56);m.options.hudHidden=false;
                server(m,p->{
                    if(foe!=null)foe.discard();foe=enemy(p);
                    var extra=enemy(p);extra.requestTeleport(-2.85,80,7.31);
                    var other=enemy(p);other.requestTeleport(3.58,80,7.31);
                });
            }
            case 1064->m.options.setPerspective(Perspective.THIRD_PERSON_BACK);
            case 1088->angle(m,9.81,4.89,90,9,56);
            case 1111->angle(m,8.58,8.51,90,8,46);
            case 1142->angle(m,9.34,5.79,87,10,56);
            case 1166->angle(m,9.23,9.19,94,7,46);
            case 1197->angle(m,10.53,3.55,89,5,51);
            case 1236->angle(m,10.54,4.18,90,9,51);
            case 1270->angle(m,9.56,6.21,90,8,53);
            case 1305->angle(m,9.24,4.15,87,6,53);
            case 1349->angle(m,9.25,8.55,90,8,45);
            case 1390->angle(m,9.12,9.94,100,9,45);
            case 1412->angle(m,9.43,6.74,90,9,55);
            case 1436->angle(m,8.96,8.17,90,11,49);
            case 1455->{
                angle(m,.5,-3.71,0,1,44);
                server(m,p->{
                    var o=Orders.get(p);
                    for(var h:p.getServerWorld().getEntitiesByClass(HuskEntity.class,p.getBoundingBox().expand(30),x->true))h.discard();
                    foe=null;
                    int i=0;
                    for(Beast b:new Beast[]{Beast.SERPENT,Beast.HARE,Beast.RAM,Beast.ROOSTER,Beast.HORSE}){
                        var r=o.find(p,b);
                        if(r==null)throw new IllegalStateException("Missing at curtain call "+b);
                        r.reserve(p.getWorld().getTime()+100,p.getWorld().getTime()+100);r.setAiDisabled(true);
                        float yaw=b==Beast.HORSE?145:b==Beast.SERPENT?192:180;
                        r.refreshPositionAndAngles(.5+(i-2)*2.33,80,5.83+.29*Math.abs(i-2),yaw,0);point(r,yaw);
                        i++;
                    }
                });
            }
            case 1525->{end(m);return;}
        }
        if(t%10==0||t==472||t==980){
            log("VIEW "+t+" "+dev.hongyuan.client.DanceCamera.filming()+" "+m.options.getPerspective());
            server(m,p->{
                var o=Orders.get(p);var active=new StringBuilder();int count=0;
                for(Beast b:Beast.ALL){
                    var r=o.find(p,b);if(r==null)continue;
                    ++count;
                    active.append(b).append('/').append(r.performingArt()?"*":"").append(r.activeScore()).append(' ');
                }
                log("ZODIAC "+t+" pin="+Regalia.scan(p).selected()+" count="+count+" active="+active+
                    "hp="+(foe==null?"-":foe.getHealth())+" frozen="+(foe!=null&&Arena.frozen(foe))+" cast="+o.busy());
            });
        }
    }
    private static void press(MinecraftClient m,String action){
        for(var binding:m.options.allKeys)if(binding.getTranslationKey().equals("key.hongyuan."+action)){
            key(binding);log("KEY "+action+" "+binding.getDefaultKey());return;
        }
        throw new IllegalStateException("Cannot find "+action);
    }
    private void sword(MinecraftClient m,int t){
        if(t==2)track(m);
        if(t==116)System.out.println("[COURT-QA] ARM MODEL "+m.player.getSkinTextures().model());
        if(t>=40 && t<=Film.LAST)Film.save(m,t);
        dev.hongyuan.client.TakeLog.sample(m,t);
        switch(t){
            case 3->server(m,p->{
                setup(p);
                companion=Hongyuan.MONARCH.create(p.getServerWorld());
                companion.setAiDisabled(true);companion.refreshPositionAndAngles(.5,80,5.2,180,0);
                companion.setHeadYaw(180);companion.setBodyYaw(180);p.getServerWorld().spawnEntity(companion);
            });
            case 27->angle(m,.5,.5,0,5,35);
            case 45->shot(m,"front");
            case 47->angle(m,3.83,1.87,45,5,35);
            case 59->shot(m,"angle");
            case 61->angle(m,5.2,5.2,90,5,35);
            case 73->shot(m,"side");
            case 75->angle(m,.5,9.9,180,5,39);
            case 87->shot(m,"rear");
            case 89->angle(m,-2.83,1.87,-45,5,35);
            case 101->shot(m,"opposite");
            case 103->{
                server(m,p->{companion.discard();p.teleport(p.getServerWorld(),.5,80,.5,0,0);});
                m.options.setPerspective(Perspective.THIRD_PERSON_FRONT);lens(m,0,-11,48);
            }
            case 116->shot(m,"player");
            case 118->server(m,p->p.setMainArm(net.minecraft.util.Arm.LEFT));
            case 127->shot(m,"left");
            case 129->server(m,p->{p.setMainArm(net.minecraft.util.Arm.RIGHT);
                p.equipStack(EquipmentSlot.OFFHAND,new ItemStack(net.minecraft.item.Items.SHIELD));});
            case 139->shot(m,"shield");
            case 141->server(m,p->{p.equipStack(EquipmentSlot.OFFHAND,ItemStack.EMPTY);p.equipStack(EquipmentSlot.CHEST,ItemStack.EMPTY);});
            case 150->shot(m,"skin");
            case 151->{
                server(m,p->p.equipStack(EquipmentSlot.CHEST,new ItemStack(Hongyuan.ROBE)));
                lens(m,0,-13,54);
            }
            case 156,164,175,205,213,224,247,255,266,287,305,323->key(m.options.attackKey);
            case 192->{
                m.options.hudHidden=false;m.options.setPerspective(Perspective.FIRST_PERSON);lens(m,0,4,70);
                server(m,p->{foe=enemy(p);foe.requestTeleport(.5,80,3.95);});
            }
            case 241->server(m,p->p.setMainArm(net.minecraft.util.Arm.LEFT));
            case 281->server(m,p->{
                p.setMainArm(net.minecraft.util.Arm.RIGHT);
                p.equipStack(EquipmentSlot.CHEST,ItemStack.EMPTY);
            });
            case 350->server(m,p->{
                p.equipStack(EquipmentSlot.CHEST,new ItemStack(Hongyuan.ROBE));
                foe.discard();Regalia.activate(p,p.getInventory().getStack(1));
            });
            case 355->key(m.options.useKey);
            case 391->server(m,p->{
                var r=Orders.get(p).find(p,Beast.HARE);
                if(r!=null)r.requestTeleport(4.5,80,3.5);
            });
            case 404->server(m,p->Orders.get(p).recall(p));
            case 414->server(m,p->{
                companion=Hongyuan.MONARCH.create(p.getServerWorld());
                companion.setAiDisabled(true);companion.refreshPositionAndAngles(.5,80,4,180,0);
                p.getServerWorld().spawnEntity(companion);
            });
            case 420->server(m,p->Orders.get(companion).begin(companion,Orders.Skill.RESPONSE,Beast.HORSE,null));
            case 430->server(m,p->companion.requestTeleport(-3.5,80,4));
            // The back view is the in-game F5 combat view in the first release.
            case 446->server(m,p->{
                Orders.get(companion).dismiss(companion,null);
                companion.discard();
                foe=enemy(p);
                foe.requestTeleport(.5,80,3.95);
            });
            case 448->{
                m.options.hudHidden=true;
                m.options.setPerspective(Perspective.THIRD_PERSON_BACK);
                lens(m,0,12,52);
            }
            // Two uninterrupted cycles, followed by the release, in each camera.
            case 464,472,482,492,502,512,554,562,572,582,592,602,644,652,662,672,682,692->key(m.options.attackKey);
            case 534->server(m,p->log("REAR target health "+foe.getHealth()));
            case 541->{
                server(m,p->foe.discard());
                m.options.setPerspective(Perspective.THIRD_PERSON_FRONT);
                lens(m,0,-13,54);
            }
            case 631->{
                m.options.hudHidden=false;
                m.options.setPerspective(Perspective.FIRST_PERSON);
                lens(m,0,4,70);
                server(m,p->{foe=enemy(p);foe.requestTeleport(.5,80,3.95);});
            }
            case 715->server(m,p->log("EYE target health "+foe.getHealth()));
            case 724->{end(m);return;}
        }
        if((t>=370 && t<=401 || t==427 || t==442) && trackedLine!=null){
            log("SPEAKER "+t+" "+trackedLine.getId().getPath()+" x="+trackedLine.getX()+" z="+trackedLine.getZ());
        }
    }
    private void handling(MinecraftClient m,int t){
        if(t==2)track(m);
        if(t>=40 && t<=Film.LAST)Film.save(m,t);
        dev.hongyuan.client.TakeLog.sample(m,t);
        switch(t){
            case 3->server(m,p->{setup(p);Regalia.activate(p,p.getInventory().getStack(1));});
            case 28->{m.options.setPerspective(Perspective.FIRST_PERSON);m.options.hudHidden=false;lens(m,0,4,70);}
            case 50->server(m,p->p.setMainArm(net.minecraft.util.Arm.LEFT));
            case 64->server(m,p->p.setMainArm(net.minecraft.util.Arm.RIGHT));
            case 75,103,111,122->key(m.options.attackKey);
            case 89->server(m,p->{foe=enemy(p);foe.requestTeleport(.5,80,3.95);});
            case 137->server(m,p->{foe.discard();foe=null;});
            case 148->key(m.options.useKey);
            case 177->{m.options.setPerspective(Perspective.THIRD_PERSON_FRONT);lens(m,-20,2,63);}
            case 257,380->press(m,"dismiss");
            case 303->key(m.options.useKey);
            case 363->key(m.options.hotbarKeys[8]);
            case 390->key(m.options.hotbarKeys[0]);
            case 414->{m.options.setPerspective(Perspective.FIRST_PERSON);lens(m,0,4,70);}
            case 432->server(m,p->p.getInventory().setStack(0,new ItemStack(net.minecraft.item.Items.DIAMOND_SWORD)));
            case 462->shot(m,"diamond");
            case 466->server(m,p->p.setMainArm(net.minecraft.util.Arm.LEFT));
            case 479->shot(m,"diamond-left");
            case 482->server(m,p->p.getInventory().setStack(0,new ItemStack(Hongyuan.BLADE)));
            case 511->shot(m,"blade-left");
            case 514->server(m,p->p.setMainArm(net.minecraft.util.Arm.RIGHT));
            case 529->shot(m,"blade");
            case 532->key(m.options.hotbarKeys[8]);
            case 548->{m.options.hudHidden=true;}
            case 552->shot(m,"empty");
            case 558->{end(m);return;}
        }
        if(t==44 || t==58 || t==70 || t==99 || t==135 || t==245 || t==263 || t==278 || t==367 || t==387 || t==409){
            log("HAND "+t+" "+m.player.getMainArm()+" "+m.player.getMainHandStack());
            server(m,p->{
                var orders=Orders.get(p);
                log("INPUT "+t+" count="+Beast.ROSTER.stream().filter(b->orders.find(p,b)!=null).count()+
                    " busy="+orders.busy()+" slot="+p.getInventory().selectedSlot+" hp="+(foe==null?"-":foe.getHealth()));
            });
        }
    }
    private void walking(MinecraftClient m,int t){
        if(t==3)server(m,Rehearsal::setup);
        if(t>=40 && t<=Film.LAST)Film.save(m,t);
        if(t==28){
            m.options.setPerspective(Perspective.THIRD_PERSON_FRONT);
            lens(m,0,-4,46);m.options.hudHidden=true;
        }
        if(t==43)m.options.forwardKey.setPressed(true);
        if(t==71){m.options.forwardKey.setPressed(false);m.options.setPerspective(Perspective.THIRD_PERSON_BACK);lens(m,0,8,53);}
        if(t==74)m.options.forwardKey.setPressed(true);
        if(t==97)m.options.forwardKey.setPressed(false);
        if(t==100)angle(m,.5,.5,0,2,45);
        if(t>=100 && t<400){
            var kind=Beast.ALL[(t-100)/60];int f=(t-100)%60;
            server(m,p->{
                if(f==0){
                    var o=Orders.get(p);
                    o.dismiss(p,null);
                    escort=o.summon(p,kind,true);
                    escort.setAiDisabled(true);
                    escort.reserve(p.getWorld().getTime()+100,p.getWorld().getTime()+100);
                }
                // Controlled 3.2 blocks/s pass to isolate gait from AI turns and pathfinding.
                double x=3.86-.16*Math.clamp(f-10,0,42);
                escort.refreshPositionAndAngles(x,80,5.72,90,0);point(escort,90);
            });
        }
        if(t==59 || t==91 || t>=100 && (t-100)%60==34){
            LivingEntity actor=m.player;
            if(t>=100)for(var e:m.world.getEntities())if(e instanceof Retainer r)actor=r;
            dev.hongyuan.client.TakeLog.walk(actor,t);
        }
        if(t>=41 && t<71)dev.hongyuan.client.TakeLog.gait(m.player,t);
        if(t>=100 && t<400 && (t-100)%60>=24 && (t-100)%60<=45)
            for(var e:m.world.getEntities())if(e instanceof Retainer r)dev.hongyuan.client.TakeLog.gait(r,t);
        // Extra slow, left-handed pass and a full stop after the walking reel.
        if(t==405){
            server(m,p->{Orders.get(p).dismiss(p,null);p.setMainArm(net.minecraft.util.Arm.LEFT);});
            m.options.setPerspective(Perspective.THIRD_PERSON_FRONT);lens(m,0,-7,39);
        }
        if(t==418){m.options.sneakKey.setPressed(true);m.options.forwardKey.setPressed(true);}
        if(t==445){m.options.forwardKey.setPressed(false);m.options.sneakKey.setPressed(false);}
        if(t>=416 && t<=467)dev.hongyuan.client.TakeLog.gait(m.player,t);
        switch(t){
            case 417,420,422,424,427,431,435,439,446,451,454,456,459,465->shot(m,"left-"+t);
        }
        if(t==472)end(m);
    }
    @Override public void onInitializeClient(){
        boolean capture=SCENARIO.equals("duetcamera")||SCENARIO.equals("sword")||SCENARIO.equals("handling")||SCENARIO.equals("walking")||SCENARIO.equals("flight")||SCENARIO.equals("portraits")||SCENARIO.equals("film")||SCENARIO.equals("flock")||SCENARIO.equals("zodiac");
        if(capture)Film.register();
        ClientTickEvents.END_CLIENT_TICK.register(m->{
            if(++timeout>4800){log("timeout "+m.currentScreen);m.scheduleStop();return;}
            if(!started && m.currentScreen instanceof TitleScreen && m.getOverlay()==null){
                started=true;log("creating isolated flat world");
                if(capture){org.lwjgl.glfw.GLFW.glfwHideWindow(m.getWindow().getHandle());Film.offscreen=true;}
                m.options.pauseOnLostFocus=false;
                m.createIntegratedServerLoader().createAndStart("Court-"+System.currentTimeMillis(),
                    new LevelInfo("Rehearsal",GameMode.SURVIVAL,false,Difficulty.NORMAL,true,new GameRules(),DataConfiguration.SAFE_MODE),
                    new GeneratorOptions(11031,false,false),r->r.get(RegistryKeys.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).createDimensionsRegistryHolder(),m.currentScreen);
                return;
            }
            if(m.player==null || m.world==null || m.getServer()==null || m.getOverlay()!=null)return;
            if(frame==0 && m.currentScreen!=null)return;
            int t=++frame;
            if(SCENARIO.equals("duetcamera")){duetCamera(m,t);if(t<512)Film.sync(t);return;}
            if(SCENARIO.equals("sword")){sword(m,t);if(t<724)Film.sync(t);return;}
            if(SCENARIO.equals("handling")){handling(m,t);if(t<558)Film.sync(t);return;}
            if(SCENARIO.equals("walking")){walking(m,t);if(t<472)Film.sync(t);return;}
            if(SCENARIO.equals("portraits")){
                portraits(m,t);if(t<532)Film.sync(t);return;
            }
            if(SCENARIO.equals("zodiac")){
                zodiac(m,t);if(t<1525)Film.sync(t);return;
            }
            if(SCENARIO.equals("flock")){
                flock(m,t);
                if(t<1125)Film.sync(t);
                return;
            }
            if(SCENARIO.equals("flight")){
                if(t>=196){end(m);return;}
                review(m,t);
                if(t>=150 && t<=179)shot(m,"take-"+t);
                Film.sync(t);return;
            }
            if(SCENARIO.equals("film")){
                review(m,t);
                if(t<1056)Film.sync(t);
                return;
            }
            if(SCENARIO.equals("review") || SCENARIO.equals("reel")){review(m,t);return;}
            if(SCENARIO.equals("catalog")){catalog(m,t);return;}
            if(SCENARIO.equals("wardrobe")){wardrobe(m,t);return;}
            if(t%40==0)log("frame "+t+" screen "+m.currentScreen+" item "+m.player.getMainHandStack());
            switch(t){
                case 3 -> server(m,Rehearsal::setup);
                case 40 -> {m.options.setPerspective(Perspective.THIRD_PERSON_FRONT);m.options.getFov().setValue(47);m.options.hudHidden=true;}
                case 75 -> shot(m,"01-robe");
                case 79 -> {m.options.hudHidden=false;m.setScreen(new InventoryScreen(m.player));}
                case 90 -> {
                    if(m.currentScreen instanceof InventoryScreen inv){
                        var slot=inv.getScreenHandler().getSlot(37);
                        log("pin slot "+slot.getStack());
                        inv.mouseClicked((inv.width-176)/2+slot.x+8,(inv.height-166)/2+slot.y+8,1);
                    }
                }
                case 101 -> shot(m,"02-inventory");
                case 105 -> {m.setScreen(null);server(m,p->log("selected "+Regalia.scan(p)));}
                case 109 -> {m.options.setPerspective(Perspective.FIRST_PERSON);m.options.getFov().setValue(70);}
                case 122 -> shot(m,"03-first");
                case 125 -> {m.options.setPerspective(Perspective.THIRD_PERSON_FRONT);m.options.getFov().setValue(54);}
                case 128 -> key(m.options.attackKey);
                case 132 -> shot(m,"04-cut");
                case 141 -> key(m.options.useKey);
                case 154 -> shot(m,"05-call");
                case 182 -> shot(m,"06-duo");
                case 248 -> m.options.sneakKey.setPressed(true);
                case 258 -> m.options.sneakKey.setPressed(false);
                case 250 -> {m.options.getFov().setValue(74);server(m,p->log("before muster "+Regalia.scan(p)));}
                case 254 -> key(m.options.useKey);
                case 268 -> shot(m,"07-rally");
                case 304 -> shot(m,"08-five");
                case 350 -> {m.options.hudHidden=true;m.options.getFov().setValue(61);}
                case 390 -> shot(m,"09-guard");
                case 415 -> {
                    m.options.hudHidden=false;m.options.setPerspective(Perspective.THIRD_PERSON_BACK);
                    server(m,p->{
                        log("allies "+p.getServerWorld().getEntitiesByClass(Retainer.class,p.getBoundingBox().expand(18),x->true).size());
                        enemy(p);
                    });
                }
                case 418 -> server(m,p->{
                    var o=Orders.get(p);
                    o.recall(p);
                    o.summon(p,Beast.SERPENT,false);
                    o.begin(p,Orders.Skill.PATH,Beast.SERPENT,Arena.aim(p,15,true));
                });
                case 429 -> shot(m,"10-serpent");
                case 535,542,552 -> {
                    log("duet camera "+dev.hongyuan.client.DanceCamera.filming());
                    shot(m,"11-dance-"+t);
                }
                case 704 -> {
                    log("duet returned "+(!dev.hongyuan.client.DanceCamera.filming())+" "+m.options.getPerspective());
                    m.options.setPerspective(Perspective.FIRST_PERSON);
                    server(m,p->{
                        Orders.get(p).dismiss(p,null);
                        p.teleport(p.getServerWorld(),.5,80,.5,0,3);
                        enemy(p);
                    });
                }
                case 732 -> server(m,p->Orders.get(p).begin(p,Orders.Skill.PATH,null,Arena.aim(p,15,true)));
                case 742,753,764 -> {
                    log("solo camera "+dev.hongyuan.client.DanceCamera.filming());
                    shot(m,"12-solo-"+t);
                }
                case 825 -> {
                    log("solo returned "+(!dev.hongyuan.client.DanceCamera.filming())+" "+m.options.getPerspective());
                    shot(m,"13-return");
                }
                case 844 -> end(m);
            }
        });
    }
}

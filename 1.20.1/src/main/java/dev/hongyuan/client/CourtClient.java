package dev.hongyuan.client;

import dev.hongyuan.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.fabricmc.fabric.api.client.rendering.v1.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.entity.*;
import net.minecraft.util.Identifier;

public final class CourtClient implements ClientModInitializer {
    public static final Identifier LORD=Hongyuan.id("textures/entity/monarch.png");
    public static boolean held;
    static int clock;
    private static int flash, revival;
    private static boolean attacking,switchHeld;
    private static KeyBinding switchSkill;
    private static int refreshAttack;
    // doAttack sends the actual click. This stream only says whether the button
    // remains down. A release never queues a last unwanted swing.
    private static void updateAttack(MinecraftClient m){
        boolean down=m.world!=null && m.player!=null && m.player.isAlive() && m.currentScreen==null
                && !m.isPaused() && m.isWindowFocused() && m.options.attackKey.isPressed() && holdsBlade(m);
        if(down && (!attacking || --refreshAttack<=0)){
            ClientPlayNetworking.send(new Signal.Input(Signal.Input.HOLD));
            refreshAttack=4;
        }else if(!down && attacking && m.getNetworkHandler()!=null && ClientPlayNetworking.canSend(Signal.Input.ID)){
            ClientPlayNetworking.send(new Signal.Input(Signal.Input.RELEASE));
        }
        attacking=down;
    }

    private static KeyBinding bind(String action,int key){
        return KeyBindingHelper.registerKeyBinding(new KeyBinding("key.hongyuan."+action,InputUtil.Type.KEYSYM,key,"category.hongyuan"));
    }
    private static void shortcut(MinecraftClient client,KeyBinding binding,int action){
        if(!binding.wasPressed())return;
        while(binding.wasPressed()){} // Consume repeats from the same frame as one press.
        if(client.player!=null && client.currentScreen==null && !client.player.isSpectator()
                && client.player.isAlive() && ClientPlayNetworking.canSend(Signal.Input.ID))
            ClientPlayNetworking.send(new Signal.Input(action));
    }
    // Consume V before a same-tick right click as well as during normal key polling.
    public static void pollSkillSwitch(MinecraftClient client){
        if(switchSkill==null)return;
        boolean pressed=switchSkill.wasPressed();
        while(switchSkill.wasPressed()){} // Coalesce keyboard auto-repeat.
        if(pressed && !switchHeld && client.currentScreen==null && !client.isPaused()
                && holdsBlade(client) && client.player.isAlive())
            ClientPlayNetworking.send(new Signal.Input(Signal.Input.SWITCH_SKILL));
        switchHeld=switchSkill.isPressed();
    }
    public static boolean robed(LivingEntity e){return e.getEquippedStack(EquipmentSlot.CHEST).isOf(Hongyuan.ROBE);}
    public static boolean holdsBlade(MinecraftClient m){
        return m.player!=null && !m.player.isSpectator() && m.player.getMainHandStack().isOf(Hongyuan.BLADE)
            && !m.player.isUsingItem() && ClientPlayNetworking.canSend(Signal.Input.ID);
    }
    @Override public void onInitializeClient(){
        switchSkill=bind("switch_skill",GLFW.GLFW_KEY_V);
        KeyBinding dismiss=bind("dismiss",GLFW.GLFW_KEY_0);
        Choreography.register();
        Attire.register();
        BladeMesh.register();
        BridleMesh.register();
        Robe.registerItem();
        EntityRendererRegistry.register(Hongyuan.MONARCH,MonarchRenderer::new);
        EntityRendererRegistry.register(Hongyuan.RETAINER,c->new CourtRenderer<>(c));
        ArmorRenderer.register((m,v,s,e,slot,light,model)->{},Hongyuan.ROBE);
        LivingEntityFeatureRendererRegistrationCallback.EVENT.register((type,renderer,helper,context)->{
            if(renderer instanceof PlayerEntityRenderer players)
                helper.register(new Attire<AbstractClientPlayerEntity>(players));
        });
        ClientPlayNetworking.registerGlobalReceiver(Signal.Roster.ID,(pkt, receivingPlayer, replySender)->BridleScreen.receive(pkt));
        ClientPlayNetworking.registerGlobalReceiver(Signal.DuetView.ID,(pkt, receivingPlayer, replySender)->DanceCamera.follow(pkt));
        ClientPlayNetworking.registerGlobalReceiver(Signal.Cue.ID,(pkt, receivingPlayer, replySender)->{
            Motions.play(pkt);Effects.play(pkt);
            if(receivingPlayer.getId()==pkt.actor()){
                switch(pkt.move()){
                    case GARDEN,LONE -> DanceCamera.begin(pkt);
                    case FINISH -> flash=4;
                    case RESUME -> DanceCamera.clear();
                    case REVIVE -> revival=32;
                    default -> {}
                }
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(m->{
            updateAttack(m);
            pollSkillSwitch(m);
            shortcut(m,dismiss,Signal.Input.DISMISS);
            if(!m.options.useKey.isPressed())held=false;
            if(m.isPaused() || m.world==null)return;
            clock++; Motions.tick();Effects.tick();
            if(flash>0)flash--;
            if(revival>0)revival--;
        });
        ClientPlayConnectionEvents.DISCONNECT.register((h,m)->{
            flash=revival=clock=refreshAttack=0;attacking=held=switchHeld=false;Motions.clear();Effects.clear();DanceCamera.clear();
        });
        HudRenderCallback.EVENT.register(CourtClient::draw);
        WorldRenderEvents.AFTER_ENTITIES.register(Effects::draw);
    }
    // Only the transient hit and revival colour washes remain. No labels, panels or borders.
    static void draw(DrawContext d,float counter){
        var m=MinecraftClient.getInstance();
        if(m.player==null || m.options.hudHidden || (flash==0 && revival==0))return;
        int w=d.getScaledWindowWidth(),h=d.getScaledWindowHeight();
        boolean showing=DanceCamera.filming();
        if(flash>0 && showing){
            int alpha=switch(flash){case 4->129;case 3->90;case 2->60;default->24;};
            d.fill(0,0,w,h,(alpha<<24)|0xe71408);
        }
        if(revival>0){
            d.fillGradient(0,h*2/3,w,h,0x00000000,(Math.min(130,revival*8)<<24)|0x971128);
        }
    }
}

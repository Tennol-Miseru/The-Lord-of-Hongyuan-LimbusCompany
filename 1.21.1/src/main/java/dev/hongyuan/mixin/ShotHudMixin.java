package dev.hongyuan.mixin;

import dev.hongyuan.client.DanceCamera;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(InGameHud.class)
abstract class ShotHudMixin {
    @Inject(method={"renderCrosshair","renderMainHud","renderOverlayMessage","renderStatusEffectOverlay"},at=@At("HEAD"),cancellable=true)
    private void hongyuan$crosshair(DrawContext graphics,RenderTickCounter tick,CallbackInfo ci){
        if(DanceCamera.filming())ci.cancel();
    }
}

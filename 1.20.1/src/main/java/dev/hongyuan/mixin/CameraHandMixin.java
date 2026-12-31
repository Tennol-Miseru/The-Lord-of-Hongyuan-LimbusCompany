package dev.hongyuan.mixin;

import dev.hongyuan.client.DanceCamera;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.GameRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class CameraHandMixin {
    @Inject(method="renderHand",at=@At("HEAD"),cancellable=true)
    private void hongyuan$hideFirstPersonDuringShot(net.minecraft.client.util.math.MatrixStack matrices,Camera camera,float partial,CallbackInfo ci){
        if(DanceCamera.filming())ci.cancel();
    }
}

package dev.hongyuan.mixin;

import dev.hongyuan.client.Motions;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntityRenderer.class)
abstract class WholeBodyMixin {
    @Inject(method="setupTransforms",at=@At("TAIL"))
    private void hongyuan$roll(LivingEntity actor,MatrixStack stack,float age,float yaw,float delta,float scale,CallbackInfo ci){
        Motions.root(actor,stack,yaw,delta);
    }
}

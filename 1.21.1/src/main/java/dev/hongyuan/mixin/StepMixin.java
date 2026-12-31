package dev.hongyuan.mixin;

import dev.hongyuan.client.Motions;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerEntityRenderer.class)
abstract class StepMixin {
    @Inject(method="getPositionOffset(Lnet/minecraft/client/network/AbstractClientPlayerEntity;F)Lnet/minecraft/util/math/Vec3d;",
            at=@At("RETURN"),cancellable=true)
    private void hongyuan$step(AbstractClientPlayerEntity actor,float delta,CallbackInfoReturnable<Vec3d> ci){
        var shift=Motions.entry(actor,delta);
        if(shift!=Vec3d.ZERO)ci.setReturnValue(ci.getReturnValue().add(shift));
    }
}

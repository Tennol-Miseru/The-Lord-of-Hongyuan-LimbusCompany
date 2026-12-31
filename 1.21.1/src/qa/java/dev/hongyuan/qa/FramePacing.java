package dev.hongyuan.qa;

import dev.hongyuan.Film;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(RenderTickCounter.Dynamic.class)
abstract class FramePacing {
    @Shadow private long prevTimeMillis;
    @Shadow private float tickDelta;
    @Shadow private float lastFrameDuration;

    @Inject(method="beginRenderTick(J)I",at=@At("HEAD"),cancellable=true)
    private void oneFrame(long millis, CallbackInfoReturnable<Integer> ci) {
        if(!Film.stepping)return;
        prevTimeMillis=millis;
        tickDelta=.25f;
        lastFrameDuration=1f;
        ci.setReturnValue(1);
    }
}

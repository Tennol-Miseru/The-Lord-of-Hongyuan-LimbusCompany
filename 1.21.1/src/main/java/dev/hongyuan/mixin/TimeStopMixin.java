package dev.hongyuan.mixin;

import dev.hongyuan.Arena;
import net.minecraft.entity.Entity;
import net.minecraft.server.world.ServerWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerWorld.class)
abstract class TimeStopMixin {
    @Inject(method="tickEntity(Lnet/minecraft/entity/Entity;)V",at=@At("HEAD"),cancellable=true)
    private void hongyuan$pause(Entity entity,CallbackInfo ci){
        if(Arena.frozen(entity))ci.cancel();
    }
}

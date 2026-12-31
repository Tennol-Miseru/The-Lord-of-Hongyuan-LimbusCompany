package dev.hongyuan.mixin;

import dev.hongyuan.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerEntity.class)
public abstract class PlayerDataMixin implements Bearer {
    @Unique private final Orders hongyuan$state=new Orders();
    @Override public Orders hongyuan$orders(){return hongyuan$state;}
    @Inject(method="writeCustomDataToNbt",at=@At("TAIL"))
    private void hongyuan$save(NbtCompound nbt,CallbackInfo ci){hongyuan$state.save((PlayerEntity)(Object)this,nbt);}
    @Inject(method="readCustomDataFromNbt",at=@At("TAIL"))
    private void hongyuan$load(NbtCompound nbt,CallbackInfo ci){hongyuan$state.load(nbt);}
}

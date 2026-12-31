package dev.hongyuan.mixin;

import dev.hongyuan.Projection;
import net.minecraft.block.BlockState;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(World.class)
abstract class ProjectionMixin {
    @Inject(method="setBlockState(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/BlockState;II)Z",at=@At("HEAD"),cancellable=true)
    private void hongyuan$protect(BlockPos pos,BlockState state,int flags,int depth,CallbackInfoReturnable<Boolean> cir){
        if((Object)this instanceof ServerWorld w && Projection.locked(w,pos))cir.setReturnValue(false);
    }
    // World.breakBlock drops loot before it calls setBlockState. Veto it before any side effects.
    @Inject(method="breakBlock(Lnet/minecraft/util/math/BlockPos;ZLnet/minecraft/entity/Entity;I)Z",at=@At("HEAD"),cancellable=true)
    private void hongyuan$preventDrops(BlockPos pos,boolean drops,net.minecraft.entity.Entity breaker,int depth,CallbackInfoReturnable<Boolean> cir){
        if((Object)this instanceof ServerWorld w && Projection.locked(w,pos))cir.setReturnValue(false);
    }
}

package dev.hongyuan.mixin;

import dev.hongyuan.Projection;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.explosion.Explosion;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.List;

/** Filter projected cells before explosion loot, fire and the client-side block list are computed.
 * Entity damage and knockback from the blast have already been applied. */
@Mixin(Explosion.class)
abstract class ProjectionExplosionMixin {
    @Shadow @Final private World world;
    @Shadow public abstract List<BlockPos> getAffectedBlocks();
    @Inject(method="affectWorld",at=@At("HEAD"))
    private void hongyuan$excludeCourt(boolean particles,CallbackInfo ci){
        if(world instanceof ServerWorld w)getAffectedBlocks().removeIf(pos->Projection.protectedAt(w,pos));
    }
}

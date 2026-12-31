package dev.hongyuan.mixin;

import dev.hongyuan.client.DanceCamera;
import net.minecraft.client.render.Camera;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.BlockView;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
abstract class DanceCameraMixin {
    @Shadow private boolean thirdPerson;
    @Shadow protected abstract void setRotation(float yaw,float pitch);
    @Shadow protected abstract void setPos(Vec3d pos);

    @Inject(method="update",at=@At("TAIL"))
    private void hongyuan$view(BlockView world,Entity subject,boolean third,boolean inverse,float partial,CallbackInfo ci){
        var view=DanceCamera.update(world,subject,partial);
        if(view==null)return;
        thirdPerson=true;
        setRotation(view.yaw(),view.pitch());
        setPos(view.eye());
    }
}

package dev.hongyuan.mixin;

import dev.hongyuan.client.Motions;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Arm;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerEntityModel.class)
abstract class PoseMixin {
    @Unique private int hongyuan$actorId;
    @Unique private boolean hongyuan$modified;
    @Inject(method="setAngles(Lnet/minecraft/entity/LivingEntity;FFFFF)V",at=@At("HEAD"))
    private void hongyuan$restore(LivingEntity actor,float phase,float stride,float age,float yaw,float pitch,CallbackInfo ci){
        if(hongyuan$modified)Motions.reset((PlayerEntityModel<?>)(Object)this);
        hongyuan$modified=false;
    }
    @Inject(method="setArmAngle",at=@At("TAIL"))
    private void hongyuan$wrist(Arm arm,MatrixStack matrices,CallbackInfo ci){
        Motions.wrist((PlayerEntityModel<?>)(Object)this,hongyuan$actorId,arm,matrices);
    }
    @Inject(method="setAngles(Lnet/minecraft/entity/LivingEntity;FFFFF)V",at=@At("TAIL"))
    private void hongyuan$pose(LivingEntity actor,float phase,float stride,float age,float yaw,float pitch,CallbackInfo ci){
        hongyuan$actorId=actor.getId();
        hongyuan$modified=Motions.animate((PlayerEntityModel<?>)(Object)this,actor,age);
        if(!hongyuan$modified && !actor.isUsingItem() && !actor.isSwimming() && !actor.isFallFlying()){
            var m=(PlayerEntityModel<?>)(Object)this;
            for(Arm side:Arm.values()){
                if(!((actor.getMainArm()==side?actor.getMainHandStack():actor.getOffHandStack()).getItem() instanceof dev.hongyuan.Regalia.Mirror))continue;
                var arm=side==Arm.RIGHT?m.rightArm:m.leftArm;
                arm.pitch=-1.5707963f;
                arm.yaw=arm.roll=0;
                (side==Arm.RIGHT?m.rightSleeve:m.leftSleeve).copyTransform(arm);
            }
        }
    }
}

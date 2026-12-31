package dev.hongyuan.mixin;

import dev.hongyuan.client.CourtClient;
import dev.hongyuan.client.Robe;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerEntityRenderer.class)
abstract class RobeMixin {
    // setModelPose restores the player's skin toggles before each render, including after unequipping.
    @Inject(method="setModelPose",at=@At("TAIL"))
    private void hongyuan$garment(AbstractClientPlayerEntity player,CallbackInfo ci){
        if(player.isSpectator() || !CourtClient.robed(player))return;
        var model=((PlayerEntityRenderer)(Object)this).getModel();
        model.jacket.visible=model.leftPants.visible=model.rightPants.visible=false;
        model.leftSleeve.visible=model.rightSleeve.visible=false;
    }

    @Inject(method="renderArm",at=@At("TAIL"))
    private void hongyuan$sleeve(MatrixStack matrices,VertexConsumerProvider provider,int light,
            AbstractClientPlayerEntity player,ModelPart arm,ModelPart sleeve,CallbackInfo ci){
        if(player.isSpectator() || player.isInvisible() || !CourtClient.robed(player))return;
        var model=((PlayerEntityRenderer)(Object)this).getModel();
        Robe.of(player).arm(arm==model.rightArm,arm,matrices,provider,light);
    }
}

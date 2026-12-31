package dev.hongyuan.mixin;

import dev.hongyuan.*;
import dev.hongyuan.client.Motions;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Hand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HeldItemRenderer.class)
abstract class HandMixin {
    // The polearm animation supplies the full arc. Never add vanilla's punch on top of it.
    @ModifyVariable(method="renderFirstPersonItem",at=@At("HEAD"),argsOnly=true,ordinal=2)
    private float hongyuan$swing(float value,AbstractClientPlayerEntity player,float delta,float pitch,Hand hand,
            float swing,ItemStack item,float equip,MatrixStack matrices,VertexConsumerProvider vertices,int light){
        return hand==Hand.MAIN_HAND && item.isOf(Hongyuan.BLADE)?0:value;
    }
    @Inject(method="renderFirstPersonItem",at=@At("HEAD"))
    private void hongyuan$start(AbstractClientPlayerEntity player,float delta,float pitch,Hand hand,float swing,
        ItemStack item,float equip,MatrixStack matrices,VertexConsumerProvider vertices,int light,CallbackInfo ci){
        if(hand==Hand.MAIN_HAND && item.isOf(Hongyuan.BLADE)){
            matrices.push();Motions.firstPerson(player,delta,matrices);
        }
    }
    @Inject(method="renderFirstPersonItem",at=@At("RETURN"))
    private void hongyuan$end(AbstractClientPlayerEntity player,float delta,float pitch,Hand hand,float swing,
        ItemStack item,float equip,MatrixStack matrices,VertexConsumerProvider vertices,int light,CallbackInfo ci){
        if(hand==Hand.MAIN_HAND && item.isOf(Hongyuan.BLADE))matrices.pop();
    }

    @Inject(method="renderItem(Lnet/minecraft/entity/LivingEntity;Lnet/minecraft/item/ItemStack;Lnet/minecraft/client/render/model/json/ModelTransformationMode;ZLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V",at=@At("HEAD"))
    private void hongyuan$mirrorGrip(net.minecraft.entity.LivingEntity actor,ItemStack stack,
            net.minecraft.client.render.model.json.ModelTransformationMode mode,boolean left,
            MatrixStack matrices,VertexConsumerProvider vertices,int light,CallbackInfo ci){
        if(!(stack.getItem() instanceof Regalia.Mirror) || !mode.isFirstPerson() || actor.isInvisible()
                || !(actor instanceof AbstractClientPlayerEntity player))return;
        var renderer=net.minecraft.client.MinecraftClient.getInstance().getEntityRenderDispatcher().getRenderer(player);
        if(!(renderer instanceof net.minecraft.client.render.entity.PlayerEntityRenderer skin))return;
        // Apply the same equip and swing matrix as the item. Align the fist with the handle centre.
        matrices.push();
        try{
            int sign=left?-1:1;
            matrices.translate(sign*6.96f/16,-7.71f/16,-13.4f/16);
            matrices.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_X.rotationDegrees(-90));
            matrices.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_Y.rotationDegrees(180));
            matrices.translate(sign*6f/16,-10f/16,0);
            if(left)skin.renderLeftArm(matrices,vertices,light,player);
            else skin.renderRightArm(matrices,vertices,light,player);
        }finally{matrices.pop();}
    }
}

package dev.hongyuan.client;

import dev.hongyuan.Hongyuan;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.rendering.v1.BuiltinItemRendererRegistry;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.item.ItemRenderer;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.client.model.*;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.*;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.util.SkinTextures;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;

/** The robe is an outer garment. Never replace a player's skin, hat or model type. */
public final class Robe {
    private static final Identifier WORLD_MODEL = Hongyuan.id("item/robe_world");
    private static final Robe WIDE = new Robe(false);
    private static final Robe SLIM = new Robe(true);

    private final PlayerEntityModel<AbstractClientPlayerEntity> layer;
    private final Identifier texture;

    private Robe(boolean slim) {
        var data=PlayerEntityModel.getTexturedModelData(new Dilation(.095f),slim);
        layer=new PlayerEntityModel<>(TexturedModelData.of(data,64,64).createModel(),slim);
        texture=Hongyuan.id("textures/entity/robe"+(slim?"_slim":"")+".png");
    }

    static void registerItem() {
        // Never share a posed sleeve with a player or a first-person hand.
        Robe display = new Robe(false);
        display.layer.rightArm.roll = .25f;
        display.layer.leftArm.roll = -.25f;
        ModelLoadingPlugin.register(ctx -> ctx.addModels(WORLD_MODEL));
        BuiltinItemRendererRegistry.INSTANCE.register(Hongyuan.ROBE, display::renderItem);
    }

    private void renderItem(ItemStack stack, ModelTransformationMode mode, MatrixStack matrices,
                            VertexConsumerProvider provider, int light, int overlay) {
        matrices.push();
        try {
            matrices.translate(.5, .5, .5);
            if (mode != ModelTransformationMode.GUI) {
                // The outer model only has a GUI transform. Delegate every other view to the
                // original generated item so that hands, drops and item frames keep their pose.
                var client = MinecraftClient.getInstance();
                var models = client.getBakedModelManager();
                var world = models.getModel(WORLD_MODEL);
                boolean left = mode == ModelTransformationMode.FIRST_PERSON_LEFT_HAND
                        || mode == ModelTransformationMode.THIRD_PERSON_LEFT_HAND;
                client.getItemRenderer().renderItem(stack, mode, left, matrices, provider, light, overlay,
                        world == null || world.isBuiltin() ? models.getMissingModel() : world);
                return;
            }
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(180));
            matrices.translate(0, -11.5 / 16, 0);
            VertexConsumerProvider cloth = stack.hasGlint()
                    ? pass -> ItemRenderer.getDirectItemGlintConsumer(provider, pass, true, true) : provider;
            renderGarment(matrices, cloth, light, overlay);
        } finally {
            matrices.pop();
        }
    }

    private void renderGarment(MatrixStack matrices, VertexConsumerProvider provider, int light, int overlay) {
        var vertices = provider.getBuffer(RenderLayer.getEntityCutoutNoCull(texture));
        layer.body.render(matrices, vertices, light, overlay);
        layer.rightArm.render(matrices, vertices, light, overlay);
        layer.leftArm.render(matrices, vertices, light, overlay);
        itemCuff(layer.rightArm, true, matrices, provider, light);
        itemCuff(layer.leftArm, false, matrices, provider, light);
        CourtDress.garment(layer, matrices, provider, light, 0, 0, 0, 0);
    }

    private static void itemCuff(ModelPart arm, boolean right, MatrixStack matrices,
                                 VertexConsumerProvider provider, int light) {
        matrices.push();
        arm.rotate(matrices);
        Attire.cuff(right, false, matrices, provider, light);
        matrices.pop();
    }

    public static Robe of(AbstractClientPlayerEntity player) {
        return player.getSkinTextures().model()==SkinTextures.Model.SLIM ? SLIM : WIDE;
    }

    private static void part(ModelPart source, ModelPart dest, MatrixStack matrices,
                             VertexConsumer vertices, int light, int overlay) {
        if(!source.visible)return;
        dest.copyTransform(source);
        dest.render(matrices,vertices,light,overlay);
    }

    void render(AbstractClientPlayerEntity player, PlayerEntityModel<?> body, MatrixStack matrices,
                VertexConsumerProvider provider, int light) {
        var vertices=provider.getBuffer(RenderLayer.getEntityCutoutNoCull(texture));
        int overlay=LivingEntityRenderer.getOverlay(player,0);
        part(body.body,layer.body,matrices,vertices,light,overlay);
        part(body.rightArm,layer.rightArm,matrices,vertices,light,overlay);
        part(body.leftArm,layer.leftArm,matrices,vertices,light,overlay);
        part(body.rightLeg,layer.rightLeg,matrices,vertices,light,overlay);
        part(body.leftLeg,layer.leftLeg,matrices,vertices,light,overlay);
    }

    public void arm(boolean right, ModelPart arm, MatrixStack matrices, VertexConsumerProvider provider, int light) {
        var vertices=provider.getBuffer(RenderLayer.getEntityCutoutNoCull(texture));
        part(arm,right?layer.rightArm:layer.leftArm,matrices,vertices,light,OverlayTexture.DEFAULT_UV);
    }
}

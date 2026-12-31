package dev.hongyuan.client;

import dev.hongyuan.Monarch;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.MobEntityRenderer;
import net.minecraft.client.render.entity.feature.HeldItemFeatureRenderer;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;

/** The NPC shares the classic player's exact dimensions, item pivots and combat poses. */
final class MonarchRenderer extends MobEntityRenderer<Monarch,PlayerEntityModel<Monarch>> {
    MonarchRenderer(EntityRendererFactory.Context context){
        super(context,new PlayerEntityModel<>(context.getPart(EntityModelLayers.PLAYER),false),.5f);
        addFeature(new Attire<>(this));
        addFeature(new HeldItemFeatureRenderer<>(this,context.getHeldItemRenderer()));
    }
    @Override public Identifier getTexture(Monarch entity){return CourtClient.LORD;}
    @Override public Vec3d getPositionOffset(Monarch entity,float delta){return Motions.entry(entity,delta);}
}

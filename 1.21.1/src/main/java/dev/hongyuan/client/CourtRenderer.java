package dev.hongyuan.client;

import dev.hongyuan.*;
import net.minecraft.client.render.*;
import net.minecraft.client.render.entity.*;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;

final class CourtRenderer<T extends PathAwareEntity> extends MobEntityRenderer<T,Figure<T>> {
    CourtRenderer(EntityRendererFactory.Context ctx){
        super(ctx,new Figure<>(),.43f);
        addFeature(new FeatureRenderer<T,Figure<T>>(this){
            @Override public void render(MatrixStack m,VertexConsumerProvider v,int light,T actor,
                    float phase,float speed,float delta,float age,float yaw,float pitch){
                if(actor.isInvisible())return;
                var lines=v.getBuffer(RenderLayer.getEntityCutout(Figure.texture(actor)));
                getContextModel().assemble(m,lines,light,OverlayTexture.DEFAULT_UV,0xffffffff,true);
                if(Motions.unlocked(actor,delta) || actor instanceof Retainer r && (r.kind()==Beast.ROOSTER||r.kind()==Beast.SERPENT) && Motions.busy(actor))
                    getContextModel().shine(m,v.getBuffer(RenderLayer.getEyes(Figure.texture(actor))));
            }
        });
    }
    @Override public boolean shouldRender(T entity,Frustum frustum,double x,double y,double z){
        if(super.shouldRender(entity,frustum,x,y,z))return true;
        if(!(entity instanceof Retainer r) || !entity.shouldRender(x,y,z) || !Motions.busy(entity))return false;
        // The hit box stays body-sized. The spear and the moving arm may still be in view.
        var box=entity.getVisibilityBoundingBox();
        var aim=Motions.aim(entity);
        if(r.kind()==Beast.SERPENT && aim!=null && entity.squaredDistanceTo(aim)<18*18)
            box=box.union(net.minecraft.util.math.Box.of(aim,1,1,1));
        return frustum.isVisible(box.expand(3.25));
    }
    @Override public Identifier getTexture(T entity){return Figure.texture(entity);}
    @Override public Vec3d getPositionOffset(T e,float delta){return Motions.entry(e,delta);}
}

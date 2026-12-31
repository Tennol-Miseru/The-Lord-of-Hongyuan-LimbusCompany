package dev.hongyuan.client;

import dev.hongyuan.*;
import net.minecraft.client.render.*;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.resource.ResourceManager;
import net.minecraft.util.math.*;
import java.util.Map;

/** Split the fabric at its physical attachment. The shoulder yoke follows the chest, the tabard follows the pelvis. */
final class CourtDress {
    private static Map<String,Surface> set=Map.of();
    static void reload(ResourceManager resources){set=Surface.load(resources,"court",set);}
    private static void part(String name,MatrixStack m,VertexConsumerProvider v,int light){
        var piece=set.get(name);
        if(piece!=null)piece.render(m,v,light,OverlayTexture.DEFAULT_UV,false);
    }
    static void render(LivingEntity e,PlayerEntityModel<?> model,MatrixStack m,VertexConsumerProvider v,int light,
                       Score.Pose pose,float age,float phase,float amplitude){
        float lift=pose==null?(e.isSprinting()?.85f:.35f*amplitude):pose.cloak()[0]*Motions.RAD;
        float twist=pose==null?0:pose.cloak()[1]*Motions.RAD;
        float wind=.021f*MathHelper.sin(age*.12f)+.13f*amplitude;
        if(e instanceof Monarch){
            m.push();model.head.rotate(m);
            part("hair",m,v,light);
            m.translate(0,-.55, .224);
            m.multiply(RotationAxis.POSITIVE_X.rotation(.04f+lift*.8f+wind-model.head.pitch*.8f));
            m.multiply(RotationAxis.POSITIVE_Y.rotation(twist*.54f-model.head.yaw*.52f));
            m.translate(0,.55,-.224);
            part("pony",m,v,light);m.pop();
        }
        garment(model,m,v,light,lift,twist,wind,age);
    }

    // A fixed idle pose uses the same coat, belt cord and hanging panels as the player.
    static void garment(PlayerEntityModel<?> model,MatrixStack m,VertexConsumerProvider v,int light,
                        float lift,float twist,float wind,float age){
        float step=Math.abs(model.leftLeg.pitch-model.rightLeg.pitch);
        float hip=Math.max(-.99f,Math.min(.55f,-.69f*model.body.pitch-.15f*step));
        m.push();model.body.rotate(m);
        part("coat",m,v,light);
        m.push();
        m.translate(0,.535,-.159f);
        m.multiply(RotationAxis.POSITIVE_X.rotation(hip));
        m.multiply(RotationAxis.POSITIVE_Y.rotation(-.24f*model.body.yaw));
        m.translate(0,-.535,.159f);
        part("front",m,v,light);
        m.translate(.056,.513,-.192);
        m.multiply(RotationAxis.POSITIVE_X.rotation(-.06f-wind*.8f));
        m.multiply(RotationAxis.POSITIVE_Z.rotation(.21f*twist+.05f*MathHelper.sin(age*.117f)));
        part("cord",m,v,light);
        m.pop();
        for(int s=-1;s<=1;s+=2){
            float lag=.022f*MathHelper.sin(age*.135f+s);
            float swing=Math.max(.015f,lift+wind+lag+.05f);
            m.push();
            m.translate(s*.164f,0,.153f);
            m.multiply(RotationAxis.POSITIVE_X.rotation(swing-model.body.pitch*.77f));
            m.multiply(RotationAxis.POSITIVE_Z.rotation(-s*(.02f+.16f*lift)));
            m.multiply(RotationAxis.POSITIVE_Y.rotation(-twist*.59f));
            m.translate(-s*.164f,0,-.153f);
            part(s<0?"trainR":"trainL",m,v,light);
            m.pop();
            m.push();
            m.translate(s*.23f,0,.13f);
            m.multiply(RotationAxis.POSITIVE_X.rotation(.06f+swing*.79f-model.body.pitch*.64f));
            m.multiply(RotationAxis.POSITIVE_Z.rotation(-s*(.07f+.36f*lift)+twist*.19f));
            m.translate(-s*.23f,0,-.13f);
            part(s<0?"tailR":"tailL",m,v,light);
            m.pop();
        }
        m.pop();
    }
}

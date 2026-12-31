package dev.hongyuan.client;

import net.minecraft.client.model.Dilation;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.SkinTextures;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerModelPart;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Private vanilla arms so the held item never mutates the F5 player renderer. */
final class GlaiveArm {
    private static final float SCALE=1.07f;
    // The entire skin and sleeve are the unmodified vanilla model parts. Both
    // classic and slim use a single 12-pixel-long cuboid for each arm.
    private record Limb(ModelPart skin,ModelPart sleeve){
        Limb(ModelPart root,String side){
            this(root.getChild(side+"_arm"),root.getChild(side+"_sleeve"));
            skin.setPivot(0,0,0);
            sleeve.setPivot(0,0,0);
        }
    }
    private static final GlaiveArm WIDE=new GlaiveArm(false),SLIM=new GlaiveArm(true);
    private final Limb right,left;
    private GlaiveArm(boolean slim){
        var root=TexturedModelData.of(PlayerEntityModel.getTexturedModelData(Dilation.NONE,slim),64,64).createModel();
        right=new Limb(root,"right");
        left=new Limb(root,"left");
    }

    static void render(AbstractClientPlayerEntity player,int side,Vector3f origin,Quaternionf blade,
                       float reach,float support,float reachForward,MatrixStack m,VertexConsumerProvider provider,int light){
        if(reach<=.001f)return;
        boolean both=player.getOffHandStack().isEmpty();
        if(!both)support=0;
        var shaft=blade.transform(new Vector3f(0,1,0));
        float active=.72f-3.84f*Choreography.ease((.84f-shaft.y)/.80f);
        float slide=(1-reach)*Choreography.ease((shaft.y-.12f)/.48f);
        float along=(active+(-10.5f-active)*slide-support*1.1f)*SCALE/16;
        // Move both grips along the *same* physical pole as it rises. This leaves
        // room for the fixed-length arms at the bottom of the first-person view.
        float slope=shaft.y-.73f*shaft.z;
        float gap=.54f-.105f*Choreography.ease(slope/.68f)-.055f*Choreography.ease((slope-.68f)/.48f);
        if(support>0 && slope>.12f && shaft.z<-.001f){
            float top=.57f+.03f*Choreography.ease((slope-.75f)/.4f);
            float limit=(top-origin.y+.73f*origin.z)/slope-gap;
            float back=Math.max(Math.min(along,limit),(-origin.z-.588f)/shaft.z);
            along+=(back-along)*support;
        }
        var rear=new Vector3f(origin).fma(along,shaft);
        m.push();
        try{
            // Remove the item basis once for both arms. Its left display has an extra
            // half-turn about the haft; the assisting hand has no additional reflection.
            if(side<0)blade.rotateY((float)Math.PI);
            m.multiply(blade.conjugate());
            // Undo the item's uniform display scale. Both vanilla arms now draw 1:1.
            m.scale(1/SCALE,1/SCALE,1/SCALE);
            if(both && (support>.001f || reachForward>.001f)){
                // At each change of direction the guide hand opens and catches the
                // shaft again. Its relaxed position stays on its own side of the view.
                var front=new Vector3f(-side*.54f,-1.02f,-.72f)
                        .lerp(new Vector3f(-side*.44f,-.31f,-1.03f),reachForward)
                        .lerp(new Vector3f(rear).fma(gap,shaft),support);
                // The catching hand comes up under the pole, below the line of sight.
                front.y-=.42f*reachForward*support*(1-support);
                draw(player,-side,origin,front,shaft,support,m,provider,light);
            }
            draw(player,side,origin,rear,shaft,1,m,provider,light);
        }finally{m.pop();}
    }
    private static Quaternionf orientation(Vector3f down){
        var front=new Vector3f(-1,0,0).cross(down).normalize();
        var across=new Vector3f(down).cross(front).normalize();
        return new Quaternionf().setFromNormalized(new Matrix3f(across,down,front));
    }
    private static final Vector3f BOTTOM=new Vector3f(0,1,-.73f).normalize();
    private static final float LENGTH=(PoleGrip.PALM+2)/16f;
    private static final float CORNER=.21f;
    private static final float R2=LENGTH*LENGTH+CORNER*CORNER;

    // Limit the rigid shoulder rotation so the back face of the arm stays outside
    // the bottom of the view. Only the direction changes. No vertices move locally.
    private static Vector3f direction(int side,Vector3f palm,Vector3f shaft,float grasp){
        var down=new Vector3f(palm).sub(side*.70f,-.72f,-.23f).normalize();
        float dot=down.dot(shaft);
        if(Math.abs(dot)>.46f)down.fma((Math.copySign(.46f,dot)-dot)*grasp,shaft).normalize();
        float height=Math.min(LENGTH,Math.max(0,BOTTOM.dot(palm)+.008f));
        float cosine=(LENGTH*height+CORNER*(float)Math.sqrt(R2-height*height))/R2;
        float normal=down.dot(BOTTOM);
        if(normal>=cosine)return down;
        var tangent=down.fma(-normal,BOTTOM);
        if(tangent.lengthSquared()<1e-7f)tangent.set(-side,0,0);
        return tangent.normalize((float)Math.sqrt(Math.max(0,1-cosine*cosine))).fma(cosine,BOTTOM);
    }
    private static void draw(AbstractClientPlayerEntity player,int side,Vector3f origin,Vector3f palm,Vector3f shaft,
                             float grasp,MatrixStack m,VertexConsumerProvider provider,int light){
        var skin=player.getSkinTextures();
        boolean slim=skin.model()==SkinTextures.Model.SLIM;
        var pair=slim?SLIM:WIDE;
        boolean right=side>0;
        var arm=right?pair.right:pair.left;
        var armRotation=orientation(direction(side,palm,shaft,grasp));
        m.push();
        try{
            m.translate(palm.x-origin.x,palm.y-origin.y,palm.z-origin.z);
            m.multiply(armRotation);
            m.translate(side*(slim?.5f:1)/16f,-PoleGrip.PALM/16f,0);
            var base=provider.getBuffer(RenderLayer.getEntitySolid(skin.texture()));
            arm.skin.render(m,base,light,OverlayTexture.DEFAULT_UV);
            if(CourtClient.robed(player)){
                Robe.of(player).arm(right,arm.skin,m,provider,light);
                Attire.cuff(right,slim,m,provider,light);
            }else if(player.isPartVisible(right?PlayerModelPart.RIGHT_SLEEVE:PlayerModelPart.LEFT_SLEEVE)){
                var outer=provider.getBuffer(RenderLayer.getEntityTranslucent(skin.texture()));
                arm.sleeve.render(m,outer,light,OverlayTexture.DEFAULT_UV);
            }
        }finally{m.pop();}
    }
}

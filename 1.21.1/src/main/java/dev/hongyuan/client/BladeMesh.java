package dev.hongyuan.client;

import dev.hongyuan.Hongyuan;
import net.fabricmc.fabric.api.client.rendering.v1.BuiltinItemRendererRegistry;
import net.fabricmc.fabric.api.resource.*;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.resource.*;
import net.minecraft.util.Identifier;
import java.util.Map;

final class BladeMesh implements SimpleSynchronousResourceReloadListener,BuiltinItemRendererRegistry.DynamicItemRenderer {
    private Map<String,Surface> mesh=Map.of();
    static void register(){
        var renderer=new BladeMesh();
        ResourceManagerHelper.get(ResourceType.CLIENT_RESOURCES).registerReloadListener(renderer);
        BuiltinItemRendererRegistry.INSTANCE.register(Hongyuan.BLADE,renderer);
    }
    public Identifier getFabricId(){return Hongyuan.id("blade_mesh");}
    public void reload(ResourceManager resources){mesh=Surface.load(resources,"blade",mesh);}
    @Override public void render(ItemStack stack,ModelTransformationMode mode,MatrixStack matrices,
                                 VertexConsumerProvider provider,int light,int overlay){
        var root=mesh.get("root");if(root==null)return;
        matrices.push();
        matrices.translate(.5,.5,.5);
        if(mode.isFirstPerson())BladeSwing.arm(mode,matrices,provider,light);
        // The shaft would shrink to less than one pixel in the inventory. Keep the world mesh unchanged.
        if(mode==ModelTransformationMode.GUI)matrices.scale(1.88f,.95f,1.54f);
        root.render(matrices,provider,light,overlay,stack.hasGlint());
        matrices.pop();
    }
}

package dev.hongyuan.client;

import dev.hongyuan.Beast;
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

/** One braided mesh for the combined and legacy bridles, in all display modes. */
final class BridleMesh implements SimpleSynchronousResourceReloadListener,BuiltinItemRendererRegistry.DynamicItemRenderer {
    private Map<String,Surface> mesh=Map.of();
    static void register(){
        var renderer=new BridleMesh();
        ResourceManagerHelper.get(ResourceType.CLIENT_RESOURCES).registerReloadListener(renderer);
        BuiltinItemRendererRegistry.INSTANCE.register(Hongyuan.BRIDLE,renderer);
        for(var beast:Beast.ROSTER)BuiltinItemRendererRegistry.INSTANCE.register(Hongyuan.PINS[beast.ordinal()],renderer);
    }
    public Identifier getFabricId(){return Hongyuan.id("bridle_mesh");}
    public void reload(ResourceManager resources){
        // Only the root is submitted. The optional inverted shell belongs to entity outlines.
        mesh=Surface.load(resources,"bridle",mesh,false);
    }
    @Override public void render(ItemStack stack,ModelTransformationMode mode,MatrixStack matrices,
                                 VertexConsumerProvider provider,int light,int overlay){
        var root=mesh.get("root");if(root==null)return;
        matrices.push();
        matrices.translate(.5,.5,.5);
        root.render(matrices,provider,light,overlay,stack.hasGlint());
        matrices.pop();
    }
}

package dev.hongyuan.qa;

import dev.hongyuan.Film;
import net.minecraft.client.util.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(Window.class)
abstract class OffscreenWindow {
    @Inject(method="swapBuffers",at=@At("HEAD"),cancellable=true)
    private void noPresentation(CallbackInfo ci) {
        if(!Film.offscreen)return;
        GLFW.glfwPollEvents();
        RenderSystem.replayQueue();
        ci.cancel();
    }
}

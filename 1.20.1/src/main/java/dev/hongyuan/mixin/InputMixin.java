package dev.hongyuan.mixin;

import dev.hongyuan.*;
import dev.hongyuan.client.CourtClient;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(MinecraftClient.class)
abstract class InputMixin {
    @Inject(method="doAttack",at=@At("HEAD"),cancellable=true)
    private void hongyuan$slash(CallbackInfoReturnable<Boolean> cir){
        MinecraftClient mc=(MinecraftClient)(Object)this;
        if(CourtClient.holdsBlade(mc)){
            ClientPlayNetworking.send(new Signal.Input(Signal.Input.ATTACK));
            cir.setReturnValue(true);
        }
    }
    // Vanilla checks the held button again after doAttack. Keep that second path
    // from mining the floor between swings. Returning false preserves its normal cancel path.
    @ModifyVariable(method="handleBlockBreaking",at=@At("HEAD"),argsOnly=true,ordinal=0)
    private boolean hongyuan$keepGround(boolean breaking){
        return breaking && !CourtClient.holdsBlade((MinecraftClient)(Object)this);
    }
    @Inject(method="doItemUse",at=@At("HEAD"),cancellable=true)
    private void hongyuan$order(CallbackInfo ci){
        MinecraftClient mc=(MinecraftClient)(Object)this;
        if(CourtClient.holdsBlade(mc)){
            if(!CourtClient.held){
                CourtClient.pollSkillSwitch(mc);
                // Sample the modifier with the click, before the server's sneak flag can lag a tick.
                int action=mc.options.sneakKey.isPressed()?Signal.Input.SNEAK_USE:Signal.Input.USE;
                ClientPlayNetworking.send(new Signal.Input(action));
            }
            CourtClient.held=true;
            ci.cancel();
        }
    }
}

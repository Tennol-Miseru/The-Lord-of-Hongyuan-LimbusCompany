package dev.hongyuan.mixin;

import java.util.Map;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Several weapons use V. Minecraft's per-key map only retains one binding.
 * Forward a missed edge to this mod's own binding, respecting rebinds, including mouse buttons.
 * Gameplay handlers still check the active weapon, UI and connection. */
@Mixin(KeyBinding.class)
abstract class SkillBindingMixin {
    @Shadow @Final private static Map<String,KeyBinding> KEYS_BY_ID;
    @Shadow @Final private static Map<InputUtil.Key,KeyBinding> KEY_TO_BINDINGS;
    @Shadow private int timesPressed;

    @Unique private static KeyBinding hongyuan$secondary(InputUtil.Key key) {
        KeyBinding own=KEYS_BY_ID.get("key.hongyuan.switch_skill");
        return own!=null && own!=KEY_TO_BINDINGS.get(key) && !own.isUnbound()
            && KeyBindingHelper.getBoundKeyOf(own).equals(key) ? own : null;
    }
    @Inject(method="setKeyPressed",at=@At("HEAD"))
    private static void hongyuan$pressed(InputUtil.Key key, boolean down, CallbackInfo ci) {
        var own=hongyuan$secondary(key);
        if (own!=null) own.setPressed(down);
    }
    @Inject(method="onKeyPressed",at=@At("HEAD"))
    private static void hongyuan$click(InputUtil.Key key, CallbackInfo ci) {
        var own=hongyuan$secondary(key);
        if (own!=null) ((SkillBindingMixin)(Object)own).timesPressed++;
    }
}

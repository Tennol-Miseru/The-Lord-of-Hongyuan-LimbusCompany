package dev.hongyuan.mixin;

import dev.hongyuan.*;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.screen.slot.Slot;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(HandledScreen.class)
abstract class SlotMixin {
    @Shadow private Slot getSlotAt(double x,double y){throw new AssertionError();}
    @Inject(method="mouseClicked",at=@At("HEAD"),cancellable=true)
    private void hongyuan$pin(double x,double y,int button,CallbackInfoReturnable<Boolean> cir){
        if(button!=1)return;
        var player=MinecraftClient.getInstance().player;
        if(player==null || player.isSpectator() || !player.currentScreenHandler.getCursorStack().isEmpty())return;
        Slot slot=getSlotAt(x,y);
        if(slot==null || !(slot.getStack().getItem() instanceof Regalia.Pin) && !slot.getStack().isOf(Hongyuan.BRIDLE))return;
        var inv=player.getInventory();
        // A creative inventory wraps player slots and assigns different display indices.
        for(int i=0;i<inv.size();i++)if(slot.getStack()==inv.getStack(i)){
            ClientPlayNetworking.send(new Signal.Input(i));cir.setReturnValue(true);return;
        }
    }
}

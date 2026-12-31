package dev.hongyuan.mixin;

import dev.hongyuan.Hongyuan;
import dev.hongyuan.Monarch;
import dev.hongyuan.Retainer;
import dev.hongyuan.client.Motions;
import net.minecraft.client.sound.EntityTrackingSoundInstance;
import net.minecraft.client.sound.MovingSoundInstance;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.math.random.Random;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Vanilla tracks the entity. Add the same short presentation offset as both actor renderers. */
@Mixin(EntityTrackingSoundInstance.class)
abstract class TrackedVoiceMixin extends MovingSoundInstance {
    @Shadow @Final private Entity entity;
    protected TrackedVoiceMixin(SoundEvent sound,SoundCategory category,Random random){
        super(sound,category,random);
    }
    @Inject(method={"<init>","tick"},at=@At("RETURN"))
    private void hongyuan$followVisibleSpeaker(CallbackInfo ci){
        if(!(entity instanceof Retainer || entity instanceof Monarch) || entity.isRemoved()
                || !Hongyuan.MOD.equals(getId().getNamespace()))return;
        var offset=Motions.entry((LivingEntity)entity,1);
        x=entity.getX()+offset.x;
        y=entity.getEyeY()-.12+offset.y;
        z=entity.getZ()+offset.z;
    }
}

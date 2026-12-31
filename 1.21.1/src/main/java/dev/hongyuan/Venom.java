package dev.hongyuan;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.*;

final class Venom extends StatusEffect {
    Venom(){super(StatusEffectCategory.HARMFUL,0x9631c9);}
    @Override public boolean canApplyUpdateEffect(int ticks,int amplifier){return ticks%Math.max(8,20-amplifier*4)==0;}
    @Override public boolean applyUpdateEffect(LivingEntity victim,int amplifier){
        if(!victim.getWorld().isClient)victim.damage(victim.getDamageSources().magic(),1+amplifier*.5f);
        return true;
    }
}

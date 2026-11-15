package com.bich.shenron.mixin;

import com.bich.shenron.combat.RealityInversion;
import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.spongepowered.asm.mixin.Mixin;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

@Mixin(Mob.class)
public abstract class RealityMobMixin {
    @WrapMethod(method="doHurtTarget")
    private boolean shenron$reverseAttack(Entity victim,Operation<Boolean> original){
        Mob mob=(Mob)(Object)this;
        if(!mob.level().isClientSide&&!RealityInversion.bypassed()&&RealityInversion.affected(mob)&&victim instanceof LivingEntity living
                &&!mob.isAlliedTo(living)&&!living.isAlliedTo(mob)){
            float amount=(float)Math.abs(RealityInversion.raw(()->mob.getAttributeValue(Attributes.ATTACK_DAMAGE)));
            RealityInversion.healAttack(living,amount);return true;
        }
        if(mob instanceof ShenronBossEntity boss&&boss.isFinalRage())return RealityInversion.raw(()->original.call(victim));
        return original.call(victim);
    }
}

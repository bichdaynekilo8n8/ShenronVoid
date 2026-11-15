package com.bich.shenron.mixin;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.RealityInversion;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

@Mixin(LivingEntity.class)
public abstract class RealityLivingMixin {
    @Unique private static boolean shenron$healingLogged;
    @WrapMethod(method="getAttributeValue")
    private double shenron$attribute(Holder<Attribute> attribute,Operation<Double> original){
        double value=RealityInversion.raw(()->original.call(attribute));
        return RealityInversion.attribute((LivingEntity)(Object)this,attribute,value);
    }
    @Inject(method="getAttribute",at=@At("RETURN"))
    private void shenron$attributeOwner(Holder<Attribute> attribute,CallbackInfoReturnable<net.minecraft.world.entity.ai.attributes.AttributeInstance> c){
        RealityInversion.owner((LivingEntity)(Object)this,c.getReturnValue());
    }
    @WrapMethod(method="hurt")
    private boolean shenron$normalDefenses(DamageSource source,float amount,Operation<Boolean> original){
        return RealityInversion.raw(()->original.call(source,amount));
    }
    @ModifyVariable(method="travel",at=@At("HEAD"),argsOnly=true)
    private Vec3 shenron$reverseTravel(Vec3 input){
        return RealityInversion.affected((LivingEntity)(Object)this)?input.scale(-1):input;
    }
    @WrapMethod(method="setHealth")
    private void shenron$directHealing(float value,Operation<Void> original){
        LivingEntity entity=(LivingEntity)(Object)this;
        if (!Float.isFinite(value) && RealityInversion.affected(entity)) return;
        boolean reverse=!entity.level().isClientSide&&!RealityInversion.bypassed()&&RealityInversion.affected(entity)&&value>entity.getHealth();
        if(reverse){
            if (!shenron$healingLogged) {
                shenron$healingLogged = true;
                ShenronMod.LOGGER.debug("[P0/Mixin] LivingEntity inverted healing hook active");
            }
            float amount=value-entity.getHealth();
            RealityInversion.bypass(()->entity.hurt(RealityInversion.reversedHealing(entity),amount));
        }else original.call(value);
    }
}

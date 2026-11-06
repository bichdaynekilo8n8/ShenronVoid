package com.bich.shenron.mixin;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.RealityInversion;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Direct AttributeInstance queries (including /attribute) see signed values without saving them. */
@Mixin(AttributeInstance.class)
public abstract class RealityAttributeMixin {
    @Unique private static boolean shenron$attributeLogged;
    @Inject(method="getValue",at=@At("RETURN"),cancellable=true)
    private void shenron$value(CallbackInfoReturnable<Double> c){
        double original = c.getReturnValue();
        double adjusted = RealityInversion.instanceValue((AttributeInstance)(Object)this, original);
        if (original != adjusted && !shenron$attributeLogged) {
            shenron$attributeLogged = true;
            ShenronMod.LOGGER.debug("[P0/Mixin] AttributeInstance inverted value hook active");
        }
        c.setReturnValue(adjusted);
    }
}

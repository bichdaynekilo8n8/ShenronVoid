package com.bich.shenron.mixin.client;

import com.bich.shenron.odm.ODMPlayerAnimations;
import com.bich.shenron.odm.PrototypeOdmArms;
import com.bich.shenron.odm.OdmHarness;
import com.bich.shenron.odm.OdmItems;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerModel.class)
abstract class ODMPlayerAnimationMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void shenron$odm$aimGrip(LivingEntity entity, float limbSwing, float limbSwingAmount, float age,
                                    float yaw, float pitch, CallbackInfo ci) {
        if (!(entity instanceof AbstractClientPlayer player) || !ODMPlayerAnimations.proceduralAim(player)) return;
        PlayerModel<?> model = (PlayerModel<?>) (Object) this;
        if (OdmItems.isAPG(OdmHarness.getGear(player).getItem())) PrototypeOdmArms.poseApgArms(model, player);
        else PrototypeOdmArms.poseArms(model, player);
    }
}

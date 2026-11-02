package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

/**
 * Chấn Thương: a short-lived injury after Lindver's spear impalement.
 * Visible as its own harmful status instead of impersonating vanilla Weakness.
 */
public final class LindverTraumaEffect extends MobEffect {
    public LindverTraumaEffect() {
        super(MobEffectCategory.HARMFUL, 0xBE315F);
        addAttributeModifier(Attributes.MOVEMENT_SPEED,
                ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "trauma_movement"),
                -0.15D, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        addAttributeModifier(Attributes.ATTACK_SPEED,
                ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "trauma_attack"),
                -0.15D, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    }
}

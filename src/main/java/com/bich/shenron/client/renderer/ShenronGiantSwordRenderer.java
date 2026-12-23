package com.bich.shenron.client.renderer;

import com.bich.shenron.client.model.ShenronGiantSwordGeoModel;
import com.bich.shenron.entity.ShenronGiantSwordEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/** The tracked caster renders the sword in its hand. This entity supplies the cast state. */
public final class ShenronGiantSwordRenderer extends GeoEntityRenderer<ShenronGiantSwordEntity> {

    public ShenronGiantSwordRenderer(EntityRendererProvider.Context context) {
        super(context, new ShenronGiantSwordGeoModel());
    }

    @Override
    public void render(ShenronGiantSwordEntity sword, float yaw, float partialTick,
                       PoseStack poseStack, MultiBufferSource buffers, int packedLight) {
        if (sword.canceled() || !(sword.level().getEntity(sword.getCasterId())
                instanceof com.bich.shenron.entity.ShenronBossEntity caster)) return;
        double age = sword.poseTime(partialTick);
        var sample = com.bich.shenron.combat.ShenronSwordPose.sample(age, sword.floorPixels());
        var direction = net.minecraft.world.phys.Vec3.directionFromRotation(0, sword.getFacingYaw());
        var anchor = caster.getPosition(partialTick);
        double scale = com.bich.shenron.combat.CastingSockets.SHENRON_SCALE * caster.getScale();
        var root = com.bich.shenron.combat.CastingSockets.sword(
                com.bich.shenron.combat.CastingSockets.Socket.WEAPON_GRIP, anchor, direction, scale, sample);
        var tip = com.bich.shenron.combat.CastingSockets.sword(
                com.bich.shenron.combat.CastingSockets.Socket.WEAPON_EDGE, anchor, direction, scale, sample);
        double formed = com.bich.shenron.combat.ShenronSwordRules.formation(age);
        if (age < com.bich.shenron.combat.ShenronSwordRules.LOCK) {
            PhotonSkillVfx.model(PhotonSkillVfx.Asset.SHIELD_ASSEMBLY, sword.getUUID(), root, tip.subtract(root),
                    .7 + formed, .8 + formed * 2, .7 + formed, formed * .82, age, PhotonSkillVfx.Priority.BODY);
        } else if (!sword.isImpacted()) {
            double range = com.bich.shenron.combat.ShenronSwordRules.RANGE;
            PhotonSkillVfx.model(PhotonSkillVfx.Asset.SWORD_TELEGRAPH, sword.getUUID(), anchor.add(0, .045, 0),
                    direction, range, 1, range, .62, age, PhotonSkillVfx.Priority.CUE);
            PhotonSkillVfx.model(PhotonSkillVfx.Asset.SWORD_WAKE, sword.getUUID(), root.lerp(tip, .7),
                    tip.subtract(root), scale * 2.3, scale * .65, scale * 4, formed * .77,
                    age, PhotonSkillVfx.Priority.BODY);
        }
        // GeckoLib's hand layer renders the blade model at the same grip.
    }
}

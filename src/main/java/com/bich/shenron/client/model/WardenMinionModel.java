package com.bich.shenron.client.model;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.WardenMinionEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.model.GeoModel;

public final class WardenMinionModel extends GeoModel<WardenMinionEntity> {
    private static final ResourceLocation MODEL = asset("geo/entity/warden_minion.geo.json");
    private static final ResourceLocation TEXTURE = asset("textures/entity/warden_minion.png");
    private static final ResourceLocation ANIMATIONS = asset("animations/entity/warden_minion.animation.json");

    @Override @Deprecated public ResourceLocation getModelResource(WardenMinionEntity entity) { return MODEL; }
    @Override @Deprecated public ResourceLocation getTextureResource(WardenMinionEntity entity) { return TEXTURE; }
    @Override public ResourceLocation getAnimationResource(WardenMinionEntity entity) { return ANIMATIONS; }

    @Override
    public void setCustomAnimations(WardenMinionEntity entity, long instanceId, AnimationState<WardenMinionEntity> state) {
        super.setCustomAnimations(entity, instanceId, state);
        var angles = state.getData(DataTickets.ENTITY_MODEL_DATA);
        boolean look = angles != null && entity.hasPose(Pose.STANDING) && !entity.isDeadOrDying();
        getBone("AllaHead").ifPresent(head -> {
            head.setRotX(look ? Mth.clamp(angles.headPitch(), -35, 35) * Mth.DEG_TO_RAD : 0);
            head.setRotY(look ? Mth.clamp(angles.netHeadYaw(), -45, 45) * Mth.DEG_TO_RAD : 0);
        });
    }

    private static ResourceLocation asset(String path) {
        return ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, path);
    }
}

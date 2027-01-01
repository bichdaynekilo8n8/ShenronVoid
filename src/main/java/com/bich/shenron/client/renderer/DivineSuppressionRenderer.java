package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.DivineSuppression;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import org.joml.Quaternionf;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static com.bich.shenron.combat.PunishmentTimeline.fade;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class DivineSuppressionRenderer {
    private static final Map<UUID, Long> RESIDUE = new HashMap<>();
    private static ClientLevel level;
    private static boolean localImpact;

    private DivineSuppressionRenderer() {}

    @SubscribeEvent public static void tick(ClientTickEvent.Post ignored) {
        var mc = Minecraft.getInstance();
        if (level != mc.level) {
            clear();
            level = mc.level;
        }
        if (level == null || mc.player == null || mc.isPaused()) return;
        int age = DivineSuppression.age(mc.player);
        if (age < 0) localImpact = false;
        else if (!localImpact && age <= 2) {
            mc.player.setDeltaMovement(mc.player.getDeltaMovement().multiply(0, 1, 0));
            localImpact = true;
        }
        long now = level.getGameTime();
        RESIDUE.entrySet().removeIf(entry -> {
            var player = level.getPlayerByUUID(entry.getKey());
            if (player != null && DivineSuppression.age(player) >= 0) return false;
            VfxDirector.stopBurst(CombatBursts.Cue.PUNISHMENT_SOUL, entry.getKey());
            return true;
        });
        for (var player : level.players()) {
            int hit = DivineSuppression.age(player);
            if (hit < 0 || hit > 4 || RESIDUE.containsKey(player.getUUID()) || player.distanceToSqr(mc.player) > 30 * 30) continue;
            Vec3 at = player == mc.player && mc.options.getCameraType().isFirstPerson()
                    ? player.getEyePosition().add(player.getLookAngle().scale(.95)).add(0, -.41, 0)
                    : player.position().add(0, player.getBbHeight() * .69, 0);
            if (CombatBursts.play(CombatBursts.Cue.PUNISHMENT_SOUL, player.getUUID(), now, at, Vec3.ZERO))
                RESIDUE.put(player.getUUID(), now);
        }
    }

    @SubscribeEvent public static void player(RenderPlayerEvent.Post event) {
        if (!CinematicRenderPipeline.mainView()) return;
        var mc = Minecraft.getInstance();
        var player = event.getEntity();
        if (!(player instanceof net.minecraft.client.player.AbstractClientPlayer actor)
                || player.isInvisible() || player.isSpectator()
                || player == mc.player && mc.options.getCameraType().isFirstPerson()) return;
        int hit = DivineSuppression.age(player);
        if (hit < 0) return;
        var eye = mc.gameRenderer.getMainCamera().getPosition();
        if (eye.distanceToSqr(player.position()) > 33 * 33) return;
        double age = hit + event.getPartialTick();
        double yaw = Math.toRadians(Mth.rotLerp(event.getPartialTick(), player.yBodyRotO, player.yBodyRot));
        var body = player.position().add(0, player.getBbHeight() * .65, 0);
        var behind = body.add(Math.sin(yaw) * .51, -.16, -Math.cos(yaw) * .51);
        var rotation = new Quaternionf().rotationY((float)-yaw).rotateX((float)Math.PI * .5f);
        SovereignAssetRenderer.submitRotated(SkillMeshes.Asset.PUNISHMENT_CONDEMN, player.getUUID(), behind, rotation,
                .91, 1, .91, .63 * (1 - fade(age, 10, 27)), age, SkillMeshes.Priority.BODY, eye.distanceTo(behind));
        if (age < 6 && !CinematicMaterials.reduced()) {
            var arc = body.add(.36 * Math.cos(age + yaw), -.54, -.28 * Math.sin(age + yaw));
            SovereignAssetRenderer.submitRotated(SkillMeshes.Asset.PUNISHMENT_BOLT, player.getUUID(), arc, rotation.identity().rotationY((float)(yaw + age)),
                    .88, player.getBbHeight() * .68, .88, .68 * (1 - fade(age, 0, 6)), age,
                    SkillMeshes.Priority.BODY, eye.distanceTo(arc));
        }

        double drift = fade(age, 0, 3) * (1 - fade(age, 4, 11));
        if (drift < .015 || CinematicMaterials.reduced() || eye.distanceToSqr(player.position()) < 2.5 * 2.5) return;
        var pose = event.getPoseStack();
        pose.pushPose();
        try {
            pose.translate(.48 * drift * Math.cos(yaw), .26 * drift, .48 * drift * Math.sin(yaw));
            pose.mulPose(Axis.YP.rotation((float)(Math.PI - yaw + .19 * drift)));
            pose.scale(-.941f, -.941f, .941f);
            pose.translate(0, -1.501, 0);
            var texture = event.getRenderer().getTextureLocation(actor);
            var material = ShaderPackState.active() ? RenderType.entityTranslucent(texture)
                    : RenderType.entityTranslucentEmissive(texture);
            int alpha = (int)(104 * drift);
            event.getRenderer().getModel().renderToBuffer(pose, event.getMultiBufferSource().getBuffer(material),
                    LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, alpha << 24 | 0xcd9af9);
        } finally {
            pose.popPose();
        }
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut ignored) {
        clear();
        level = null;
    }

    private static void clear() {
        for (var owner : RESIDUE.keySet()) VfxDirector.stopBurst(CombatBursts.Cue.PUNISHMENT_SOUL, owner);
        RESIDUE.clear();
        localImpact = false;
    }
}

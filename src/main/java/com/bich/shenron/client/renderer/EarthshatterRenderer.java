package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.event.ShenronDeathCameraShake;
import com.bich.shenron.combat.EarthshatterSource;
import com.bich.shenron.combat.EarthshatterWave;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static com.bich.shenron.client.renderer.SkillMeshes.*;
import static com.bich.shenron.client.renderer.SkillMeshes.Asset.*;
import static com.bich.shenron.client.renderer.SkillMeshes.Priority.*;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class EarthshatterRenderer {
    private record Scene(EarthshatterSource source, EarthshatterSource.GroundImpact impact) {}
    private static final Map<UUID, Scene> SCENES = new LinkedHashMap<>();
    private static ClientLevel level;
    private EarthshatterRenderer() {}

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        var game = Minecraft.getInstance();
        if (level != game.level) {
            level = game.level;
            SCENES.clear();
        }
        if (level == null || game.player == null) return;
        var eye = game.gameRenderer.getMainCamera().getPosition();
        SCENES.values().removeIf(scene -> !scene.source.earthshatterVisible(scene.impact));
        for (var source : EarthshatterSource.nearby(level, new AABB(eye, eye).inflate(74))) {
            if (SCENES.size() >= 3) break;
            var impact = source.groundImpact();
            if (!source.earthshatterVisible(impact) || SCENES.containsKey(source.getUUID())) continue;
            SCENES.put(source.getUUID(), new Scene(source, impact));
            boolean giant = source.earthshatterProfile() == EarthshatterWave.Profile.SOVEREIGN;
            if (level.getGameTime() - impact.tick() <= 3) {
                ClientLevel current = level;
                double radius = sceneRadius(source);
                CombatVfxReceipts.play(level, "shared/energy_impact", source.getUUID(), impact.tick(), 0, impact.tick(),
                        16, impact.point(), null, Math.min(radius * .25, 4), 0xd8afff, 1.12);
                CombatVfxReceipts.play(level, "shared/crystal_debris", source.getUUID(), impact.tick(), 1, impact.tick(),
                        24, impact.point(), null, Math.min(radius * .18, 3.2), 0xb38cd8, .84);
                ShenronDeathCameraShake.register(current, impact.point(), giant ? 26 : 22, 0, giant ? 38 : 23,
                        giant ? 1.1F : .62F, () -> Minecraft.getInstance().level == current && source.earthshatterVisible(impact));
            }
        }
    }

    private static double sceneRadius(EarthshatterSource source) { return source.earthshatterProfile().radius(); }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (!frame(event) || level == null || level != Minecraft.getInstance().level) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        SCENES.forEach((id, scene) -> {
            double age = scene.source.earthshatterAge(scene.impact, partial);
            double t = Math.clamp(age / EarthshatterWave.DURATION, 0, 1);
            double radius = Math.max(.4, scene.source.earthshatterProfile().radius() * Math.min(1, t * 2.5));
            ground(SWORD_FAULT, id, scene.impact.point().add(0, .045, 0), radius, radius, 1 - t, age, CUE);
            if (age < 18) model(SHADOW_COAT, id, scene.impact.point(), FORWARD,
                    radius * .6, 1 + age * .14, radius * .6, .68 * (1 - age / 18), age, DECORATION);
        });
    }
}

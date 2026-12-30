package com.bich.shenron.client.temporal;

import com.bich.shenron.temporal.TemporalDomain;
import com.bich.shenron.temporal.TemporalDomainClock;
import com.bich.shenron.temporal.TemporalDominion;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.bich.shenron.client.renderer.SkillMeshes;

/** Skill 30 uses the authoritative domain snapshots, plus a client-only closing animation. */
@EventBusSubscriber(modid = "shenronvoid", value = Dist.CLIENT)
public final class TemporalDomainRenderer {
    private static final int COLLAPSE_TICKS = 24;
    private static final int MAX_VISIBLE = 3;
    private static final double DRAW_DISTANCE = 288;
    private static final Map<UUID, Scene> SCENES = new HashMap<>();
    private static final ArrayList<Scene> VISIBLE = new ArrayList<>(MAX_VISIBLE);
    private static ClientLevel level;

    private static final class Scene {
        TemporalDomain.Field field;
        TemporalDomainFootprint footprint;
        final Vec3 origin;
        final double seed;
        long closing = Long.MAX_VALUE;

        Scene(TemporalDomain.Field field) {
            this.field = field;
            origin = Vec3.atBottomCenterOf(field.center());
            seed = (field.owner().hashCode() & 1023) * Math.TAU / 1024;
        }

        boolean accepts(TemporalDomain.Field update) {
            return field.castStart() == update.castStart() && field.center().equals(update.center())
                    && field.altarLayout() == update.altarLayout();
        }

        void close(long now, Minecraft game) {
            if (closing != Long.MAX_VALUE) return;
            closing = field.charging() ? now : Math.min(now, field.activeStart() + TemporalDomainClock.DURATION);
            if (!field.charging() && footprint != null && game.player != null
                    && horizontalDistance(game.player.position(), origin) <= TemporalDomainClock.RADIUS + 12) {
                Vec3 ear = game.player.position();
                Vec3 sound = ear.add(origin.subtract(ear).multiply(1, 0, 1).normalize().scale(5));
                level.playLocalSound(sound.x, sound.y + 1, sound.z, SoundEvents.AMETHYST_BLOCK_BREAK,
                        SoundSource.HOSTILE, .85F, .62F, false);
            }
        }
    }

    private TemporalDomainRenderer() {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft game = Minecraft.getInstance();
        if (level != game.level) reset(game.level);
        if (level == null) return;
        long now = level.getGameTime();
        var snapshots = TemporalDomain.fields(level);
        if (game.player != null) snapshots.stream()
                .filter(field -> field.charging() || field.active(now))
                .filter(field -> field.center().distToCenterSqr(game.player.position()) <= 110 * 110)
                .sorted(Comparator.comparingDouble(field -> field.center().distToCenterSqr(game.player.position())))
                .limit(MAX_VISIBLE).forEach(field -> {
                    var origin = Vec3.atBottomCenterOf(field.center()).add(0, 2.3, 0);
                    var key = com.bich.shenron.client.renderer.CombatVfxReceipts.key("shared/dimensional_rift",
                            field.owner(), field.castStart(), 30);
                    com.bich.shenron.client.renderer.CombatVfxReceipts.sustain(level, key,
                            new com.bich.shenron.client.renderer.VfxAttachment.World(origin), null, 3.2,
                            field.charging() ? 0xb5b5f6 : 0xa5d7ea, field.charging() ? .35 : .56, true);
                });
        for (var field : snapshots) {
            if (!field.charging() && !field.active(now) && now >= field.activeStart() + TemporalDomainClock.DURATION) continue;
            var existing = SCENES.get(field.owner());
            if (existing == null || !existing.accepts(field)) {
                SCENES.put(field.owner(), new Scene(field));
            } else {
                existing.field = field;
                existing.closing = Long.MAX_VALUE;
            }
        }
        var scenes = SCENES.values().iterator();
        while (scenes.hasNext()) {
            Scene scene = scenes.next();
            if (snapshots.stream().noneMatch(field -> field.owner().equals(scene.field.owner()))
                    || !scene.field.charging() && now >= scene.field.activeStart() + TemporalDomainClock.DURATION) {
                scene.close(now, game);
            }
            if (scene.closing != Long.MAX_VALUE && now - scene.closing >= COLLAPSE_TICKS) {
                scenes.remove();
            } else if (scene.footprint != null && scene.closing == Long.MAX_VALUE && game.player != null
                    && horizontalDistance(game.player.position(), scene.origin) <= DRAW_DISTANCE) {
                scene.footprint.sampleGround(level, 24);
            }
        }
    }

    @SubscribeEvent
    public static void disconnect(ClientPlayerNetworkEvent.LoggingOut event) { reset(null); }

    private static void reset(ClientLevel next) {
        SCENES.clear();
        VISIBLE.clear();
        level = next;
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (!SkillMeshes.frame(event) || SCENES.isEmpty()) return;
        Minecraft game = Minecraft.getInstance();
        if (level == null || game.level != level) return;
        double now = level.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camera = event.getCamera().getPosition();
        VISIBLE.clear();
        double r = TemporalDomainClock.RADIUS;
        for (Scene scene : SCENES.values()) {
            Vec3 origin = scene.origin;
            if (horizontalDistance(camera, origin) > DRAW_DISTANCE) continue;
            var bounds = new AABB(origin.x - r, level.getMinBuildHeight(), origin.z - r,
                    origin.x + r, level.getMaxBuildHeight(), origin.z + r);
            if (event.getFrustum().isVisible(bounds)) VISIBLE.add(scene);
        }
        if (VISIBLE.isEmpty()) return;
        VISIBLE.sort(Comparator.comparingDouble(scene -> horizontalDistance(camera, scene.origin)));
        for (int i = Math.min(MAX_VISIBLE, VISIBLE.size()) - 1; i >= 0; i--) {
            Scene scene = VISIBLE.get(i);
            if (scene.footprint == null) scene.footprint = new TemporalDomainFootprint(level, scene.field);
            scene.footprint.cull(event.getFrustum());
            double time = Math.min(now, scene.closing);
            double closing = scene.closing == Long.MAX_VALUE ? 0 : Math.clamp((now - scene.closing) / COLLAPSE_TICKS, 0, 1);
            double charge = scene.field.charging() ? Math.clamp((time - scene.field.castStart()) / TemporalDomainClock.CAST, 0, 1) : 1;
            double age = scene.field.charging() ? -1 : Math.clamp(time - scene.field.activeStart(), 0, TemporalDomainClock.DURATION);
            TemporalGeometry.domain(scene.footprint, charge, age, closing, horizontalDistance(camera, scene.origin) < 165);
        }
        VISIBLE.clear();
    }

    private static double horizontalDistance(Vec3 a, Vec3 b) { return Math.hypot(a.x - b.x, a.z - b.z); }

    @SubscribeEvent
    public static void fog(ViewportEvent.ComputeFogColor event) {
        var player = Minecraft.getInstance().player;
        if (player == null || !TemporalDomain.affected(player)) return;
        float amount = (float) (.12 + .20 * (1 - TemporalDominion.rate(player)));
        event.setRed(event.getRed() * (1 - amount) + .14F * amount);
        event.setGreen(event.getGreen() * (1 - amount) + .24F * amount);
        event.setBlue(event.getBlue() * (1 - amount) + .42F * amount);
    }
}

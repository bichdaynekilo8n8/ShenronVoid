package com.bich.shenron.client.temporal;

import com.bich.shenron.client.renderer.PhotonSkillVfx;
import com.bich.shenron.temporal.TemporalDomain;
import com.bich.shenron.temporal.TemporalDomainClock;
import com.bich.shenron.temporal.TemporalDominion;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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

import static com.bich.shenron.client.renderer.PhotonSkillVfx.Asset.*;
import static com.bich.shenron.client.renderer.PhotonSkillVfx.Priority.*;
import static com.bich.shenron.client.renderer.PhotonSkillVfx.*;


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
        if (!frame(event) || level == null || level != Minecraft.getInstance().level) return;
        double now = level.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camera = event.getCamera().getPosition();
        VISIBLE.clear();
        for (Scene scene : SCENES.values())
            if (horizontalDistance(camera, scene.origin) < DRAW_DISTANCE) VISIBLE.add(scene);
        VISIBLE.sort(Comparator.comparingDouble(scene -> horizontalDistance(camera, scene.origin)));
        for (int i = 0; i < Math.min(MAX_VISIBLE, VISIBLE.size()); i++) {
            Scene scene = VISIBLE.get(i);
            if (scene.footprint == null) scene.footprint = new TemporalDomainFootprint(level, scene.field);
            double t = Math.min(now, scene.closing);
            double age = t - scene.field.castStart();
            double fade = scene.closing == Long.MAX_VALUE ? 1 : 1 - (now - scene.closing) / COLLAPSE_TICKS;
            double charge = scene.field.charging() ? Math.clamp(age / TemporalDomainClock.CAST, 0, 1) : 1;
            com.bich.shenron.client.renderer.FractureLens.skill(scene.origin.add(0, 2, 0), 36, .28 * fade * charge, age, false);
            var key = new PhotonSkillVfx.Key(scene.field.owner(), scene.field.castStart(), 0);
            double radius = TemporalDomainClock.RADIUS;
            if (!scene.footprint.clipped()) {
                ground(DOMAIN_CLOCK, key, scene.origin.add(0, .052, 0), radius, radius, fade * .62, age, CUE);
                model(DOMAIN_WALL, key, scene.origin, FORWARD, radius, 9 + charge * 14, radius, fade * .66, age, CUE);
            } else {
                var edges = scene.footprint.edges;
                scene.footprint.cull(event.getFrustum());
                for (int e = 0; e < edges.size(); e++) {
                    var edge = edges.get(e);
                    Vec3 a = scene.origin.add(edge.a().raised(.05)), b = scene.origin.add(edge.b().raised(.05));
                    if (a.distanceToSqr(camera) > 108 * 108) continue;
                    beam(BEAM_PLASMA, new PhotonSkillVfx.Key(key, 0, e), a, b, .09 + .07 * charge,
                            fade * .78, age, CUE);
                }
                ground(DOMAIN_CLOCK, key, scene.origin.add(0, .06, 0), 4 + 13 * charge,
                        4 + 13 * charge, fade * .65, age, BODY);
            }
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

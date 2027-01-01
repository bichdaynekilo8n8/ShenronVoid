package com.bich.shenron.client.renderer;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.phys.Vec3;

import java.util.List;

final class SharedVfxArt {
    static final String MOTION = "vfx/shared/motion";
    static final String BEAM = "entity/phase3_beam_plasma";
    static final String BOLT = "vfx/gateway/bolt";
    static final String SURFACE = "effect/celestial_portal";
    static final String VEIL = "vfx/gateway/veil";

    static ResourceLocation texture(String path) {
        return ResourceLocation.fromNamespaceAndPath("shenronvoid", "textures/" + path + ".png");
    }

    static void textures(java.util.Set<ResourceLocation> paths, SharedVfx.Preset preset) {
        for (String path : List.of(BEAM, BOLT, SURFACE, VEIL, "particle/area_curse_shockwave",
                "particle/abyss_slash_glow", "particle/abyss_slash_ribbon", "vfx/skills/barrage_impact",
                "vfx/skills/awakening_shock", "vfx/skills/boss_rift", "particle/sky_laser_impact",
                "particle/abyss_mist_1", "particle/abyss_spark_1", "particle/shenron_sword_spark_2"))
            paths.add(texture(path));
        for (var profile : SharedVfx.Profile.values())
            for (String layer : List.of("core", "flow", "trail")) paths.add(texture(profile.texture(layer)));
    }

    private record Burst(Object owner, long until, Runnable release) {}
    private static final java.util.ArrayList<Burst> bursts = new java.util.ArrayList<>();

    static void tick(long now) {
        bursts.removeIf(b -> now >= b.until && retire(b));
    }

    static void stop(Object key) {
        bursts.removeIf(b -> b.owner.equals(key) && retire(b));
    }

    static void clear() {
        bursts.forEach(SharedVfxArt::retire);
        bursts.clear();
    }

    private static boolean retire(Burst burst) {
        burst.release.run();
        return true;
    }

    private static void particles(ClientLevel level, Object owner, long seed, Vec3 point, Vec3 normal,
                                  String texture, int count, int life, double radius, double size, double speed,
                                  int color, int fade, double gravity, boolean smoke) {
        if (count <= 0) return;
        var style = new BurstEmitter.Style(BurstEmitter.Shape.CONE, texture, color, fade, count, life,
                (float) radius, (float) size, (float) speed, (float) gravity);
        var preset = new BurstEmitter.Preset(style, 40, smoke ? .18f : 0, smoke, !smoke, .06f);
        var release = PhotonCombatRuntime.play(level, "SHARED", style, preset, count, point, normal, seed, !smoke);
        if (release != null) bursts.add(new Burst(owner, level.getGameTime() + life + 2, release));
    }

    static int rgb(Integer override, int fallback) { return override == null ? fallback : override; }

    static int color(int rgb, double alpha) {
        return (rgb & 0xffffff) | ((int) Math.round(Math.clamp(alpha, 0, 1) * 255) << 24);
    }

    static void impact(ClientLevel level, Object key, long seed, Vec3 point, Vec3 normal, SharedVfx.Contact contact,
                       SharedVfx.Profile profile, Integer override, double size, boolean flash) {
        if (!SharedVfxState.loaded(level, point)) return;
        double force = contact == null ? 1 : contact.force();
        Vec3 origin = point.add(normal.scale(.09));
        double extent = Math.clamp(size * Math.sqrt(force), .24, 3);
        int hot = rgb(override, profile.core);
        int edge = rgb(override, profile.edge);
        if (flash) {
            CinematicLights.fx(key, "shared_impact", origin, hot, .32 * force, extent * 6);
            int sparks = ShenronVisualBudget.reserveParticles(level, (int) (3 + 2 * force), true);
            particles(level, key, seed, origin, normal, "shenron_sword_spark_2", sparks, 12, 0,
                    extent * .17, .18 * Math.sqrt(force), color(hot, .95), color(edge, 0), .07, false);
        }
        if (contact != null && contact.surface() != null && !contact.surface().isAir()) {
            BlockPos surfacePos = BlockPos.containing(point.subtract(normal.scale(.05)));
            var material = contact.surface().getMapColor(level, surfacePos);
            int tint = material.col == 0 ? 0xa29890 : material.col;
            var sound = contact.surface().getSoundType(level, surfacePos, null);
            boolean soft = sound == SoundType.SAND || sound == SoundType.GRAVEL || sound == SoundType.GRASS
                    || sound == SoundType.WOOL || sound == SoundType.SNOW;
            boolean glass = sound == SoundType.GLASS || sound == SoundType.AMETHYST;
            int chips = ShenronVisualBudget.reserveParticles(level, (int) (2 + 2 * force), true);
            particles(level, key, seed ^ 57, origin, normal, glass ? "shenron_sword_spark_2" : "abyss_spark_1", chips,
                    soft ? 13 : 23, .075, extent * (soft ? .095 : .14),
                    (soft ? .11 : .17) * Math.sqrt(force), color(tint, 1), color(tint, 0),
                    soft ? .115 : .045, false);
        }
        smoke(level, key, seed ^ 91, origin, extent * .67, profile, true, Math.min(1.45, .66 + force * .32));
    }

    static void smoke(ClientLevel level, Object key, long seed, Vec3 at, double size,
                      SharedVfx.Profile profile, boolean cue, double power) {
        if (power <= .035 || !SharedVfxState.loaded(level, at)
                || !level.noCollision(new net.minecraft.world.phys.AABB(at, at).inflate(.035))) return;
        int count = ShenronVisualBudget.reserveParticles(level, cue ? 3 : 2, cue);
        int tint = switch (profile) {
            case SILVER -> 0xb2acbc;
            case SHADOW -> 0x5c536b;
            case ABYSSAL -> 0x719c9c;
            case DESTRUCTION -> 0x9d8079;
            case ETERNITY -> 0x8f7d9f;
        };
        particles(level, key, seed, at, new Vec3(0, 1, 0), "abyss_mist_1", count,
                (int) (26 * profile.persistence), 0, Math.min(2, size * (.66 + .34 * power)), .055,
                color(tint, .56 * power), color(tint, 0), .045, true);
    }

    private SharedVfxArt() {}
}

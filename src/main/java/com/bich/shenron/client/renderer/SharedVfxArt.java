package com.bich.shenron.client.renderer;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.phys.Vec3;

import java.util.List;

final class SharedVfxArt {
    static final String MOTION = "vfx/shared/motion";
    static final String SLASH = "vfx/inherited_slash/edge_flipbook";
    static final String TRAIL = "vfx/inherited_slash/trail";
    static final String BEAM = "entity/phase3_beam_plasma";
    static final String BOLT = "vfx/gateway/bolt";
    static final String SURFACE = "effect/celestial_portal";
    static final String VEIL = "vfx/gateway/veil";
    static final String BLACK_CORE = "vfx/skills/black_core";

    record Uv(float u0, float u1, float v0, float v1) {
        static final Uv FULL = new Uv(0, 1, 0, 1);

        static Uv cell(int index, int columns, int rows, int width, int height) {
            float u = (index % columns) / (float) columns;
            float v = (index / columns) / (float) rows;
            return new Uv(u + .5f / width, u + 1f / columns - .5f / width,
                    v + .5f / height, v + 1f / rows - .5f / height);
        }

        static Uv motion(int index) { return cell(index, 4, 4, 512, 512); }
    }

    static ResourceLocation texture(String path) {
        return ResourceLocation.fromNamespaceAndPath("shenronvoid", "textures/" + path + ".png");
    }

    static void validate(ResourceManager resources, SharedVfx.Preset preset) {
        var profile = preset.profile();
        for (String path : List.of(MOTION, SLASH, TRAIL, BEAM, BOLT, SURFACE, VEIL, BLACK_CORE,
                profile.texture("core"), profile.texture("flow"), profile.texture("trail"))) {
            if (resources.getResource(texture(path)).isEmpty()) throw new IllegalArgumentException("Missing texture " + path);
        }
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
            NativeSprites.emitShared(level, key, seed, origin, normal, 13, sparks, 12, 0,
                    extent * .17, .18 * Math.sqrt(force), .22, color(hot, .95), color(edge, 0), .07, false);
        }
        if (contact != null && contact.surface() != null && !contact.surface().isAir()) {
            var material = contact.surface().getMapColor(level, BlockPos.containing(point.subtract(normal.scale(.05))));
            int tint = material.col == 0 ? 0xa29890 : material.col;
            var sound = contact.surface().getSoundType();
            boolean soft = sound == SoundType.SAND || sound == SoundType.GRAVEL || sound == SoundType.GRASS
                    || sound == SoundType.WOOL || sound == SoundType.SNOW;
            boolean glass = sound == SoundType.GLASS || sound == SoundType.AMETHYST;
            int chips = ShenronVisualBudget.reserveParticles(level, (int) (2 + 2 * force), true);
            NativeSprites.emitShared(level, key, seed ^ 57, origin, normal, glass ? 13 : 12, chips,
                    soft ? 13 : 23, .075, extent * (soft ? .095 : .14),
                    (soft ? .11 : .17) * Math.sqrt(force), .55, color(tint, 1), color(tint, 0),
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
        NativeSprites.emitShared(level, key, seed, at, new Vec3(0, 1, 0), 0, count,
                (int) (26 * profile.persistence), 0, Math.min(2, size * (.66 + .34 * power)), .055, -.028,
                color(tint, .56 * power), color(tint, 0), .045, true);
    }

    private SharedVfxArt() {}
}

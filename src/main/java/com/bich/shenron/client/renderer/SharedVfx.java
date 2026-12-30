package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Objects;

/** Client API for visual snapshots. All positions and normals in Contact are world-space. */
public final class SharedVfx {
    enum Kind { BEAM, SLASH, CROSS_SLASH, RADIAL_SLASH, AERIAL_SLASH, SHOCKWAVE, ORB,
        LIGHTNING, AURA, SMOKE, STREAM, PORTAL_RIM, PORTAL_SURFACE, RIFT, IMPACT, DEBRIS, LIBRARY }

    public enum Family {
        ENERGY_CORE, BEAM, SLASH, TRAIL, IMPACT, SHOCKWAVE, DIMENSIONAL_RIFT, GRAVITY, LIGHTNING,
        SHIELD, DECAL, DISSOLVE, FOG, SOUL, DEBRIS, PLASMA, HEALING, TELEPORT
    }

    public enum Profile {
        SILVER(0xf0f5ff, 0xa49ce8, "silver", VfxMaterialRegistry.ENERGY_GLOW, 1, 3, .18, 1.0),
        SHADOW(0xa799f0, 0x211932, "convergence", VfxMaterialRegistry.DISTORTION, 3, 2, -.11, 1.25),
        ABYSSAL(0xbafffa, 0x49ceba, "abyss", VfxMaterialRegistry.SOUL_ENERGY, 2, 3, .12, 1.4),
        DESTRUCTION(0xffc184, 0xc24436, "ruin", VfxMaterialRegistry.PLASMA, 5, 2, .25, .75),
        ETERNITY(0xf0caff, 0x8869ed, "eternity", VfxMaterialRegistry.COSMIC, 4, 4, -.08, 1.55);

        final int core, edge, lobes, strands;
        final String art;
        final VfxMaterialRegistry material;
        final double speed, persistence;

        Profile(int core, int edge, String art, VfxMaterialRegistry material, int lobes,
                int strands, double speed, double persistence) {
            this.core = core;
            this.edge = edge;
            this.art = art;
            this.material = material;
            this.lobes = lobes;
            this.strands = strands;
            this.speed = speed;
            this.persistence = persistence;
        }

        String texture(String layer) { return "vfx/relic/" + art + "_" + layer; }
        public int coreColor() { return core; }
        public int edgeColor() { return edge; }
    }

    public enum Easing {
        LINEAR, SMOOTH, EASE_OUT;

        double apply(double t) {
            t = Math.clamp(t, 0, 1);
            return switch (this) {
                case LINEAR -> t;
                case SMOOTH -> t * t * (3 - 2 * t);
                case EASE_OUT -> 1 - (1 - t) * (1 - t);
            };
        }
    }

    public enum Playback { ONCE, CONTINUOUS }
    public enum Lod { AUTO, LOW, MEDIUM, HIGH }

    public record Envelope(double start, double peak, double end, Easing easing) {
        public static final Envelope DEFAULT = new Envelope(.52, 1, .66, Easing.SMOOTH);

        public Envelope {
            if (!(start >= 0 && start <= 2 && peak >= 0 && peak <= 2 && end >= 0 && end <= 2))
                throw new IllegalArgumentException("Intensity must be in [0, 2]");
            Objects.requireNonNull(easing);
        }

        double at(double progress) {
            return progress < .5 ? net.minecraft.util.Mth.lerp(easing.apply(progress * 2), start, peak)
                    : net.minecraft.util.Mth.lerp(easing.apply(progress * 2 - 1), peak, end);
        }
    }

    /** Feed the confirmed server impact when available. Surface may be null for an air impact. */
    public record Contact(Vec3 point, Vec3 normal, BlockState surface, double force) {
        public Contact {
            if (!finite(point) || !finite(normal) || normal.lengthSqr() < 1e-8 || !(force > 0 && force <= 4))
                throw new IllegalArgumentException("Invalid VFX contact");
            normal = normal.normalize();
        }
    }

    /**
     * Use a target socket for moving endpoints. Without one, span is transformed by source yaw.
     * A contact takes precedence over the target. Visual clipping never supplies gameplay hit data.
     * For an externally moved orb, attach its source to the projectile and leave target null.
     */
    public record Options(VfxAttachment target, Contact contact, Playback playback, int duration,
                          double scale, double range, Integer rgb, Envelope intensity, Lod lod,
                          VfxMaterialRegistry material, boolean clip, boolean terrain, boolean distortion,
                          Profile profile, double radius) {
        public Options(VfxAttachment target, Contact contact, Playback playback, int duration,
                       double scale, double range, Integer rgb, Envelope intensity, Lod lod,
                       VfxMaterialRegistry material, boolean clip, boolean terrain, boolean distortion, Profile profile) {
            this(target, contact, playback, duration, scale, range, rgb, intensity, lod,
                    material, clip, terrain, distortion, profile, 0);
        }
        public static final Options DEFAULT = new Options(null, null, Playback.ONCE, 0, 1, 0, null,
                Envelope.DEFAULT, Lod.AUTO, null, true, false, false);

        public Options(VfxAttachment target, Contact contact, Playback playback, int duration,
                       double scale, double range, Integer rgb, Envelope intensity, Lod lod,
                       VfxMaterialRegistry material, boolean clip, boolean terrain, boolean distortion) {
            this(target, contact, playback, duration, scale, range, rgb, intensity, lod, material, clip, terrain,
                    distortion, null);
        }

        public Options {
            if (duration < 0 || duration > 12000 || !(scale > 0 && scale <= 16)
                    || !(radius >= 0 && radius <= 32) || !(range >= 0 && range <= 256) || rgb != null && (rgb & 0xff000000) != 0
                    || material != null && material.writesDepth())
                throw new IllegalArgumentException("Invalid shared VFX options");
            Objects.requireNonNull(playback);
            Objects.requireNonNull(intensity);
            Objects.requireNonNull(lod);
        }

        public Options withTarget(VfxAttachment socket) {
            return new Options(socket, contact, playback, duration, scale, range, rgb, intensity, lod,
                    material, clip, terrain, distortion, profile, radius);
        }

        public Options withContact(Contact impact) {
            return new Options(target, impact, playback, duration, scale, range, rgb, intensity, lod,
                    material, clip, terrain, distortion, profile, radius);
        }

        public Options withProfile(Profile value) {
            return new Options(target, contact, playback, duration, scale, range, rgb, intensity, lod,
                    material, clip, terrain, distortion, value, radius);
        }
        public Options withRadius(double value) {
            return new Options(target, contact, playback, duration, scale, range, rgb, intensity, lod,
                    material, clip, terrain, distortion, profile, value);
        }

        public Options withDistortion(boolean enabled) {
            return new Options(target, contact, playback, duration, scale, range, rgb, intensity, lod,
                    material, clip, terrain, enabled, profile, radius);
        }

        public Options withMaterial(VfxMaterialRegistry value) {
            return new Options(target, contact, playback, duration, scale, range, rgb, intensity, lod,
                    value, clip, terrain, distortion, profile, radius);
        }
    }

    record Preset(Kind kind, Profile profile, double size, Vec3 span, boolean terrain, VfxLibrary.Effect library) {
        Preset(Kind kind, Profile profile, double size, Vec3 span, boolean terrain) {
            this(kind, profile, size, span, terrain, null);
        }
    }

    public static ResourceLocation preset(String path) {
        return ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, path);
    }

    public static Family family(ResourceLocation id) {
        var definition = VfxRegistry.get(id);
        return definition == null || definition.shared() == null || definition.shared().library() == null
                ? null : definition.shared().library().family();
    }

    public static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "shared/" + name);
    }

    /** Refresh once per active tick. Leaving tracking range or dropping the state expires the lease. */
    public static void sustain(ClientLevel level, VfxDirector.Key key, VfxAttachment source, Options options) {
        if (options.playback != Playback.CONTINUOUS) throw new IllegalArgumentException("Expected continuous effect");
        VfxDirector.sustain(level, key, level.getGameTime(), source, options);
    }

    public static long seed(VfxDirector.Key key) {
        long value = key.owner().getMostSignificantBits() ^ Long.rotateLeft(key.owner().getLeastSignificantBits(), 23)
                ^ Long.rotateLeft(key.cast(), 41) ^ key.effect().toString().hashCode();
        value = (value ^ value >>> 30) * 0xbf58476d1ce4e5b9L;
        value = (value ^ value >>> 27) * 0x94d049bb133111ebL;
        return value ^ value >>> 31;
    }

    public static List<ResourceLocation> ids() {
        return VfxRegistry.sharedIds();
    }

    /** Spawn with a unique cast ID, or update the same cast from a newer server revision. */
    public static boolean update(ClientLevel level, VfxDirector.Key key, long revision, long startedAt,
                                 long seed, VfxAttachment source, Options options) {
        return VfxDirector.updateShared(level, key, revision, startedAt, seed, source, options);
    }

    public static void stop(ClientLevel level, VfxDirector.Key key, long revision, int fadeTicks) {
        VfxDirector.stop(level, key, revision, fadeTicks);
    }

    static boolean finite(Vec3 vec) { return vec != null && Double.isFinite(vec.lengthSqr()); }

    private SharedVfx() {}
}

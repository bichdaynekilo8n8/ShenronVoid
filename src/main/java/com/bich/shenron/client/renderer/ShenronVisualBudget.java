package com.bich.shenron.client.renderer;

import com.bich.shenron.world.altar.CovenantClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;

/** Side-effect-free visual budgets: never used by combat, damage, or AI. */
public final class ShenronVisualBudget {
    private record Limits(int particles, int live, int decoration, int body, int cues, int halos, int films) {}
    private static final Limits LOW = new Limits(6, 128, 0, 192, 256, 6, 1);
    private static final Limits BALANCED = new Limits(16, 320, 100, 384, 448, 16, 2);
    private static final Limits HIGH = new Limits(24, 416, 140, 416, 480, 28, 3);
    private static final Limits CINEMATIC = new Limits(32, 512, 180, 448, 512, 48, 4);
    private static ClientLevel level;
    private static long tick;
    private static int particles, reserved;

    private ShenronVisualBudget() { }

    static int skillLimit(SkillMeshes.Priority priority) {
        var limits = limits();
        return switch (priority) {
            case DECORATION -> limits.decoration;
            case BODY -> limits.body;
            case CUE -> limits.cues;
            case TELEGRAPH -> Math.max(360, limits.cues);
        };
    }

    private static Limits limits() {
        if (CovenantClientConfig.REDUCED.get()) return LOW;
        return switch (SharedVfxPreview.quality()) {
            case LOW -> LOW;
            case MEDIUM, BALANCED -> BALANCED;
            case HIGH -> HIGH;
            case ULTRA, CINEMATIC -> CINEMATIC;
        };
    }

    static int emitterLimit() {
        if (CovenantClientConfig.REDUCED.get()) return 24;
        return switch (SharedVfxPreview.quality()) {
            case LOW -> 24;
            case MEDIUM, BALANCED -> 48;
            case HIGH -> 72;
            case ULTRA, CINEMATIC -> 96;
        };
    }

    public static boolean allowShake() {
        return !reducedFlash() && CovenantClientConfig.REALITY_SHAKE.get();
    }

    static boolean reducedFlash() {
        return CovenantClientConfig.REDUCED.get() || CovenantClientConfig.REALITY_REDUCED_FLASH.get();
    }

    static double detailRange() {
        return CovenantClientConfig.REDUCED.get() ? 16 : Math.min(64, emitterLimit() * .75);
    }

    static int liveParticles() { return limits().live; }
    static int haloLimit() { return limits().halos; }
    static int filmLimit() { return limits().films; }

    static int reserveParticles(ClientLevel world, int desired, boolean cue) {
        if (world != level || tick != world.getGameTime()) {
            level = world;
            tick = world.getGameTime();
            int vanilla = Minecraft.getInstance().options.particles().get().getId();
            int cap = switch (vanilla) {
                case 0 -> limits().particles;
                case 1 -> Math.min(6, limits().particles);
                default -> 0;
            };
            particles = (int) Math.round(cap * CovenantClientConfig.PARTICLE_DENSITY.get());
            reserved = (particles + 3) / 4;
        }
        int granted = Math.clamp(desired, 0, cue ? particles : Math.max(0, particles - reserved));
        particles -= granted;
        if (cue) reserved = Math.max(0, reserved - granted);
        return granted;
    }

    static void clear() {
        level = null;
        particles = reserved = 0;
    }

    static boolean visible(SkillMeshes.Priority priority, boolean reduced, double distance, double reach) {
        if (priority == SkillMeshes.Priority.DECORATION) return !reduced && distance <= 48 + reach;
        return distance <= 116 + reach;
    }

    /** Distant effects retain their silhouette without rendering every detail. */
    public static int segments(double distanceSquared) {
        if (!Double.isFinite(distanceSquared) || distanceSquared < 0) return 0;
        if (distanceSquared <= 72.0D * 72.0D) return 64;
        if (distanceSquared <= 128.0D * 128.0D) return 32;
        return distanceSquared <= 160.0D * 160.0D ? 16 : 0;
    }

    /** Warning -> committed effect -> release, with no residual frame after expiry. */
    public static float envelope(double age, double duration, double fadeIn, double fadeOut) {
        if (!Double.isFinite(age) || !Double.isFinite(duration) || duration <= 0
                || age < 0 || age >= duration) return 0.0F;
        double arrival = fadeIn > 0 ? Math.min(1.0D, age / fadeIn) : 1.0D;
        double departure = fadeOut > 0 ? Math.min(1.0D, (duration - age) / fadeOut) : 1.0D;
        return (float) Math.max(0.0D, Math.min(arrival, departure));
    }

    public static int alpha(int fullAlpha, float envelope) {
        if (!Float.isFinite(envelope)) return 0;
        return Math.max(0, Math.min(255, Math.round(Math.max(0, fullAlpha)
                * Math.max(0.0F, Math.min(1.0F, envelope)))));
    }
}

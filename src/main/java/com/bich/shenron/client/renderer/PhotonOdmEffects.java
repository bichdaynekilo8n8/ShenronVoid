package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;

public final class PhotonOdmEffects {
    public enum Effect {
        JET("odm/vapor", 0xA5E4F5FF, 0x00B2DBF5, 11, .15F, .21F, 15, true),
        BURST("odm/vapor", 0xCCE7F8FF, 0x00AFDAEA, 15, .26F, .34F, 23, true),
        DUST("odm/vapor", 0xABC4AE94, 0x00958670, 17, .24F, .13F, 65, true),
        SPARK("sky_laser_spark", 0xFFFBE2AF, 0x00E19A44, 8, .065F, .23F, 48, false),
        AIR("cosmic/spectral_trail", 0x6ADDF0FA, 0x00B5D6E9, 7, .095F, .30F, 22, false);

        final BurstEmitter.Preset preset;

        Effect(String texture, int color, int fade, int ttl, float size, float speed, float angle, boolean vapor) {
            var style = new BurstEmitter.Style(BurstEmitter.Shape.CONE, texture, color, fade, 1, ttl,
                    vapor ? .075F : .015F, size, speed, vapor ? -.013F : .022F);
            preset = new BurstEmitter.Preset(style, angle, vapor ? .075F : 0, vapor, this.name().equals("SPARK"), .07F);
        }
    }

    private record Active(long until, Runnable stop) {}
    private static final ArrayDeque<Active> ACTIVE = new ArrayDeque<>();
    private static final Object WAKE_LEFT = new Object(), WAKE_RIGHT = new Object();
    private static ClientLevel current;
    private static long budgetTick;
    private static int starts;
    private static boolean failed;

    private PhotonOdmEffects() {}

    public static void tick(ClientLevel level) {
        if (current != level) {
            clear();
            current = level;
        }
        long now = level.getGameTime();
        if (budgetTick != now) {
            budgetTick = now;
            starts = 0;
        }
        ACTIVE.removeIf(effect -> {
            if (effect.until > now) return false;
            effect.stop.run();
            return true;
        });
    }

    public static void emit(ClientLevel level, Effect effect, Vec3 position, Vec3 direction, int count) {
        tick(level);
        if (failed || !PhotonSkillVfx.available() || count <= 0 || starts >= 8 || ACTIVE.size() >= 48) return;
        try {
            String name = "ODM_" + effect.name();
            Runnable stop = PhotonCombatRuntime.play(level, name, effect.preset.style(), effect.preset,
                    ShenronVisualBudget.reserveParticles(level, Math.min(8, count), false), position, direction,
                    level.getGameTime() ^ position.hashCode() ^ effect.ordinal(), false);
            if (stop == null) return;
            ACTIVE.addLast(new Active(level.getGameTime() + effect.preset.style().ttl() + 2, stop));
            starts++;
        } catch (RuntimeException | LinkageError error) {
            failed = true;
            ShenronMod.LOGGER.warn("ODM Photon effects failed to initialize", error);
            clear();
        }
    }

    public static void wake(ClientLevel level, Vec3 left, Vec3 right) {
        if (failed) return;
        String texture = "textures/particle/cosmic/spectral_trail.png";
        PhotonSkillVfx.trail(level, WAKE_LEFT, left, 6, .045F, texture);
        PhotonSkillVfx.trail(level, WAKE_RIGHT, right, 6, .045F, texture);
    }

    static void reload() { clear(); failed = false; }

    public static void clear() {
        for (Active effect : ACTIVE) effect.stop.run();
        ACTIVE.clear();
        PhotonSkillVfx.stop(WAKE_LEFT);
        PhotonSkillVfx.stop(WAKE_RIGHT);
        current = null;
        starts = 0;
    }
}

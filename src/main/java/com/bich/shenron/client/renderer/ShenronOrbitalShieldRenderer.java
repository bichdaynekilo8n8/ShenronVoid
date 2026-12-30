package com.bich.shenron.client.renderer;

import com.bich.shenron.combat.ShenronOrbitalShieldRules;
import com.bich.shenron.combat.ShenronOrbitalShields;
import com.bich.shenron.entity.ShenronBossEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;

import com.bich.shenron.client.renderer.SkillMeshes.*;
import net.minecraft.world.phys.Vec3;

public final class ShenronOrbitalShieldRenderer {
    private record Snapshot(long cast, int intact, long hit) {}
    private static final java.util.Map<ShenronBossEntity, Snapshot> SHIELDS = new java.util.WeakHashMap<>();

    private ShenronOrbitalShieldRenderer() { }

    static void tick(ShenronBossEntity boss, net.minecraft.client.multiplayer.ClientLevel level) {
        long cast = boss.getOrbitalShieldBorn();
        int intact = 0;
        for (int slot = 0; slot < ShenronOrbitalShieldRules.COUNT; slot++)
            if (boss.hasOrbitalShields() && boss.getOrbitalShieldDurability(slot) > 0) intact |= 1 << slot;
        var previous = SHIELDS.get(boss);
        long hit = boss.getOrbitalShieldHit();
        if (intact == 0) SHIELDS.remove(boss);
        else SHIELDS.put(boss, new Snapshot(cast, intact, hit));
        if (previous == null || previous.cast() != cast || !boss.isAlive()) return;

        long now = level.getGameTime();
        double time = com.bich.shenron.temporal.TemporalEntityTime.time(boss);
        int broken = previous.intact() & ~intact;
        for (int slot = 0; slot < ShenronOrbitalShieldRules.COUNT; slot++) {
            boolean shattered = (broken & 1 << slot) != 0;
            if (!shattered && (hit < 0 || hit == previous.hit() || hit % 8 != slot || now - hit / 8 > 3)) continue;
            var position = position(boss, slot, time, 0);
            CombatVfxReceipts.play(level, shattered ? "shared/crystal_debris" : "shared/energy_impact",
                    boss.getUUID(), now, slot, now, shattered ? 18 : 9, position, null, .65, 0xbadfff, .9);
        }
    }

    private static Vec3 position(ShenronBossEntity boss, int slot, double time, float partial) {
        double angle = ShenronOrbitalShieldRules.angle(time, slot);
        double radius = ShenronOrbitalShields.radius(boss);
        return boss.getPosition(partial).add(Math.cos(angle) * radius,
                boss.getBbHeight() * .55 + Math.sin(angle * 2) * .12, Math.sin(angle) * radius);
    }

    public static void render(ShenronBossEntity boss, float partial, PoseStack stack, MultiBufferSource buffers) {
        if (!boss.hasOrbitalShields() || !ShenronOrbitalShields.valid(boss)) return;
        long tick = boss.level().getGameTime();
        double time = tick + partial;
        double orbitTime = com.bich.shenron.temporal.TemporalEntityTime.time(boss)
                + com.bich.shenron.temporal.TemporalDominion.partial(boss, partial);
        float entry = (float) Math.max(0.0D, Math.min(1.0D, (time - boss.getOrbitalShieldBorn()) / 12.0D));
        for (int i = 0; i < ShenronOrbitalShieldRules.COUNT; i++) {
            float health = boss.getOrbitalShieldDurability(i);
            if (health <= 0) continue;
            double angle = ShenronOrbitalShieldRules.angle(orbitTime, i);
            long hit = boss.getOrbitalShieldHit();
            float flash = hit >= 0 && hit % 8 == i
                    ? (float) Math.max(0, Math.min(1, 1 - (time - hit / 8L) / 7.0D)) : 0;
            float ratio = health / ShenronOrbitalShieldRules.MAX_DURABILITY;
            Vec3 point = position(boss, i, orbitTime, partial);
            Vec3 normal = new Vec3(Math.cos(angle), 0, Math.sin(angle));
            double scale = .65 + .35 * entry;
            var key = new Key(boss.getUUID(), boss.getOrbitalShieldBorn(), i);
            SkillMeshes.model(Asset.ORBITAL_PANEL, key, point, normal,
                    .67 * scale, 1.1 * scale, scale, entry * (.7 + .3 * flash), orbitTime, Priority.CUE);
            if (ratio <= .4 || flash > 0)
                SkillMeshes.model(Asset.ORBITAL_CRACK, key, point.add(normal.scale(.01)), normal,
                        .67 * scale, 1.1 * scale, scale, entry * Math.max(1 - ratio, flash), orbitTime, Priority.BODY);
        }
    }
}

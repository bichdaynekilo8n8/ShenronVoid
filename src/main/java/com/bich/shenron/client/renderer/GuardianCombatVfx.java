package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.fracture.GuardianAppearance;
import com.bich.shenron.world.fracture.GuardianAttack;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.WeakHashMap;

import static com.bich.shenron.world.fracture.GuardianAttack.*;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
final class GuardianCombatVfx {
    private static final WeakHashMap<LivingEntity, Beam> BEAMS = new WeakHashMap<>();
    private static final WeakHashMap<WitherBoss, Heads> WITHER_HEADS = new WeakHashMap<>();

    private record Heads(long cast, double time, Vec3 left, Vec3 center, Vec3 right) { }

    private GuardianCombatVfx() { }

    static void witherHeads(WitherBoss boss, long cast, double now, Vec3 left, Vec3 center, Vec3 right) {
        WITHER_HEADS.put(boss, new Heads(cast, now, left, center, right));
    }

    private static final class Beam {
        private GuardianAppearance.Combat state;
        private Vec3 from, to;
        private double received;

        void accept(GuardianAppearance.Combat next, double now) {
            if (next == state) return;
            boolean sameCast = state != null && state.attack() == next.attack() && state.tick() == next.tick();
            from = sameCast ? from.lerp(state.from(), blend(now)) : next.from();
            to = sameCast ? to.lerp(state.to(), blend(now)) : next.to();
            state = next;
            received = now;
        }

        double blend(double now) { return Mth.clamp((now - received) / 3.0, 0, 1); }
    }

    static double emission(LivingEntity boss, float partial) {
        return GuardianAwakeningVfx.emission(boss, partial);
    }

    static boolean low() {
        return CinematicMaterials.reduced()
                || CovenantClientConfig.GUARDIAN_QUALITY.get() == CovenantClientConfig.GuardianQuality.LOW;
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (!CinematicRenderPipeline.translucent(event)) return;
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        var camera = event.getCamera().getPosition();
        for (var boss : ReincarnatedEffects.tracked()) {
            if (boss.level() != level || boss.isRemoved() || boss.isInvisible()
                    || GuardianAppearance.started(boss) < 0 || boss.distanceToSqr(camera) > 132 * 132) continue;
            renderBoss(event, boss, camera);
        }
    }

    private static void renderBoss(RenderLevelStageEvent event, WitherBoss boss, Vec3 camera) {
        var level = boss.level();
        if (!boss.isAlive()) {
            if (boss.deathTime >= 90 && boss.deathTime < 200 && !ShaderPackState.shadowPass()
                    && CovenantClientConfig.REALITY_EFFECTS.get()) {
                var pose = event.getPoseStack();
                pose.pushPose();
                try {
                    var at = boss.getBoundingBox().getCenter().subtract(camera);
                    pose.translate(at.x, at.y, at.z);
                    BossCombatVfx.beam(pose, CinematicMaterials.SHEETS, at.reverse(), Vec3.ZERO, new Vec3(0, 192, 0),
                            SharedVfx.Profile.DESTRUCTION, boss.deathTime, 1.2,
                            ShenronVisualBudget.envelope(boss.deathTime - 90, 110, 13, 29), boss.getId());
                    CinematicMaterials.SHEETS.endBatch();
                } finally { pose.popPose(); }
            }
            return;
        }
        var cast = GuardianAppearance.combat(boss);
        if (cast.attack() == IDLE) return;
        var bounds = new AABB(cast.from(), cast.to()).inflate(Math.max(7, cast.range()));
        if (!bounds.contains(camera) && !event.getFrustum().isVisible(bounds)) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double now = level.getGameTime() + (double)partial;
        var pose = event.getPoseStack();
        pose.pushPose();
        try {
            pose.translate(-camera.x, -camera.y, -camera.z);
            double age = now - cast.tick();
            if (age >= 0 && age < cast.witherCast().duration()) effect(pose, boss, cast, camera, partial, now, age);
            CinematicMaterials.SHEETS.endBatch();
        } finally {
            pose.popPose();
        }
    }

    private static void effect(PoseStack pose, LivingEntity boss, GuardianAppearance.Combat cast,
                               Vec3 eye, float partial, double now, double age) {
        var attack = cast.attack();
        var timing = cast.witherCast();
        int windup = timing.windup();
        double progress = Mth.clamp(age / Math.max(1, windup), 0, 1);
        if (boss instanceof WitherBoss && ShaderPackState.shadowPass()) return;
        if (attack.beam()) {
            if (age < timing.activeEnd())
                beam(pose, boss, cast, now, age, progress);
            return;
        }
        Vec3 feet = boss.getPosition(partial);
        boolean active = timing.firing(age);
        boolean close = eye.distanceToSqr(feet) < 35 * 35;
        if (boss instanceof WitherBoss wither && (attack == BARRAGE || attack == SKULLS)
                && close && age < timing.activeEnd()) {
            var heads = witherHeads(wither, cast, now);
            if (heads != null) {
                double pulse = active ? .72 : .28 * progress;
                long aim = GuardianAppearance.heads(boss);
                headGlow(pose, heads.left, eye, age, GuardianAppearance.Heads.firing(aim,1) ? .94 : pulse, 1);
                headGlow(pose, heads.center, eye, age, GuardianAppearance.Heads.firing(aim,0) ? .94 : pulse, 0);
                headGlow(pose, heads.right, eye, age, GuardianAppearance.Heads.firing(aim,2) ? .94 : pulse, 2);
            }
        }
        if (attack == POSSESSION && CovenantClientConfig.REALITY_EFFECTS.get()) {
            Vec3 point = cast.to();
            double until = cast.impact() - now;
            double strength = 1 - Mth.clamp(-until / POSSESSION.recovery, 0, 1);
            pose.pushPose();
            try {
                pose.translate(point.x, point.y + .04, point.z);
                GuardianAssets.draw(GuardianAssets.Part.VORTEX, pose, CinematicMaterials.SHEETS, age,
                        .65 + progress * .55, strength * .85, 0xc192ff);
                GuardianAssets.jet(pose, CinematicMaterials.SHEETS, new Vec3(0, 2.6, 0), age,
                        .1 + .4 * Mth.clamp(1 - Math.abs(until) / 8, 0, 1), .68 * strength, false);
            } finally { pose.popPose(); }
        }
        if (attack == LIGHTNING && age < windup) {
            pose.pushPose();
            var point = cast.to();
            pose.translate(point.x, point.y, point.z);
            GuardianAssets.jet(pose, CinematicMaterials.SHEETS, new Vec3(0, 6, 0), age, .08 + .13 * progress, .68, false);
            pose.popPose();
        }
        if (attack == CHARGE && !active && age < windup) {
            Vec3 from = feet.add(0, .13, 0);
            Vec3 delta = cast.to().subtract(feet);
            pose.pushPose();
            pose.translate(from.x, from.y, from.z);
            GuardianAssets.jet(pose, CinematicMaterials.SHEETS, delta, age, .11, .52, false);
            pose.popPose();
        }
        if (attack == CHARGE && active) {
            Vec3 chest = feet.add(0, 1.3, 0);
            BossCombatVfx.trail(pose, CinematicMaterials.SHEETS, eye, chest.subtract(boss.getDeltaMovement().scale(2)),
                    chest, SharedVfx.Profile.DESTRUCTION, .92, .64);
        }
        if (attack == PHASE || attack == STAGGER || attack == BARRAGE && active) {
            double pulse = .42 + .22 * Math.sin(age * (.19 + cast.phase() * .055));
            BossCombatVfx.aura(pose, CinematicMaterials.SHEETS, eye, feet.add(0, .55, 0),
                    SharedVfx.Profile.DESTRUCTION, age * (1 + .12 * cast.phase()), 1.45, pulse, cast.tick());
        }
        if (attack == POSSESSION && cast.impact() > now && CovenantClientConfig.REALITY_EFFECTS.get())
            BossCombatVfx.stream(pose, CinematicMaterials.SHEETS, eye, mouth(boss, cast, now),
                    cast.to().add(0, 1, 0), SharedVfx.Profile.DESTRUCTION, age, .55, .35 + progress * .45, cast.tick());

    }

    private static void beam(PoseStack pose, LivingEntity boss, GuardianAppearance.Combat cast,
                             double now, double age, double progress) {
        var previous = BEAMS.computeIfAbsent(boss, key -> new Beam());
        previous.accept(cast, now);
        // Use the server endpoint immediately when the beam hits a closer block.
        boolean shortened = cast.from().distanceToSqr(cast.to()) < previous.from.distanceToSqr(previous.to) - .25;
        Vec3 from = previous.from.lerp(cast.from(), previous.blend(now));
        Vec3 to = shortened ? cast.to() : previous.to.lerp(cast.to(), previous.blend(now));
        var delta = to.subtract(from);
        double length = delta.length();
        if (length < .06) return;
        boolean fire = cast.witherCast().firing(age);
        double size = fire ? cast.attack().beamRadius() : .07 + .095 * progress;
        int tint = boss instanceof WitherBoss ? 0xff3822 : 0x18e0cb;
        if (fire) CinematicLights.fx(boss, "beam-hit", to, tint, .52, 10);
        if (!(boss instanceof WitherBoss))
            CinematicLights.fx(boss, "muzzle", from, tint, fire ? .64 : .38 * progress, 9);
        if (boss instanceof WitherBoss) {
            Vec3 source = mouth(boss, cast, now);
            CinematicLights.fx(boss, "muzzle", source, tint, fire ? .68 : .41 * progress, 11);
            if (source.distanceToSqr(from) < 16 && source.distanceToSqr(to) > 1) from = source;
            delta = to.subtract(from);
            length = delta.length();
            if (length < .06) return;
            var eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            if (!fire) {
                pose.pushPose();
                try {
                    pose.translate(from.x, from.y, from.z);
                    GuardianAssets.jet(pose, CinematicMaterials.SHEETS, delta, age, size * .5, .44, false);
                } finally { pose.popPose(); }
                var heads = witherHeads((WitherBoss) boss, cast, now);
                if (heads != null) {
                    headGlow(pose, heads.left, eye, age, progress * .72, 1);
                    headGlow(pose, heads.center, eye, age, progress, 0);
                    headGlow(pose, heads.right, eye, age, progress * .72, 2);
                }
            } else {
                double motion = age * (1 + .14 * Math.max(0, cast.phase() - 1));
                BossCombatVfx.beam(pose, CinematicMaterials.SHEETS, eye, from, to, SharedVfx.Profile.DESTRUCTION,
                        motion, size, .94, cast.tick());
                BossCombatVfx.flash(pose, CinematicMaterials.SHEETS, eye, to, SharedVfx.Profile.DESTRUCTION,
                        size * 1.4, .2 + .22 * Math.pow(Math.max(0, Math.cos(motion * .32)), 2));
            }
            return;
        }
    }

    private static Vec3 mouth(LivingEntity boss, GuardianAppearance.Combat cast, double now) {
        if (boss instanceof WitherBoss wither) {
            var heads = witherHeads(wither, cast, now);
            if (heads != null) return heads.center;
        }
        return cast.from();
    }

    private static Heads witherHeads(WitherBoss wither, GuardianAppearance.Combat cast, double now) {
        var heads = WITHER_HEADS.get(wither);
        return heads != null && heads.cast == cast.tick() && Math.abs(now - heads.time) < 2
                && heads.center.distanceToSqr(wither.position()) < 25 ? heads : null;
    }

    private static void headGlow(PoseStack pose, Vec3 head, Vec3 eye, double age, double strength, int lane) {
        double pulse = CovenantClientConfig.REALITY_REDUCED_FLASH.get() ? .62
                : .40 + .40 * Math.pow(Math.max(0, Math.cos(age * .52 - lane * 2.1)), 2);
        BossCombatVfx.orb(pose, CinematicMaterials.SHEETS, eye, head, SharedVfx.Profile.DESTRUCTION,
                age + lane * 7, .16 + .48 * strength, strength * pulse, lane);
    }
}

package com.bich.shenron.client.renderer;

import com.bich.shenron.combat.LindverUltimateLaserRules;
import com.bich.shenron.combat.LindverUltimateLaserSystem;
import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.combat.CastingSockets;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Textured energy within the existing, exact attack telegraph. */
public final class LindverUltimateLaserRenderer {
    private LindverUltimateLaserRenderer() { }
    public static AABB bounds(LindverEntity entity) {
        var d = entity.getUltimateLaserDirection();
        long age = com.bich.shenron.temporal.TemporalEntityTime.time(entity) - entity.getUltimateLaserStart();
        Vec3 origin = entity.position().add(LindverUltimateLaserSystem.socketOffset(entity,
                new Vec3(d.x, d.y, d.z), age, entity.getUltimateLaserPhase() == 2));
        if (entity.getUltimateLaserPhase() == 1)
            return new AABB(origin, origin).inflate(LindverUltimateLaserRules.RANGE
                    + LindverUltimateLaserRules.RADIUS * Math.sqrt(2));
        return new AABB(origin, origin.add(new Vec3(d.x, d.y, d.z)
                .scale(entity.getUltimateLaserLength())))
                .inflate(LindverUltimateLaserRules.RADIUS * Math.sqrt(2));
    }

    static final net.minecraft.resources.ResourceLocation EFFECT =
            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("shenronvoid", "lindver_ultimate");

    static void validate(VfxDefinition.Channel channel) {
        if (channel == null || channel.volume() != SkillMeshes.Asset.LINDVER_BEAM)
            throw new IllegalArgumentException("Lindver requires a square beam volume");
        var timeline = channel.timeline();
        if (timeline.duration() != LindverUltimateLaserRules.TOTAL_TICKS
                || timeline.release() != LindverUltimateLaserRules.CHARGE_TICKS
                || timeline.interval() != LindverUltimateLaserRules.PULSE_INTERVAL
                || timeline.aftermath() != timeline.duration() - timeline.interval() + 1)
            throw new IllegalArgumentException("Lindver VFX timing must match the server pulses");
    }

    static void track(LindverEntity boss) {
        if (boss.getUltimateLaserPhase() == 0 || !(boss.level() instanceof ClientLevel level)) return;
        long cast = boss.getUltimateLaserStart();
        var key = new VfxDirector.Key(EFFECT, boss.getUUID(), cast);
        if (VfxDirector.tracking(key, boss)) return;
        var mouth = new VfxAttachment.Bone(boss, CastingSockets.Socket.MOUTH.name(), Vec3.ZERO,
                (actor, bone, offset) -> {
                    Vec3 point = CastingSocketLayer.recent(boss, CastingSockets.Socket.valueOf(bone));
                    return point == null ? null : new VfxAttachment.Pose(point.add(offset), boss.getYRot());
                });
        VfxDirector.track(level, key, mouth, (world, serial) -> {
            if (boss.getUltimateLaserPhase() == 0 || boss.isInvisible() || boss.getUltimateLaserStart() != serial)
                return null;
            long age = com.bich.shenron.temporal.TemporalEntityTime.time(boss) - serial;
            if (age < 0 || age >= LindverUltimateLaserRules.TOTAL_TICKS) return null;
            boolean firing = boss.getUltimateLaserPhase() == 2;
            var direction = new Vec3(boss.getUltimateLaserDirection()).normalize();
            var origin = boss.position().add(LindverUltimateLaserSystem.socketOffset(boss, direction, age, firing));
            return new VfxAttachment.Frame(age, origin, origin.add(direction.scale(boss.getUltimateLaserLength())),
                    LindverUltimateLaserRules.RADIUS, firing, boss.isUltimateLaserAimLocked());
        });
    }
}

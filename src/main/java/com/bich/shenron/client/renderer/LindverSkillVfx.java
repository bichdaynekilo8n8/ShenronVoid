package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.LindverAerialAssaultPacket;
import com.bich.shenron.combat.LindverAerialAssaultSystem;
import com.bich.shenron.combat.LindverAirSlashPacket;
import com.bich.shenron.combat.LindverAirSlashSystem;
import com.bich.shenron.combat.LindverClawFrenzyPacket;
import com.bich.shenron.combat.LindverDiveSlamPacket;
import com.bich.shenron.combat.LindverDragonVolleyPacket;
import com.bich.shenron.combat.LindverDragonVolleySystem;
import com.bich.shenron.combat.LindverHomingBarragePacket;
import com.bich.shenron.combat.LindverHomingBarrageSystem;
import com.bich.shenron.combat.LindverImpalePacket;
import com.bich.shenron.combat.LindverMovementPolicy;
import com.bich.shenron.combat.LindverPhantomPacket;
import com.bich.shenron.combat.LindverPowerBuffSystem;
import com.bich.shenron.combat.LindverShadowChainPacket;
import com.bich.shenron.combat.LindverShadowTrapPacket;
import com.bich.shenron.combat.LindverShadowTrapSystem;
import com.bich.shenron.combat.LindverVfxCuePacket;
import com.bich.shenron.entity.LindverEnderDragonShadowEntity;
import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.entity.LindverFallingSwordEntity;
import com.bich.shenron.entity.LindverHomingOrbEntity;
import com.bich.shenron.entity.LindverMagicSwordEntity;
import com.bich.shenron.entity.LindverShadeEntity;
import com.bich.shenron.registry.ModMobEffects;
import com.bich.shenron.temporal.TemporalEntityTime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

import java.util.UUID;
import java.util.WeakHashMap;

import static com.bich.shenron.combat.CastingSockets.Socket.*;
import static com.bich.shenron.combat.LindverEarlySkillRules.*;
import static com.bich.shenron.combat.LindverMidSkillRules.*;
import static com.bich.shenron.combat.LindverLateSkillRules.*;

/** Adapts native Lindver snapshots to the shared Photon director. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
final class LindverSkillVfx {
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final int SILVER = 0xf1f6ff;
    private static final int STEEL = 0x9aaecb;
    private static final int SHADOW = 0x677898;
    private static final WeakHashMap<LindverEntity, Body> bodies = new WeakHashMap<>();

    private record Body(Vec3 previous, int wing, boolean stunned, int farewell) {}

    static void clear() {
        bodies.clear();
        LindverRigSockets.clear();
        LindverAfterimages.clear();
        sounds.clear();
    }

    static void tick(ClientLevel level) {
        var mc = Minecraft.getInstance();
        if (!mc.gameRenderer.getMainCamera().isInitialized()) return;
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        for (Entity entity : level.entitiesForRendering()) {
            if (entity.isInvisible()) continue;
            if (entity instanceof LindverEntity boss && boss.isAlive()) LindverUltimateLaserVfx.track(boss);
            if (entity.distanceToSqr(eye) > 88 * 88) continue;
            if (entity instanceof LindverEntity actor) body(level, actor, eye);
            else if (entity instanceof LindverShadeEntity shade && shade.isTrap() && shade.getTrapRemainingTicks() > 0) {
                var at = new VfxAttachment.Actor(shade, new Vec3(0, .045, 0));
                sustain(level, "shadow_trap", shade.getUUID(), shade.getTrapBornTick(), 0, at, null,
                        LindverShadowTrapSystem.BLAST_RADIUS, SHADOW, .88);
            } else if (entity instanceof LindverMagicSwordEntity sword && !sword.usesShenronCombatVisuals()) {
                sustain(level, sword.isLaunched() ? "spectral_trail" : "compression", sword.getUUID(),
                        0, 0, source(sword, 0), null, sword.isLaunched() ? .24 : .43, SILVER, .77);
            } else if (entity instanceof LindverFallingSwordEntity sword) {
                falling(level, sword);
            } else if (entity instanceof LindverHomingOrbEntity orb) {
                var at = source(orb, 0);
                var ahead = new VfxAttachment.Bone(orb, "flight_axis", Vec3.ZERO, (entityInFlight, name, offset) ->
                        new VfxAttachment.Pose(orb.position().add(orb.visualDirection(1)), orb.getYRot()));
                sustain(level, "orb", orb.getUUID(), 0, 0, at, ahead, .37, STEEL, .95);
            } else if (entity instanceof LindverEnderDragonShadowEntity dragon && !dragon.isInherited()) {
                if (dragon.isDissolving()) {
                    sustain(level, "phantom_dissolve", dragon.getUUID(), 1, 0, source(dragon, 1.1), null,
                            2.7, STEEL, dragon.getOpacity(0));
                } else {
                    sustain(level, "spectral_trail", dragon.getUUID(), 0, 0, source(dragon, 1.1), null,
                            .74, STEEL, .65);
                }
            } else if (entity instanceof LivingEntity living && living.hasEffect(ModMobEffects.LINDVER_TRAUMA)) {
                sustain(level, "mark", entity.getUUID(), 0, 1, source(entity, .035), null,
                        Math.min(1.8, living.getBbWidth() + .34), SHADOW, .52);
            }
        }
    }

    private static void body(ClientLevel level, LindverEntity actor, Vec3 eye) {
        UUID id = actor.getUUID();
        long now = level.getGameTime();
        int wing = actor.getWingFlightMode().ordinal();
        boolean stunned = actor.getMovementState() == LindverMovementPolicy.State.STUNNED;
        int farewell = actor.getFarewellTicks();
        Body last = bodies.put(actor, new Body(actor.position(), wing, stunned, farewell));
        if (actor.isPhaseFourFarewell()) {
            if (last == null || last.farewell == 0)
                burst(level, "phantom_dissolve", id, now - farewell, 0, now - farewell, 60,
                        actor.getFarewellStart().add(0, 1, 0), null, 2, STEEL, .8);
            if (farewell < 50)
                burst(level, "phantom_dissolve", id, now - farewell, 1, now - farewell, 54,
                        actor.getFarewellAnchor().add(0, 1, 0), null, 2.5, SHADOW, .66);
            return;
        }
        if (!actor.isAlive() || actor.isLinkedMaterializing()) return;
        long born = actor.getPhantomBorn();
        if (actor.isPhaseFiveShadow() && born >= 0 && now - born < 16)
            burst(level, "phantom_dissolve", id, born, 0, born, 16, actor.getBoundingBox().getCenter(),
                    null, 1.45, STEEL, .62);
        long age = TemporalEntityTime.time(actor);
        boolean ownAura = !actor.usesShenronCombatVisuals();
        if (last != null && last.previous.distanceToSqr(actor.position()) > 16 * 16) {
            LindverRigSockets.invalidate(actor);
        }
        if (last != null && wing != last.wing && ownAura) {
            switch (actor.getWingFlightMode()) {
                case TAKEOFF, LAND -> burst(level, "wingburst", id, now, 1, now, 14,
                        actor.position().add(0, .06, 0), null, 2.4, STEEL, .64);
                default -> {}
            }
        }
        if (stunned && last != null && !last.stunned && ownAura)
            burst(level, "contact", id, now, 2, now, 9, actor.getEyePosition(), null, .74, STEEL, .64);
        var aura = actor.powerAura();
        if (aura != null) {
            if (age >= aura.start() && age < aura.end()) {
                double acceleration = Math.clamp(actor.getAccelerationPercent() / 100.0, 0, 1);
                double pulse = .68 + .22 * acceleration + .19 * Math.sin((age - aura.start()) * .57);
                sustain(level, "body_current", id, aura.start(), 0, source(actor, .55), null, 1.46, SILVER, pulse);
                long waveAge = age - aura.start() - LindverPowerBuffSystem.AURA_BURST_TICK;
                if (aura.wave() != null && waveAge >= 0 && waveAge < 18) {
                    long started = now - waveAge;
                    update(level, "wingburst", id, aura.start(), 0, aura.start(), started, 18,
                            new VfxAttachment.World(aura.wave()), null, 3.8, STEEL, .87, false);
                }
            }
        } else if (VfxDirector.decorationRoom() && ownAura && actor.distanceToSqr(eye) < 24 * 24 && actor.getUltimateLaserPhase() == 0)
            sustain(level, "body_current", id, 0, 0, source(actor, .42), null, 1, SHADOW, .28);

        if (actor.hasRageVisual())
            sustain(level, "rage", id, 0, 0, source(actor, .85), null, 1.6, null, .73);

        int early = actor.getEarlySkillPose();
        int mid = actor.getMidSkillPose();
        int late = actor.getLateSkillPose();
        if (early == POSE_AIR_SLASH) {
            var blade = LindverRigSockets.bone(actor, LindverRigSockets.Socket.SWORD);
            if (actor.getAirSlashTime(0) < LindverAirSlashSystem.RELEASE_TICK)
                sustain(level, "compression", id, 0, 1, blade, null, .42, SILVER, .8);
            trail(level, actor, LindverRigSockets.Socket.SWORD, .24, .95);
        } else if (early == POSE_DRAGON_CHARGE) {
            sustain(level, "compression", id, 0, 2, VfxAttachment.castingSocket(actor, MOUTH, Vec3.ZERO),
                    null, .86, SILVER, .91);
        } else if (mid == STORM_RISE || mid == STORM_HOVER || mid == FALL_CHARGE) {
            sustain(level, "body_current", id, 0, 3, source(actor, 1.2), null, 1.15, STEEL, .87);
        } else if (late == BARRAGE_RISE || late == BARRAGE_HOVER) {
            sustain(level, "compression", id, 0, 2, VfxAttachment.castingSocket(actor, CHEST, Vec3.ZERO),
                    null, .74, STEEL, .92);
        }
        if (actor.isCombatAnimationActive() && early == POSE_NONE && mid == 0 && late == 0)
            trail(level, actor, LindverRigSockets.Socket.SWORD, .19, .82);
        if (mid >= CLAW_ONE && mid <= CLAW_POUNCE || actor.isCombatAnimationActive()) {
            trail(level, actor, LindverRigSockets.Socket.CLAW, .26, .92);
            if (mid == CLAW_ONE || mid == CLAW_TWO || mid == CLAW_THREE)
                trail(level, actor, LindverRigSockets.Socket.CLAW_OUTER, .17, .75);
        }
        if (actor.getWingFlightMode().airborne() && (ownAura || late >= AERIAL_ORBIT || mid == DIVE_STRIKE)) {
            trail(level, actor, LindverRigSockets.Socket.LEFT_WING, .31, .71);
            trail(level, actor, LindverRigSockets.Socket.RIGHT_WING, .31, .71);
        }
        if (late == AERIAL_DASH) {
            if (last != null && now % 3 == 0) LindverAfterimages.capture(actor, now);
        } else LindverAfterimages.end(actor);
    }

    private static void falling(ClientLevel level, LindverFallingSwordEntity sword) {
        Vec3 feet = new Vec3(sword.getX(), sword.getVisualLandingY(1) + .055, sword.getZ());
        var tip = source(sword, -LindverFallingSwordEntity.BLADE_LENGTH);
        if (sword.hasImpacted()) {
            sustain(level, "phantom_dissolve", sword.getUUID(), 2, 0, source(sword, 0), null, 1.9, STEEL,
                    Math.clamp(1 - sword.getDissolveAge() / (double) LindverFallingSwordEntity.DISSOLVE_TICKS, 0, 1));
            return;
        }
        if (sword.isDropping()) {
            sustain(level, "spectral_trail", sword.getUUID(), 1, 0, tip, null, .65, SILVER, .9);
        } else {
            sustain(level, "compression", sword.getUUID(), 0, 0, source(sword, 0), null,
                    .38 + 1.33 * sword.getChargeProgress(), SILVER, .8);
        }
        sustain(level, "warning", sword.getUUID(), 0, 0, new VfxAttachment.World(feet), null, 4.8, STEEL, .91);
    }

    private static void trail(ClientLevel level, LindverEntity actor, LindverRigSockets.Socket socket,
                              double width, double opacity) {
        if (!VfxDirector.decorationRoom() || LindverRigSockets.recent(actor, socket) == null) return;
        sustain(level, "spectral_trail", actor.getUUID(), LindverRigSockets.trailEpoch(actor), socket.ordinal(),
                LindverRigSockets.bone(actor, socket), null, width, SILVER, opacity);
    }

    @SubscribeEvent
    public static void airSlash(LindverAirSlashPacket.Received event) {
        var p = event.packet;
        var level = world(p.dimension());
        if (level == null) return;
        UUID owner = p.owner();
        if (level.getGameTime() - p.tick() <= 2
                && level.getEntity(p.casterId()) instanceof LindverEntity caster && caster.getUUID().equals(owner))
            caster.onAirSlashReleaseReceived();
        long cast = p.cast();
        update(level, "air_blade", owner, cast, 0, p.tick(), p.tick(), 4,
                new VfxAttachment.World(p.to(), 0, p.forward()), new VfxAttachment.World(p.to().add(p.span())),
                LindverAirSlashSystem.BLADE_RADIUS, SILVER, 1, true);
        if (p.impact()) {
            if (p.distance() > .01) SharedVfx.stop(level, key("air_blade", owner, cast, 0), p.tick() + 1, 2);
            else stop(level, "air_blade", owner, cast, 0, p.tick() + 1);
            impact(level, owner, cast, 0, p.tick(), p.to(), p.forward().reverse(), 1.9);
        }
    }

    @SubscribeEvent
    public static void dragonVolley(LindverDragonVolleyPacket.Received event) {
        var p = event.packet;
        var level = world(p.dimension());
        if (level == null) return;
        UUID owner = p.ownerUuid();
        if (p.cue() == LindverDragonVolleyPacket.Cue.RELEASE) {
            burst(level, "contact", owner, p.cast(), 20, p.tick(), 9, p.center(), p.center().add(p.aim()), 1.15, SILVER, .8);
        } else if (p.cue() == LindverDragonVolleyPacket.Cue.CLEAR) {
            for (int slot = 0; slot < LindverDragonVolleySystem.VOLLEY_COUNT; slot++) stop(level, "dragon_head", owner, p.cast(), slot, p.tick() + 1);
        }
        for (var shot : p.shots()) {
            if (shot.impact()) {
                stop(level, "dragon_head", owner, p.cast(), shot.slot(), p.tick() + 1);
                impact(level, owner, p.cast() ^ Long.rotateLeft(shot.age(), 28), shot.slot(),
                        p.tick(), shot.to(), shot.face() == null ? shot.aim().reverse()
                                : Vec3.atLowerCornerOf(shot.face().getNormal()), shot.state() == LindverDragonVolleyPacket.State.FINAL_IMPACT ? 2.7 : 1.5);
            } else {
                segment(level, "dragon_head", owner, p.cast(), shot.slot(), p.tick(), shot.to(),
                        shot.to().add(shot.aim()), .97, SILVER);
            }
        }
        if (!p.zones().isEmpty()) dragonZones(level, p);
    }

    private static void dragonZones(ClientLevel level, LindverDragonVolleyPacket p) {
        Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        var nearby = p.zones().stream()
                .filter(zone -> zone.center().distanceToSqr(eye) < 44 * 44)
                .sorted(java.util.Comparator.comparingDouble(zone -> zone.center().distanceToSqr(eye)))
                .limit(6).toList();
        for (var zone : nearby) {
            double fade = Math.clamp((LindverDragonVolleySystem.BREATH_ZONE_TICKS - zone.age()) / 16.0, 0, 1);
            if (fade <= 0) continue;
            var at = new VfxAttachment.World(zone.center().add(0, .05, 0));
            update(level, "shadow_trap", p.ownerUuid(), zone.center().hashCode(), 0,
                    p.tick(), p.tick() - zone.age(), 6, at, null, 1.8, SHADOW, .59 * fade, true);
        }
    }

    @SubscribeEvent
    public static void shadowChain(LindverShadowChainPacket.Received event) {
        var p = event.packet;
        var level = world(p.dimension());
        if (level == null) return;
        UUID owner = p.ownerUuid();
        long cast = p.cast();
        switch (p.cue()) {
            case SUMMON -> burst(level, "compression", owner, cast, 0, p.tick(), 10, p.center(), null, .66, STEEL, .82);
            case WARN -> burst(level, "warning", owner, cast, p.beat(), p.tick(), 9,
                    p.center().add(0, .05, 0), null, 1.25, STEEL, .91);
            case FINISH -> groundImpact(level, owner, cast, p.tick(), p.center(), 2.5);
            case DASH -> {
                int slot = 0;
                int duration = Math.max(3, (int) Math.ceil((stageHit(p.beat()) - stageSpawn(p.beat())) / p.rate()) + 2);
                var victim = level.getEntity(p.target());
                for (var ray : p.rays()) {
                    var shade = level.getEntity(ray.shade());
                    VfxAttachment from = shade instanceof LindverShadeEntity ? new VfxAttachment.Bone(shade, "chain_origin", Vec3.ZERO, (entity, bone, offset) -> {
                                Vec3 hand = LindverRigSockets.recent(shade, LindverRigSockets.Socket.HAND);
                                return new VfxAttachment.Pose(hand == null ? ray.from() : hand, 0);
                            })
                            : new VfxAttachment.World(ray.from());
                    VfxAttachment to = victim != null && victim.getUUID().equals(p.targetUuid())
                            && ray.to().distanceToSqr(p.center().add(0, victim.getBbHeight() * .48, 0)) < .0625
                            ? source(victim, victim.getBbHeight() * .48) : new VfxAttachment.World(ray.to());
                    update(level, "chain", owner, cast, slot++, p.tick(), p.tick(), duration,
                            from, to, .24, SHADOW, .93, false);
                }
            }
            case RESOLVE, END -> {
                for (int slot = 0; slot < 8; slot++)
                    SharedVfx.stop(level, key("chain", owner, cast, slot), p.tick() + 1, p.cue() == LindverShadowChainPacket.Cue.END ? 0 : 3);
                if (p.cue() == LindverShadowChainPacket.Cue.RESOLVE) {
                    int slot = 0;
                    for (var ray : p.rays()) {
                        Vec3 at = ray.from().lerp(ray.to(), .5);
                        impact(level, owner, p.tick(), slot, p.tick(), at, UP, p.beat() == 5 ? 2.05 : .98);
                        burst(level, "phantom_dissolve", owner, p.tick(), slot++, p.tick(), 12, at,
                                null, .87, SHADOW, .72);
                    }
                }
            }
            case BLADES -> {
                int slot = 0;
                for (var ray : p.rays()) burst(level, "dragon_breath", owner, p.tick(), slot++, p.tick(),
                        4, ray.from(), ray.to(), .28, SILVER, .86);
            }
        }
    }

    @SubscribeEvent
    public static void diveSlam(LindverDiveSlamPacket.Received event) {
        var p = event.cue;
        var level = world(p.dimension());
        if (level == null) return;
        long cast = p.cast().getLeastSignificantBits();
        switch (p.stage()) {
            case LIFT, WARNING, DIVE -> {
                var actor = level.getEntity(p.entityId());
                if (actor instanceof LindverEntity boss && boss.getUUID().equals(p.actor())) {
                    var landing = new VfxAttachment.Bone(boss, "landing", Vec3.ZERO, (entity, name, offset) ->
                            boss.getMidSkillPose() == DIVE_FLIGHT || boss.getMidSkillPose() == DIVE_STRIKE
                                    ? new VfxAttachment.Pose(p.landing().add(0, .055, 0), 0) : null);
                    update(level, "warning", p.actor(), cast, 0, p.tick(), p.tick(), 40, landing, null,
                            p.radius(), STEEL, p.stage() == LindverDiveSlamPacket.Stage.LIFT ? .56 : 1, false);
                }
                if (p.stage() == LindverDiveSlamPacket.Stage.DIVE)
                    segment(level, "dragon_breath", p.actor(), cast, 1, p.tick(), p.feet().add(0, p.height() * .55, 0),
                            p.feet().add(0, p.height() * .55, 0).subtract(p.movement().scale(1.3)), .67, STEEL);
            }
            case IMPACT, CANCEL -> {
                stop(level, "warning", p.actor(), cast, 0, p.tick() + 1);
                stop(level, "dragon_breath", p.actor(), cast, 1, p.tick() + 1);
                if (p.stage() == LindverDiveSlamPacket.Stage.IMPACT)
                    groundImpact(level, p.actor(), cast, p.tick(), p.landing(), p.radius());
            }
        }
    }

    @SubscribeEvent
    public static void clawFrenzy(LindverClawFrenzyPacket.Received event) {
        var p = event.cue;
        var level = world(p.dimension());
        if (level == null) return;
        Vec3 forward = Vec3.directionFromRotation(0, p.yaw());
        Vec3 right = new Vec3(forward.z, 0, -forward.x);
        Vec3 at = p.feet().add(0, p.height() * .55, 0).add(forward.scale(p.reach() * .38));
        var sweep = switch (p.stage()) {
            case 1 -> right.add(0, -.7, 0);
            case 2 -> right.scale(-1).add(0, .48, 0);
            default -> right.add(forward.scale(.52));
        };
        burst(level, "air_blade", p.actor(), p.tick(), p.stage(), p.tick(), 7, at, at.add(sweep),
                Math.min(3.2, p.reach() * .64), SILVER, .93);
        if (p.contact() != null) impact(level, p.actor(), p.tick(), p.stage(), p.tick(), p.contact(), forward, 1.15);
    }

    @SubscribeEvent
    public static void trap(LindverShadowTrapPacket.Received event) {
        var p = event.cue;
        var level = world(p.dimension());
        if (level == null) return;
        groundImpact(level, p.shade(), p.tick(), p.tick(), p.center(), LindverShadowTrapSystem.BLAST_RADIUS);
        int slot = 0;
        for (var lock : p.locks()) {
            var target = level.getEntity(lock.entityId());
            if (!(target instanceof LivingEntity victim) || !victim.getUUID().equals(lock.uuid())) continue;
            var knot = new VfxAttachment.Bone(victim, "trap_lock", Vec3.ZERO, (entity, bone, offset) ->
                    victim.isAlive()
                            ? new VfxAttachment.Pose(victim.position().add(0, victim.getBbHeight() * .58, 0), 0) : null);
            update(level, "chain", p.shade(), p.tick(), slot++, p.tick(), p.tick(), LindverShadowTrapSystem.TRAP_STUN_TICKS,
                    new VfxAttachment.World(p.center().add(0, .065, 0)), knot, .24, SHADOW, .9, false);
        }
    }

    @SubscribeEvent
    public static void homing(LindverHomingBarragePacket.Received event) {
        var p = event.cue;
        var level = world(p.dimension());
        if (level == null) return;
        switch (p.stage()) {
            case DIVE -> {
                var actor = level.getEntity(p.entityId());
                if (actor instanceof LindverEntity boss && boss.getUUID().equals(p.actor())) {
                    var landing = new VfxAttachment.Bone(boss, "barrage_landing", Vec3.ZERO, (entity, name, offset) ->
                            boss.getLateSkillPose() == BARRAGE_DIVE ? new VfxAttachment.Pose(p.position(), 0) : null);
                    update(level, "warning", p.actor(), 0, 0, p.tick(), p.tick(), p.stage().life(),
                            landing, null, LindverHomingBarrageSystem.SLAM_RADIUS, STEEL, .77, false);
                }
            }
            case SLAM -> {
                stop(level, "warning", p.actor(), 0, 0, p.tick() + 1);
                groundImpact(level, p.actor(), p.tick(), p.tick(), p.position(), LindverHomingBarrageSystem.SLAM_RADIUS);
            }
            case VOLLEY -> burst(level, "dragon_head", p.actor(), p.tick(), 0, p.tick(), p.stage().life(),
                    p.position(), p.position().add(p.axis()), .74, SILVER, .9);
            case BLOCK, TARGET -> {
                stop(level, "orb", p.actor(), 0, 0, p.tick() + 1);
                long contact = p.tick();
                burst(level, "orb_impact", p.actor(), contact, p.stage().ordinal(), p.tick(), p.stage().life(),
                        p.position(), p.position().add(p.axis()), p.stage() == LindverHomingBarragePacket.Stage.BLOCK ? .78 : 1.21,
                        SILVER, .98);
            }
        }
    }

    @SubscribeEvent
    public static void impale(LindverImpalePacket.Received event) {
        var p = event.cue;
        var level = world(p.dimension());
        if (level == null) return;
        Vec3 forward = p.axis().normalize();
        switch (p.stage()) {
            case RUSH -> {
                var actor = level.getEntity(p.actorId());
                if (actor instanceof LindverEntity boss && boss.getUUID().equals(p.actor())) {
                    var hand = VfxAttachment.castingSocket(boss, PALM_R, Vec3.ZERO);
                    var tip = new VfxAttachment.Bone(boss, "impale_tip", Vec3.ZERO, (entity, bone, offset) -> {
                        var pose = hand.sample(level);
                        return pose == null ? null : new VfxAttachment.Pose(pose.position().add(forward.scale(3.4)), pose.yaw());
                    });
                    update(level, "impaler", p.actor(), p.cast(), 0, p.tick(), p.tick(), 9,
                            hand, tip, .41, SILVER, .95, false);
                }
                burst(level, "dragon_breath", p.actor(), p.cast(), 0, p.tick(), 8,
                        p.point(), p.point().add(forward.scale(4)), .28, STEEL, .82);
            }
            case PIN -> {
                var target = level.getEntity(p.victimId());
                if (target != null && target.getUUID().equals(p.victim())) {
                    var root = source(target, target.getBbHeight() * .54);
                    var tip = new VfxAttachment.Bone(target, "impale_tip", Vec3.ZERO, (entity, bone, offset) ->
                            new VfxAttachment.Pose(entity.position().add(0, entity.getBbHeight() * .54, 0)
                                    .add(forward.scale(1.15)), 0));
                    update(level, "impaler", p.actor(), p.cast(), 1, p.tick(), p.tick(), 60,
                            root, tip, .31, STEEL, .93, false);
                }
            }
            case THROW, END_PIN -> {
                stop(level, "impaler", p.actor(), p.cast(), 1, p.tick() + 1);
                if (p.stage() == LindverImpalePacket.Stage.THROW)
                    impact(level, p.actor(), p.tick(), p.stage().ordinal(), p.tick(), p.point(), forward, 1.68);
            }
            case HIT, PULSE, COLLISION -> impact(level, p.actor(), p.tick(), p.stage().ordinal(), p.tick(),
                    p.point(), forward, p.stage() == LindverImpalePacket.Stage.COLLISION ? 2.25 : 1.35);
            case THROW_STEP -> segment(level, "dragon_breath", p.actor(), p.cast(), 1, p.tick(),
                    p.point(), p.point().subtract(forward.scale(2.5)), .33, STEEL);
            case END_THROW -> stop(level, "dragon_breath", p.actor(), p.cast(), 1, p.tick() + 1);
        }
    }

    @SubscribeEvent
    public static void aerial(LindverAerialAssaultPacket.Received event) {
        var p = event.packet;
        var level = world(p.dimension());
        if (level == null) return;
        UUID owner = p.owner();
        long cast = p.cast().getLeastSignificantBits();
        for (var f : p.frames()) {
            switch (f.stage()) {
                case LAUNCH, FLIGHT -> segment(level, "orb", owner, cast, f.id(), p.tick(), f.to(),
                        f.to().add(f.heading()), .4, SILVER);
                case IMPACT, CANCEL -> {
                    stop(level, "orb", owner, cast, f.id(), p.tick() + 1);
                    if (f.stage() == LindverAerialAssaultPacket.Stage.IMPACT)
                        impact(level, owner, cast, f.id(), p.tick(), f.to(),
                                f.face() == null ? f.heading().reverse() : Vec3.atLowerCornerOf(f.face().getNormal()),
                                LindverAerialAssaultSystem.BLAST_RADIUS * .66);
                }
                case DASH_HIT -> {
                    burst(level, "dragon_breath", owner, p.tick(), f.id(), p.tick(),
                            8, f.from(), f.to(), .67, STEEL, .92);
                    impact(level, owner, p.tick(), f.id(), p.tick(), f.to(), f.heading(), 1.5);
                }
                case LAND -> groundImpact(level, owner, cast, p.tick(), f.to(), 4.2);
            }
        }
    }

    @SubscribeEvent
    public static void phantom(LindverPhantomPacket.Received event) {
        var p = event.packet;
        var level = world(p.dimension());
        if (level != null) burst(level, "phantom_dissolve", p.phantom(), 0, 0,
                p.tick(), 16, p.feet().add(0, p.height() * .42, 0), null, 1.72, STEEL, .95);
    }


    private record SoundCue(long seed, String sound, Vec3 point, double gain, double pitch) {}
    private static final java.util.ArrayList<SoundCue> sounds = new java.util.ArrayList<>();

    static void audio() {
        for (var cue : sounds) SpatialSoundController.one(cue.seed, cue.sound, cue.point, cue.gain, cue.pitch,
                64, SpatialSoundController.Bus.COMBAT, SpatialSoundController.Priority.IMPACT, 4);
        sounds.clear();
    }

    private static void sound(ClientLevel level, LindverVfxCuePacket p, String event, double gain, double pitch) {
        long age = level.getGameTime() - p.tick();
        if (age < -1 || age > 2 || sounds.size() >= 24) return;
        sounds.add(new SoundCue(SharedVfx.seed(key("contact", p.actor(), p.tick(), p.value())),
                event, p.point(), gain, pitch));
    }

    @SubscribeEvent
    public static void additionalCue(LindverVfxCuePacket.Received event) {
        var p = event.packet;
        var level = world(p.dimension());
        if (level == null) return;
        var at = p.point();
        var owner = p.actor();
        long tick = p.tick();
        switch (p.cue()) {
            case MELEE_RELEASE -> {
                var side = new Vec3(p.axis().z, .22 - p.value() * .13, -p.axis().x);
                burst(level, "air_blade", owner, tick, p.value(), tick, 8, at, at.add(side),
                        p.value() == 4 ? 2.4 : 1.42, SILVER, .9);
                sound(level, p, "minecraft:entity.player.attack.sweep", .72, 1.21 - p.value() * .08);
            }
            case STORM_RELEASE -> {
                Vec3 side = p.axis().cross(UP).normalize();
                burst(level, "air_blade", owner, p.cast(), p.value(), tick, 8,
                        at, at.add(side), .93, SILVER, .91);
                sound(level, p, "minecraft:entity.player.attack.sweep", .95, .77 + p.value() * .065);
            }
            case MELEE_CONTACT, STORM_CONTACT, STORM_BLOCK, SHADOW_CONTACT -> {
                impact(level, owner, tick, p.value(), tick, at, p.axis(),
                        p.cue() == LindverVfxCuePacket.Cue.SHADOW_CONTACT ? 2.35 : p.value() == 4 ? 2.02 : 1.08);
                if (p.cue() == LindverVfxCuePacket.Cue.STORM_BLOCK || p.cue() == LindverVfxCuePacket.Cue.STORM_CONTACT)
                    sound(level, p, "minecraft:block.amethyst_block.hit", .65, 1.12);
            }
            case FALLING_CONTACT -> {
                groundImpact(level, owner, p.cast(), tick, at, 4.8);
                sound(level, p, "minecraft:entity.generic.explode", 1.37, .58);
            }
            case BLINK -> {
                var actor = level.getEntity(p.entityId());
                if (actor instanceof LindverEntity lindver && lindver.getUUID().equals(owner)) {
                    LindverRigSockets.invalidate(lindver);
                    LindverAfterimages.end(lindver);
                }
                burst(level, "phantom_dissolve", owner, tick, 0, tick, 14, p.axis().add(0, 1, 0), null, 1.55, STEEL, .9);
                burst(level, "afterimage", owner, tick, 0, tick, 9, at.add(0, 1, 0), null, 1.47, SILVER, .84);
                if (p.value() == 1) sound(level, p, "minecraft:entity.enderman.teleport", .82, 1.2);
            }
            case MARK -> {
                var victim = level.getEntity(p.entityId());
                int remaining = (int) p.axis().x;
                if (victim instanceof LivingEntity living && victim.getUUID().equals(owner) && remaining > 0) {
                    double size = living.getBbWidth() + .27 + p.value() * .092;
                    update(level, "mark", owner, 0, 0, tick, tick, Math.min(remaining, 16),
                            source(living, .044), null, size, null, .42 + p.value() * .073, false);
                }
            }
            case MARK_END -> stop(level, "mark", owner, 0, 0, tick);
            case MARK_BURST -> {
                stop(level, "mark", owner, 0, 0, tick);
                burst(level, "rage", owner, tick, 0, tick, 18, at, null, 2.14, null, .89);
                sound(level, p, "minecraft:entity.wither.shoot", 1.2, .64);
            }
            case SHADOW_CHARGE -> {
                var actor = level.getEntity(p.entityId());
                if (actor != null && actor.getUUID().equals(owner))
                    update(level, "compression", owner, p.cast(), 0, tick, tick, 4, source(actor, actor.getBbHeight() * .64),
                            null, 1.74 - p.value() * .054, SILVER, .65 + .015 * p.value(), true);
            }
            case SHADOW_RELEASE -> {
                burst(level, "phantom_dissolve", owner, tick, 0, tick, 19, at, null, 3.25, STEEL, .92);
                sound(level, p, "minecraft:entity.ender_dragon.growl", 1.35, .74);
            }
        }
    }

    private static ClientLevel world(net.minecraft.resources.ResourceLocation dimension) {
        var current = Minecraft.getInstance().level;
        return current != null && current.dimension().location().equals(dimension) ? current : null;
    }

    private static VfxAttachment source(Entity entity, double y) {
        return new VfxAttachment.Actor(entity, new Vec3(0, y, 0));
    }

    private static void impact(ClientLevel level, UUID owner, long cast, int slot, long tick,
                               Vec3 at, Vec3 forward, double radius) {
        burst(level, "directed_contact", owner, cast, slot, tick, 13, at, at.add(forward), radius, SILVER, .94);
    }

    private static void groundImpact(ClientLevel level, UUID owner, long cast, long tick, Vec3 at, double radius) {
        burst(level, "wingburst", owner, cast, 0, tick, 19, at.add(0, .055, 0), null, radius, STEEL, .9);
        burst(level, "ground_break", owner, cast, 0, tick, 23, at, null, Math.min(2.1, radius * .51), SHADOW, .88);
    }

    private static VfxDirector.Key key(String effect, UUID owner, long cast, int slot) {
        return CombatVfxReceipts.key("lindver/" + effect, owner, cast, slot);
    }

    private static void segment(ClientLevel level, String effect, UUID owner, long cast, int slot, long tick,
                                Vec3 from, Vec3 to, double radius, int color) {
        update(level, effect, owner, cast, slot, tick, tick, 4, new VfxAttachment.World(from),
                new VfxAttachment.World(to), radius, color, .95, true);
    }

    private static void stop(ClientLevel level, String effect, UUID owner, long cast, int slot, long tick) {
        SharedVfx.stop(level, key(effect, owner, cast, slot), tick, 0);
    }

    private static void burst(ClientLevel level, String effect, UUID owner, long cast, int slot, long started,
                              int duration, Vec3 at, Vec3 to, double radius, Integer rgb, double opacity) {
        update(level, effect, owner, cast, slot, started, started, duration, new VfxAttachment.World(at),
                to == null ? null : new VfxAttachment.World(to), radius, rgb, opacity, false);
    }

    private static void sustain(ClientLevel level, String effect, UUID owner, long cast, int slot,
                                VfxAttachment at, VfxAttachment to, double radius, Integer rgb, double opacity) {
        SharedVfx.sustain(level, key(effect, owner, cast, slot), at, options(to, 24, radius, rgb, opacity, true));
    }

    private static void update(ClientLevel level, String effect, UUID owner, long cast, int slot, long revision,
                               long started, int duration, VfxAttachment at, VfxAttachment to, double radius,
                               Integer rgb, double opacity, boolean refresh) {
        var key = key(effect, owner, cast, slot);
        var options = options(to, duration, radius, rgb, opacity, refresh);
        if (refresh) VfxDirector.snapshot(level, key, revision, started, at, options);
        else SharedVfx.update(level, key, revision, started, SharedVfx.seed(key), at, options);
    }

    private static SharedVfx.Options options(VfxAttachment to, int duration, double radius, Integer rgb,
                                             double opacity, boolean continuous) {
        return new SharedVfx.Options(to, null, continuous ? SharedVfx.Playback.CONTINUOUS : SharedVfx.Playback.ONCE,
                duration, 1, 0, rgb, new SharedVfx.Envelope(opacity, opacity, opacity, SharedVfx.Easing.SMOOTH),
                SharedVfx.Lod.AUTO, null, false, false, false).withRadius(Math.clamp(radius, .01, 32));
    }

    private LindverSkillVfx() {}
}

package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.reborn.client.render.DragonRenderer;
import com.bich.shenron.reborn.entity.PlasmaBolt;
import com.bich.shenron.reborn.entity.SkyBeam;
import com.bich.shenron.reborn.entity.VoidOrb;
import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.fracture.GuardianAppearance;
import com.bich.shenron.world.fracture.GuardianAttack;
import com.bich.shenron.world.fracture.GuardianAwakening;
import com.bich.shenron.world.fracture.GuardianImpact;
import com.bich.shenron.world.fracture.abyssal.FxEntity;
import com.bich.shenron.world.fracture.abyssal.SculkSpike;
import com.bich.shenron.world.fracture.abyssal.ShriekerTotem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.projectile.DragonFireball;
import net.minecraft.world.entity.projectile.WitherSkull;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

import java.util.WeakHashMap;

import static com.bich.shenron.world.fracture.GuardianAttack.*;
import static com.bich.shenron.world.fracture.FractureTimeline.smooth;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class GuardianCombatVfx {
    static final String ABYSSAL = "guardian/abyssal_";
    static final String DESTRUCTION = "guardian/destruction_";
    static final String ETERNITY = "guardian/eternity_";
    private static final WeakHashMap<WitherBoss, Heads> WITHER_HEADS = new WeakHashMap<>();

    private record Heads(long cast, double time, Vec3 left, Vec3 center, Vec3 right) {
        Vec3 mouth(int slot) { return slot == 1 ? left : slot == 2 ? right : center; }
    }

    private GuardianCombatVfx() {}

    static void clear() {
        WITHER_HEADS.clear();
        AbyssalVisuals.clear();
    }

    static void witherHeads(WitherBoss boss, long cast, double now, Vec3 left, Vec3 center, Vec3 right) {
        WITHER_HEADS.put(boss, new Heads(cast, now, left, center, right));
    }

    static double emission(LivingEntity boss, float partial) {
        return GuardianAwakeningVfx.emission(boss, partial);
    }

    static boolean low() {
        return CinematicMaterials.reduced()
                || CovenantClientConfig.GUARDIAN_QUALITY.get() == CovenantClientConfig.GuardianQuality.LOW;
    }

    static boolean rich(Entity entity) {
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        return CovenantClientConfig.REALITY_EFFECTS.get() && !low() && VfxDirector.decorationRoom() && entity.distanceToSqr(camera.getPosition()) < 56 * 56;
    }

    static void tick(ClientLevel level) {
        var eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        long now = level.getGameTime();
        for (var entity : level.entitiesForRendering()) {
            if (entity.isRemoved() || !level.hasChunkAt(entity.blockPosition())) continue;
            double distance = entity.distanceToSqr(eye);
            if (distance > 144 * 144) continue;
            switch (entity) {
                case Warden boss when GuardianAppearance.started(boss) >= 0 -> {
                    if (!boss.isInvisible() || GuardianAppearance.combat(boss).attack() == BURROW)
                        AbyssalVisuals.tick(level, boss, now);
                }
                case WitherBoss boss when GuardianAppearance.started(boss) >= 0 && !boss.isInvisible() -> wither(level, boss, now);
                case EnderDragon dragon when DragonRenderer.guardianVisual(dragon) && !dragon.isInvisible() ->
                        EternityCombatVfx.dragon(level, dragon, now);
                case SkyBeam beam -> EternityCombatVfx.rain(level, beam, now);
                case VoidOrb orb -> EternityCombatVfx.orb(level, orb);
                case PlasmaBolt bolt -> projectile(level, bolt, ETERNITY, bolt.scale() * .47);
                case DragonFireball ball when com.bich.shenron.reborn.monster.DragonSkills.rebornFireball(ball) ->
                        projectile(level, ball, ETERNITY, .54);
                case WitherSkull skull when GuardianAppearance.marked(skull) -> {
                    if (GuardianAppearance.barrageSkull(skull)) projectile(level, skull, DESTRUCTION, .53);
                    else if (rich(skull))
                        point(level, DESTRUCTION + "trail", skull, 0, 1, skull.getBoundingBox().getCenter(),
                                skull.isDangerous() ? .43 : .29, .9);
                }
                case FxEntity fx -> AbyssalVisuals.child(level, fx, now);
                case SculkSpike spike -> AbyssalVisuals.spike(level, spike, now);
                case ShriekerTotem totem when totem.isAlive() -> AbyssalVisuals.totem(level, totem, now);
                case LivingEntity mob when GuardianAppearance.marked(mob) && mob.isAlive() && !mob.isInvisible() -> {
                    if (rich(mob))
                        point(level, DESTRUCTION + "breath", mob, 0, 0, mob.getBoundingBox().getCenter(), .62, .39);
                }
                default -> { }
            }
        }
    }

    private static void wither(ClientLevel level, WitherBoss boss, long now) {
        long awakening = GuardianAppearance.started(boss);
        var cast = GuardianAppearance.combat(boss);
        Vec3 center = boss.getBoundingBox().getCenter();
        if (boss.isDeadOrDying()) {
            if (boss.deathTime >= 90 && boss.deathTime < 200) {
                double power = smooth(boss.deathTime, 90, 116) * (1 - smooth(boss.deathTime, 168, 200));
                beam(level, DESTRUCTION + "beam", boss, awakening, 40, center, center.add(0, 112, 0), .98, power);
                point(level, DESTRUCTION + "dissolve", boss, awakening, 41, center, 2.8, power * .6);
                point(level, DESTRUCTION + "core", boss, awakening, 43, center, 2.2 + 3.7 * power, .7 * power);
            }
            return;
        }
        if (now - awakening < GuardianAwakening.DURATION) return;
        double aura = CovenantClientConfig.REALITY_EFFECTS.get() ? CovenantClientConfig.GUARDIAN_AURA.get() : 0;
        boolean powered = boss.isPowered() || GuardianAppearance.armor(boss);
        double strength = aura * ((powered ? .46 : .20) + .11 * Math.sin(now * .23));
        point(level, DESTRUCTION + "breath", boss, awakening, 42, center, (powered ? 1.45 : 1.08) + .2 * cast.phase(), strength);
        if (level.getEntity(GuardianAppearance.legionOrder(boss)) instanceof net.minecraft.world.entity.player.Player target
                && target.isAlive() && !target.isSpectator())
            point(level, DESTRUCTION + "warning", boss, awakening, 47, target.position().add(0, .07, 0), 1.08, .68);
        var drain = GuardianAppearance.witherPulse(boss, false);
        if (drain != null && now >= drain.tick() && now - drain.tick() < 18) {
            double transfer = 1 - smooth(now - drain.tick(), 5, 18);
            beam(level, DESTRUCTION + "thread", boss, drain.tick(), 44, drain.at(), center, .24, transfer);
        }
        GuardianAttack attack = cast.attack();
        if (attack == IDLE) return;
        var timing = cast.witherCast();
        long age = now - cast.tick();
        if (age < 0 || age >= timing.duration() && attack != POSSESSION) return;
        double load = smooth(age, 0, Math.max(1, timing.windup()));
        boolean firing = timing.firing(age);
        if (age >= timing.windup() && age <= timing.windup() + 1
                && (attack == LASER || attack == CHARGE || attack == BARRAGE))
            release(DESTRUCTION, boss, cast.tick(), boss.getBoundingBox().getCenter(), .56, 1);
        var heads = WITHER_HEADS.get(boss);
        if (heads != null && (heads.cast != cast.tick() || Math.abs(now - heads.time) > 3)) heads = null;
        if (heads != null) {
            long aim = GuardianAppearance.heads(boss);
            int headCount = rich(boss) ? 3 : 1;
            for (int slot = 0; slot < headCount; slot++) {
                boolean firingHead = GuardianAppearance.Heads.firing(aim, slot);
                if (!firingHead && attack != LASER && attack != BARRAGE && attack != SKULLS
                        && attack != SKULL_CONSTELLATION && attack != TRIPLE_DEATH_RAY) continue;
                double charge = (firingHead ? 1 : .18 + .74 * load)
                        * (.8 + .2 * Math.sin(age * .4 - slot * 1.7));
                point(level, DESTRUCTION + "core", boss, cast.tick(), 8 + slot, heads.mouth(slot),
                        .19 + .51 * charge, charge);
            }
        }
        switch (attack) {
            case LASER -> {
                beam(level, DESTRUCTION + (firing ? "beam" : "thread"), boss, cast.tick(), 0,
                        cast.from(), cast.to(), firing ? attack.beamRadius() : .095, firing ? .95 : .42 * load);
                if (firing) point(level, DESTRUCTION + "core", boss, cast.tick(), 1, cast.to(), .61, .67);
                if (heads != null && firing)
                    beam(level, DESTRUCTION + "thread", boss, cast.tick(), 2, heads.center, cast.from(), .24, .7);
            }
            case CHARGE -> {
                if (firing) {
                    point(level, DESTRUCTION + "trail", boss, cast.tick(), 2, center, .85, .91);
                    point(level, DESTRUCTION + "breath", boss, cast.tick(), 3, center, 1.5, .74);
                } else if (age < timing.windup()) {
                    beam(level, DESTRUCTION + "thread", boss, cast.tick(), 2, cast.from(), cast.to(), .125, .62 * load);
                }
            }
            case BARRAGE, SKULLS -> {
                if (age < timing.activeEnd() && heads == null)
                    point(level, DESTRUCTION + "core", boss, cast.tick(), 8, cast.from(), .48, .78 * load);
            }
            case POSSESSION -> {
                if (cast.impact() >= now) {
                    var target = cast.to().add(0, .94, 0);
                    beam(level, DESTRUCTION + "thread", boss, cast.tick(), 3,
                            heads == null ? cast.from() : heads.center, target, .31, .37 + .49 * load);
                }
            }
            case TRIPLE_DEATH_RAY -> {
                double since = now - cast.impact();
                boolean ray = since >= 0 && since <= 4;
                if (since <= 4) beam(level, DESTRUCTION + (ray ? "beam" : "thread"), boss, cast.tick(), 0,
                        cast.from(), cast.to(), ray ? .55 : .19, ray ? .92 : .62);
            }
            case SOUL_IMPLOSION, DEATH_ZONE, APOCALYPSE -> {
                double since = now - cast.impact();
                if (attack == DEATH_ZONE || since < 9)
                    point(level, DESTRUCTION + "warning", boss, cast.tick(), 0, cast.to(), cast.range(),
                            since < 0 ? .75 : .58);
                if (attack == APOCALYPSE && since < 5)
                    beam(level, DESTRUCTION + (since < 0 ? "thread" : "beam"), boss, cast.tick(), 1,
                            cast.to(), cast.from(), since < 0 ? .24 : 1.1, since < 0 ? .58 : .91);
                if (attack == DEATH_ZONE && firing && rich(boss))
                    point(level, DESTRUCTION + "breath", boss, cast.tick(), 2, cast.to(), 2.2, .46);
            }
            case PHANTOM_RUSH -> {
                if (age < timing.windup()) beam(level, DESTRUCTION + "thread", boss, cast.tick(), 0,
                        cast.from(), cast.to(), .17, .77);
                else point(level, DESTRUCTION + "trail", boss, cast.tick(), 0, center, 1.45, .74);
            }
            case SKULL_CONSTELLATION, SOUL_REAPER, NECROTIC_COMMAND -> {
                point(level, DESTRUCTION + "core", boss, cast.tick(), 0, cast.from(), .65, .28 + .50 * load);
                if (attack == NECROTIC_COMMAND && !firing)
                    beam(level, DESTRUCTION + "thread", boss, cast.tick(), 1, cast.from(), cast.to(), .22, .58);
            }
            case LIGHTNING -> {
                if (!firing && age < timing.windup()) {
                    point(level, DESTRUCTION + "warning", boss, cast.tick(), 5, cast.to().add(0, .04, 0), 3, .79);
                    beam(level, DESTRUCTION + "thread", boss, cast.tick(), 6, cast.to().add(0, 7, 0), cast.to(), .105, .61 * load);
                }
            }
            case PHASE, STAGGER -> {
                double power = .65 * (1 - smooth(age, timing.duration() * .35, timing.duration()));
                point(level, DESTRUCTION + (attack == PHASE ? "breath" : "dissolve"), boss, cast.tick(), 6,
                        center, attack == PHASE ? 2.4 : 1.25, power);
                if (age <= 2)
                    burst(level, DESTRUCTION + "rupture", boss, cast.tick(), 7, cast.tick(), center, 1.4, .82);
            }
            default -> { }
        }
    }

    static void projectile(ClientLevel level, Entity entity, String style, double radius) {
        var at = entity.getBoundingBox().getCenter();
        point(level, style + "core", entity, 0, 0, at, radius, .91);
        if (rich(entity))
            point(level, style + "trail", entity, 0, 1, at, radius * .78, .83);
    }

    static void point(ClientLevel level, String preset, Entity owner, long cast, int lane,
                      Vec3 at, double radius, double gain) {
        if (at != null) FracturePresentationVfx.point(level, preset, owner.getUUID(), cast, lane, at, radius, gain);
    }

    static void beam(ClientLevel level, String preset, Entity owner, long cast, int lane,
                     Vec3 from, Vec3 to, double radius, double gain) {
        if (from != null && to != null)
            FracturePresentationVfx.stream(level, preset, owner.getUUID(), cast, lane, from, to, radius, gain);
    }

    static void burst(ClientLevel level, String preset, Entity owner, long cast, int lane, long when,
                      Vec3 at, double radius, double gain) {
        if (at != null) FracturePresentationVfx.once(level, preset, owner.getUUID(), cast, lane, when, at, radius, gain);
    }

    static void release(String style, Entity actor, long cast, Vec3 at, double volume, double pitch) {
        if (at == null || actor.isSilent()) return;
        long identity = actor.getUUID().getLeastSignificantBits() ^ Long.rotateLeft(cast, 21);
        audio(style, "release", identity, at, volume, pitch);
    }

    private static void audio(String style, String cue, long identity, Vec3 at, double volume, double pitch) {
        String family = style.substring("guardian/".length(), style.length() - 1);
        SpatialSoundController.one(identity, "guardian." + family + "." + cue, at, volume, pitch,
                68, SpatialSoundController.Bus.COMBAT, SpatialSoundController.Priority.IMPACT, 8);
    }

    @SubscribeEvent public static void impact(GuardianImpact.Received event) {
        var level = Minecraft.getInstance().level;
        var hit = event.hit;
        if (level == null || !CovenantClientConfig.REALITY_EFFECTS.get() || !SharedVfx.finite(hit.at())
                || !SharedVfx.finite(hit.direction()) || !level.dimension().location().equals(hit.dimension())
                || !level.hasChunkAt(net.minecraft.core.BlockPos.containing(hit.at()))) return;
        long now = level.getGameTime();
        if (hit.tick() > now + 6 || now - hit.tick() > 10) return;
        var look = switch (hit.cue()) {
            case SCULK_CONTACT -> new Impact(ABYSSAL, "rupture", .78);
            case SCULK_FISSURE -> new Impact(ABYSSAL, "rupture", 1.18);
            case SCULK_LANDING -> new Impact(ABYSSAL, "pressure", 4.65);
            case SCULK_ECHO -> new Impact(ABYSSAL, "dissolve", 2.14);
            case SCULK_SONIC -> new Impact(ABYSSAL, "rupture", 1.08);
            case WITHER_COLLISION -> new Impact(DESTRUCTION, "rupture", 1.72);
            case WITHER_LIGHTNING -> new Impact(DESTRUCTION, "pressure", 3);
            case WITHER_SKULL -> new Impact(DESTRUCTION, "rupture", 1.13);
            case WITHER_BARRAGE -> new Impact(DESTRUCTION, "rupture", 2.08);
            case WITHER_TECHNIQUE -> new Impact(DESTRUCTION, "pressure", 2.6);
            case DRAGON_FANG, DRAGON_TAIL -> new Impact(ETERNITY, "rupture", 1.3);
            case DRAGON_WING -> new Impact(ETERNITY, "pressure", 1.62);
            case DRAGON_LANDING, DRAGON_PLASMA -> new Impact(ETERNITY, "rupture", 2.3);
            case DRAGON_ORB -> new Impact(ETERNITY, "dissolve", 2.65);
        };
        var at = hit.at().add(0, .045, 0);
        long key = hit.cast() ^ Long.rotateLeft(hit.tick(), 19) ^ hit.at().hashCode();
        long started = Math.min(now, hit.tick());
        FracturePresentationVfx.once(level, look.style + look.preset, hit.owner(), key, hit.cue().ordinal(), started,
                at, look.radius, .95);
        if (now - hit.tick() <= 4) {
            double pitch = .82 + .23 * ((key & 15) / 15.0);
            audio(look.style, "contact", hit.owner().getLeastSignificantBits() ^ hit.tick() / 4,
                    at, hit.cue() == GuardianImpact.Cue.SCULK_ECHO ? .66 : .47, pitch);
        }
        if (hit.cue() == GuardianImpact.Cue.WITHER_LIGHTNING) {
            var options = SharedVfx.Options.DEFAULT.withRadius(.46)
                    .withTarget(new VfxAttachment.World(at));
            var effect = CombatVfxReceipts.key(DESTRUCTION + "bolt", hit.owner(), key, 1);
            SharedVfx.update(level, effect, started, started, SharedVfx.seed(effect),
                    new VfxAttachment.World(at.add(0, 24, 0)), options);
        }
    }

    public static void dragonBurst(ClientLevel level, Vec3 at, double radius, float strength, boolean plasma) {
        if (!CovenantClientConfig.REALITY_EFFECTS.get() || !SharedVfx.finite(at)
                || !(radius > 0 && radius <= 256) || !(strength > 0 && strength <= 8)) return;
        var owner = new java.util.UUID(0x455445524e495459L, 0x445241474f4e0000L);
        long now = level.getGameTime();
        long cast = Long.rotateLeft(now, 27) ^ at.hashCode();
        double opacity = Math.clamp(strength, .12, 1.2);
        FracturePresentationVfx.once(level, ETERNITY + "rupture", owner, cast, 0, now,
                at.add(0, .06, 0), Math.clamp(radius * (plasma ? .56 : .34), .59, 4.6), opacity);
        var foot = net.minecraft.core.BlockPos.containing(at.add(0, -.16, 0));
        if (!level.getBlockState(foot).isAir())
            FracturePresentationVfx.once(level, ETERNITY + "pressure", owner, cast, 1, now,
                    at.add(0, .05, 0), radius, opacity * .83);
    }

    private record Impact(String style, String preset, double radius) {}
}

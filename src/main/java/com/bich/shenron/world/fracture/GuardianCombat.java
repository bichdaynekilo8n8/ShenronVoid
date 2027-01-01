package com.bich.shenron.world.fracture;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.projectile.WitherSkull;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;


/** Transient combat state owned by the existing guardian encounter. */
final class GuardianCombat {
    static final String OWNER = "ShenronGuardianCombatOwner";
    static final String ENCOUNTER = "ShenronAbyssalStarted";
    private static final String REFLECTED = "ShenronGuardianReflected";
    private AbyssalCombat abyssal;
    private ReincarnatedCombat wither;
    private record Receipt(LivingEntity victim, net.minecraft.world.damagesource.DamageSource source) {}
    private final java.util.Map<Receipt, Float> beforeHit = new java.util.HashMap<>();

    int witherDamagePhase(int fallback) {
        return wither == null ? fallback : wither.damagePhase(fallback);
    }

    boolean ownsServant(Entity entity) { return wither != null && wither.ownsServant(entity); }
    boolean controlsWither() { return wither != null; }
    void servantDeparted(Mob mob) { if (wither != null) wither.servantDeparted(mob); }
    boolean permitsWitherHit(LivingEntity target) { return wither != null && wither.permitsHit(target); }

    void healthBefore(LivingEntity victim, net.minecraft.world.damagesource.DamageSource source) {
        if (wither != null) {
            beforeHit.put(new Receipt(victim, source), victim.getHealth());
            if (source.getDirectEntity() instanceof WitherSkull skull) wither.before(skull, victim);
        }
    }

    void blocked(net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent event) {
        if (wither != null) wither.blocked(event);
    }


    float incoming(net.minecraft.world.damagesource.DamageSource source, float amount) {
        return abyssal == null ? amount : abyssal.incoming(source, amount);
    }

    AbyssalCombat abyssal() { return abyssal; }

    void damaged(ServerPlayer player, float amount, boolean projectile, long time) {
        if (abyssal != null) {
            abyssal.threat(player, amount, projectile, time);
            abyssal.damaged(amount);
        }
    }

    void detachAbyssal() {
        if (abyssal != null) abyssal.clear();
        abyssal = null;
    }

    void tick(GuardianEncounter encounter, ServerLevel level, Mob boss, long now) {
        if (!boss.isAlive() || boss.isNoAi()) {
            if (abyssal != null || wither != null) clear(boss);
            return;
        }
        if (boss instanceof Warden warden) {
            if (abyssal != null && !abyssal.controls(warden)) detachAbyssal();
            if (abyssal == null) abyssal = new AbyssalCombat(warden, encounter);
            int phase = encounter.combatPhase;
            abyssal.tick(now);
            if (phase != encounter.combatPhase) FractureData.get(level.getServer()).setDirty();
            return;
        }
        if (boss instanceof WitherBoss body) {
            if (wither != null && !wither.controls(body)) {
                wither.clear();
                wither = null;
            }
            if (wither == null) wither = new ReincarnatedCombat(body, now, encounter.combatPhase);
            beforeHit.clear();
            wither.tick(encounter, now);
            return;
        }
    }

    static int phaseFor(Mob boss) {
        float ratio = boss.getHealth() / boss.getMaxHealth();
        if (boss instanceof Warden) return ratio <= .35F ? 3 : ratio <= .70F ? 2 : 1;
        if (boss instanceof WitherBoss) return ReincarnatedCombat.phase(ratio, GuardianAppearance.combat(boss).phase());
        return 1;
    }

    private void begin(Mob boss, GuardianAttack nextAttack, int phase, ServerPlayer target, long now) {
        if (boss instanceof WitherBoss body) {
            if (wither == null) wither = new ReincarnatedCombat(body, now, phase);
            wither.begin(nextAttack, target, now);
            return;
        }
    }

    void threat(ServerPlayer player, float amount, long now) {
        if (wither != null) wither.hurt(player, amount, now);
    }

    void appliedDamage(LivingEntity attacker, net.minecraft.world.damagesource.DamageSource source,
                       LivingEntity victim, float damage, long now) {
        Float before = beforeHit.remove(new Receipt(victim, source));
        if (before == null) return;
        float applied = Math.min(damage, Math.max(0, before - victim.getHealth()));
        if (wither == null) return;
        var direct = source.getDirectEntity();
        if (direct instanceof WitherSkull skull) wither.applied(skull, victim, applied);
        boolean ranged = direct instanceof net.minecraft.world.entity.projectile.Projectile
                || source.is(net.minecraft.world.damagesource.DamageTypes.INDIRECT_MAGIC);
        wither.lifeSteal(attacker, victim, ranged, applied, now);
    }

    static void impact(ProjectileImpactEvent event, ServerLevel level, Mob boss, GuardianCombat combat) {
        var projectile = event.getProjectile();
        if (witherArrows(projectile) && combat.wither != null) {
            combat.wither.servantImpact(event);
            return;
        }
        if (projectile instanceof WitherSkull skull && combat.wither != null) {
            combat.wither.impact(event, skull);
            return;
        }
    }

    private static boolean witherArrows(Entity projectile) {
        return projectile.getPersistentData().getBoolean(WitherLegion.ARROW);
    }

    static boolean reflected(Entity shot, LivingEntity boss) {
        return shot instanceof WitherSkull skull && GuardianAppearance.marked(skull)
                && skull.getOwner() instanceof ServerPlayer && skull.getPersistentData().getBoolean(REFLECTED)
                && skull.getPersistentData().hasUUID(OWNER) && boss.getUUID().equals(skull.getPersistentData().getUUID(OWNER));
    }

    static boolean reflect(WitherSkull skull, ServerPlayer player) {
        if (!GuardianAppearance.reflectable(skull) || skull.getPersistentData().getBoolean(REFLECTED)
                || !player.isAlive() || player.isCreative() || player.isSpectator() || skull.level() != player.level()
                || skull.distanceToSqr(player) > 36 || !(skull.getOwner() instanceof WitherBoss boss)
                || DomainBoundary.forEntity(boss) != DomainBoundary.forEntity(player)) return false;
        skull.getPersistentData().putBoolean(REFLECTED, true);
        skull.setOwner(player);
        Vec3 aim = player.getLookAngle();
        skull.playSound(ReincarnatedSounds.boss("deflect_skull"), 1, ReincarnatedSounds.pitch());
        skull.shoot(aim.x, aim.y, aim.z, 1.15F, 0);
        skull.hasImpulse = true;
        GuardianAppearance.reflectable(skull, false);
        return true;
    }

    boolean mutesVanilla() { return wither != null; }

    void clear(LivingEntity boss) {
        beforeHit.clear();
        if (abyssal != null) {
            abyssal.clear();
            abyssal = null;
        }
        if (wither != null) {
            wither.clear();
            wither = null;
        }
        GuardianAppearance.combat(boss, GuardianAppearance.Combat.NONE);
    }
}

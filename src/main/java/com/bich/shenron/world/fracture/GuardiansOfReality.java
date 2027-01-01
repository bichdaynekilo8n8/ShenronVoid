package com.bich.shenron.world.fracture;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.ShenronWardenSummon;
import com.bich.shenron.mixin.FractureWitherAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.warden.Warden;
import com.bich.shenron.world.fracture.abyssal.ShriekerTotem;
import net.neoforged.neoforge.event.VanillaGameEvent;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.EnderDragonPart;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.projectile.Projectile;
import com.bich.shenron.reborn.BetterEnderDragon;
import net.minecraft.world.entity.projectile.WitherSkull;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.entity.living.MobDespawnEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import java.util.UUID;

@EventBusSubscriber(modid = ShenronMod.MODID)
public final class GuardiansOfReality {
    private static final String CONTRIBUTORS = "ShenronFractureContributors";
    private static final int RANGE = 128;
    private GuardiansOfReality() { }

    static RelicEnergy source(LivingEntity entity) {
        if (entity.getType() == EntityType.WARDEN && !ShenronWardenSummon.marked(entity)) return RelicEnergy.ABYSSAL;
        if (entity.getType() == EntityType.WITHER) return RelicEnergy.DESTRUCTION;
        if (entity.getType() == EntityType.ENDER_DRAGON && entity instanceof EnderDragon) return RelicEnergy.ETERNITY;
        return null;
    }

    static String rejection(LivingEntity boss, RelicEnergy energy, FractureData data) {
        if (!boss.level().dimension().equals(energy.realm())) return "dimension";
        if (!data.fractured || !data.collected) return "relic";
        if (energy.present(data.energyMask) || data.essences.containsKey(energy)) return "attuned";
        if (busy(data, energy) || data.domains.containsKey(boss.getUUID())) return "active";
        if (!boss.isAlive() || boss.isRemoved() || boss instanceof WitherBoss wither && wither.getInvulnerableTicks() > 0)
            return "unstable";
        if (boss instanceof Warden && (boss.getPose() == net.minecraft.world.entity.Pose.DIGGING
                || boss.getPose() == net.minecraft.world.entity.Pose.EMERGING)) return "unstable";
        if (boss instanceof EnderDragon dragon) {
            var fight = ((ServerLevel) dragon.level()).getDragonFight();
            if (fight == null || !dragon.getUUID().equals(fight.getDragonUUID()) || !fight.hasPreviouslyKilledDragon()
                    || fight.saveData().dragonKilled() || dragon.getPhaseManager().getCurrentPhase().getPhase() == EnderDragonPhase.DYING)
                return "dragon";
        }
        return null;
    }

    static boolean busy(FractureData data, RelicEnergy energy) {
        return (energy.closed() && data.journalError) || data.guardians.containsKey(energy) || data.domains.size() >= DomainConfig.parties.get()
                || data.domains.values().stream().anyMatch(d -> d.energy == energy);
    }

    static boolean begin(ServerPlayer player, InteractionHand hand, LivingEntity boss, RelicEnergy energy, FractureData data) {
        var level = player.serverLevel();
        long now = level.getGameTime();
        var trial = new GuardianEncounter(boss.getUUID(), now, auraOrigin(boss), boss.blockPosition());
        boolean right = (player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT)
                == (hand == InteractionHand.MAIN_HAND);
        double yaw = Math.toRadians(player.getYRot());
        double side = right ? .38 : -.38;
        trial.relicOrigin = player.position().add(-Math.cos(yaw) * side - Math.sin(yaw) * .42,
                player.getBbHeight() * .67, -Math.sin(yaw) * side + Math.cos(yaw) * .42);
        trial.track(boss);
        DomainInstance domain;
        try { domain = DomainInstance.create(energy,trial,level); }
        catch (IllegalArgumentException invalid) { return false; }
        if (domain.inPlace() && (data.journalError || level.dimension() != energy.realm() || !domain.journal.valid(level)
                || data.domains.values().stream().anyMatch(other -> other.energy == energy))) return false;
        domain.include(player);
        if (energy.closed()) DomainLifecycle.invite(data, domain, level, boss);
        trial.participants = Math.max(1, (int) level.players().stream()
                .filter(p -> participating(p, boss) && !p.isCreative()
                        && (domain.members.containsKey(p.getUUID()) || !energy.closed() && domain.accepts(p)
                        && p.distanceToSqr(boss) <= DomainConfig.joinRange.get() * DomainConfig.joinRange.get()))
                .count());
        data.add(domain);
        if (data.domains.get(trial.id) != domain) return false;
        boss.getPersistentData().remove(CONTRIBUTORS);
        boss.setDeltaMovement(Vec3.ZERO);
        if (boss instanceof Mob mob) {
            mob.getNavigation().stop();
            mob.setTarget(null);
        }
        GuardianAppearance.restore(boss, trial);
        if (boss instanceof WitherBoss wither) witherBar(wither, trial);
        data.checkpoint(player.server);
        for (var witness : level.players()) sendAwakening(witness, data, energy, trial, now, false);
        player.displayClientMessage(Component.translatable("message.shenronvoid.guardian.begins", GuardianEncounter.title(energy)), true);
        return true;
    }

    private static Vec3 auraOrigin(LivingEntity boss) {
        return boss.position().add(0, boss instanceof EnderDragon ? 1.4 : .2, 0);
    }

    private static GuardianEncounter trial(FractureData data, RelicEnergy energy, UUID uuid) {
        var record = energy == null ? null : data.guardians.get(energy);
        return record != null && record.id.equals(uuid) ? record : null;
    }

    private static AbyssalCombat listener(ServerLevel level) {
        if (level.dimension() != RelicEnergy.ABYSSAL.arena() || level.getServer().overworld() == null) return null;
        var record = FractureData.get(level.getServer()).guardians.get(RelicEnergy.ABYSSAL);
        return record == null || !record.ready || record.combat == null
                || !(record.find(level) instanceof Warden boss) || !DomainLifecycle.active(boss) ? null : record.combat.abyssal();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void vibration(VanillaGameEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || !(event.getCause() instanceof ServerPlayer || event.getCause() instanceof Projectile)) return;
        var combat = listener(level);
        if (combat != null && DomainBoundary.forEntity((Entity)event.getCause())!=null) combat.brain.senses.event(event, level.getGameTime());
    }

    @SubscribeEvent
    public static void jumpSignal(net.neoforged.neoforge.event.entity.living.LivingEvent.LivingJumpEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var combat = listener(player.serverLevel());
        if (combat != null) combat.brain.senses.jump(player, player.level().getGameTime());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void healSignal(LivingHealEvent event) {
        if (event.getAmount() <= 0 || !(event.getEntity() instanceof ServerPlayer player)) return;
        var combat = listener(player.serverLevel());
        if (combat != null) combat.brain.senses.support(player, false, player.level().getGameTime());
    }

    @SubscribeEvent
    public static void aidSignal(MobEffectEvent.Added event) {
        if (!(event.getEntity() instanceof ServerPlayer ally) || !(event.getEffectSource() instanceof ServerPlayer helper)
                || helper == ally || !event.getEffectInstance().getEffect().value().isBeneficial()) return;
        var combat = listener(helper.serverLevel());
        if (combat != null && combat.brain.senses.valid(ally))
            combat.brain.senses.support(helper, true, helper.level().getGameTime());
    }

    public static boolean taggedAbyssalChild(Entity child) {
        return child.getPersistentData().hasUUID(GuardianCombat.OWNER);
    }

    public static boolean ownsAbyssalChild(Entity child) {
        var data = child.getPersistentData();
        if (!(child.level() instanceof ServerLevel level) || !data.hasUUID(GuardianCombat.OWNER)
                || !(level.getEntity(data.getUUID(GuardianCombat.OWNER)) instanceof Warden boss) || !boss.isAlive()) return false;
        var record = trial(boss);
        return record != null && record.ready && DomainLifecycle.active(boss) && record.started == data.getLong(GuardianCombat.ENCOUNTER)
                && record.combat != null && record.combat.abyssal() != null && record.combat.abyssal().controls(boss);
    }

    public static boolean permitsAbyssalTarget(Entity attack, LivingEntity target) {
        if (!attack.getPersistentData().hasUUID(GuardianCombat.OWNER)) return true;
        if (attack instanceof com.bich.shenron.world.fracture.abyssal.SculkSpawn
                && attack.level() instanceof ServerLevel level) {
            var combat = listener(level);
            if (combat == null || combat.protectedTarget(target, level.getGameTime())) return false;
        }
        var domain = DomainBoundary.forEntity(attack);
        return domain != null && domain.fighting() && DomainBoundary.forEntity(target) == domain
                && domain.fits(target.getBoundingBox());
    }

    public static Vec3 abyssalSignal(Entity child, LivingEntity target) {
        if (!(child.level() instanceof ServerLevel level) || !(target instanceof ServerPlayer player)
                || !ownsAbyssalChild(child)) return null;
        var combat = listener(level);
        return combat == null ? null : combat.brain.signal(player, child.position(), level.getGameTime());
    }

    public static void spawnAbyssalChild(Entity parent, Entity child) {
        if (parent.level() instanceof ServerLevel level && ownsAbyssalChild(parent)) {
            var combat = listener(level);
            if (combat != null) combat.spawn(child, parent instanceof ShriekerTotem totem ? totem.outcome : null);
        }
    }

    private static GuardianEncounter trial(LivingEntity boss) {
        if (!(boss.level() instanceof ServerLevel level)) return null;
        var energy = source(boss);
        return energy == null || !energy.accepts(level.dimension()) ? null
                : trial(FractureData.get(level.getServer()), energy, boss.getUUID());
    }

    public static boolean reborn(EnderDragon dragon) {
        var encounter = trial(dragon);
        return encounter != null && encounter.ready && DomainLifecycle.active(dragon);
    }

    public static boolean awakening(LivingEntity boss) {
        var guardian = trial(boss);
        return guardian != null && boss.isAlive()
                && (!guardian.ready || !DomainLifecycle.active(boss) && !openWitherEncounter(boss, guardian));
    }

    private static boolean openWitherEncounter(LivingEntity boss, GuardianEncounter guardian) {
        return boss instanceof WitherBoss && boss.level() instanceof ServerLevel level
                && level.dimension() == RelicEnergy.DESTRUCTION.realm() && guardian.ready
                && !FractureData.get(level.getServer()).domains.containsKey(guardian.id);
    }

    @SubscribeEvent
    public static void witherOutsideDomain(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof WitherBoss boss) || !(boss.level() instanceof ServerLevel level)
                || GuardianAppearance.started(boss) < 0 || !boss.isAlive()) return;
        var guardian = trial(boss);
        if (guardian == null || !openWitherEncounter(boss, guardian)) return;
        if (guardian.combat == null) guardian.combat = new GuardianCombat();
        guardian.combat.tick(guardian, level, boss, level.getGameTime());
        ((FractureWitherAccess)boss).shenron$guardianBossBar().setProgress(boss.getHealth() / boss.getMaxHealth());
    }

    @SubscribeEvent
    public static void freeze(EntityTickEvent.Pre event) {
        if (event.getEntity() instanceof Mob mob && mob.level() instanceof ServerLevel level && WitherLegion.tagged(mob)
                && Math.floorMod(level.getGameTime() + mob.getId(), 40) == 0
                && !WitherLegion.reconcile(level, mob, false)) {
            event.setCanceled(true);
            return;
        }
        if (event.getEntity() instanceof LivingEntity boss && awakening(boss)) {
            if (boss instanceof EnderDragon dragon && dragon.level() instanceof ServerLevel end && end.getDragonFight() != null)
                end.getDragonFight().updateDragon(dragon);
            boss.setDeltaMovement(Vec3.ZERO);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void despawn(MobDespawnEvent event) {
        if (trial(event.getEntity()) != null || WitherLegion.tagged(event.getEntity())) event.setResult(MobDespawnEvent.Result.DENY);
    }

    @SubscribeEvent
    public static void joined(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (event.loadedFromDisk() && event.getEntity() instanceof Mob mob && WitherLegion.tagged(mob)) {
            if (!WitherLegion.reconcile(level, mob, true)) event.setCanceled(true);
            return;
        }
        if (event.getEntity().getPersistentData().hasUUID(GuardianCombat.OWNER) && event.loadedFromDisk()) {
            event.setCanceled(true);
            return;
        }
        if (!event.getEntity().getPersistentData().hasUUID(GuardianCombat.OWNER)) {
            Entity caster = switch (event.getEntity()) {
                case WitherSkull shot -> shot.getOwner();
                case AreaEffectCloud cloud -> cloud.getOwner();
                default -> null;
            };
            if (caster instanceof LivingEntity boss) {
                var guardian = trial(boss);
                if (guardian != null && guardian.combat != null && guardian.combat.mutesVanilla()) event.setCanceled(true);
            }
        }
        if (!(event.getEntity() instanceof LivingEntity boss)) return;
        var energy = source(boss);
        if (energy == null) return;
        var saved = FractureData.get(level.getServer()).domains.get(boss.getUUID());
        if (saved != null && saved.energy == energy && saved.legacy() && !DomainBoundary.internal(boss)) {
            boolean inside = level.dimension() == energy.legacyArena();
            var other = level.getServer().getLevel(inside ? energy.realm() : energy.legacyArena());
            // A transfer can straddle region saves. Keep the sole copy until both chunks are loaded.
            if (saved.returnedBoss && inside || saved.resolved && boss.isAlive()
                    || other != null && other.getEntity(saved.owner()) != null && inside != saved.legacyTransfer) {
                event.setCanceled(true);
                return;
            }
        }
        if (saved == null && RelicEnergy.isolated(level.dimension()) && GuardianAppearance.started(boss) >= 0) {
            event.setCanceled(true);
            return;
        }
        var record = trial(boss);
        if (saved != null && (saved.resolved || saved.failed) && boss.isDeadOrDying()) return;
        if (boss instanceof Warden && (record != null || GuardianAppearance.started(boss) >= 0)) {
            boss.setInvisible(false);
            boss.setNoGravity(false);
            GuardianAppearance.combat(boss, GuardianAppearance.Combat.NONE);
        }
        GuardianAppearance.restore(boss, record);
        if (boss instanceof EnderDragon dragon) BetterEnderDragon.restore(dragon, record != null && record.ready);
        if (record == null) GuardianEncounter.restoreHealth(boss);
        else {
            record.track(boss);
            if (!record.ready) record.viewers.clear();
            if (record.ready) record.empower(boss, energy, false);
        }
        if (boss instanceof WitherBoss wither && (wither.isAlive() || record != null
                || GuardianAppearance.started(wither) < 0)) witherBar(wither, record);
    }

    @SubscribeEvent
    public static void servantTarget(net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide) return;
        var target = event.getNewAboutToBeSetTarget();
        if (WitherLegion.tagged(mob)) {
            if (target != null && !WitherLegion.validTarget(mob, target)) event.setCanceled(true);
            return;
        }
        if (!GuardianAppearance.marked(mob)) return;
        if (target instanceof WitherBoss || target instanceof Mob ally && GuardianAppearance.marked(ally)
                || target instanceof ServerPlayer player && DomainBoundary.forEntity(mob) != DomainBoundary.forEntity(player))
            event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void incoming(LivingIncomingDamageEvent event) {
        if (event.getEntity().level().isClientSide) return;
        if ((awakening(event.getEntity()) || DomainBoundary.shielded(event.getEntity(), event.getSource())) && !event.getSource().is(DamageTypes.GENERIC_KILL)) {
            event.setCanceled(true);
            return;
        }
        if (event.getSource().getDirectEntity() instanceof WitherSkull skull && GuardianAppearance.marked(skull)
                && event.getSource().is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION)) {
            var tag = skull.getPersistentData();
            var victim = event.getEntity();
            var owner = skull.getOwner();
            if (!(owner instanceof WitherBoss original) || !permittedWitherHit(original, victim)
                    || victim == owner || owner.isAlliedTo(victim)
                    || tag.hasUUID("GuardianDirectHit") && victim.getUUID().equals(tag.getUUID("GuardianDirectHit"))) {
                event.setCanceled(true);
                return;
            }
            float splash = (skull.isDangerous() ? GuardianCombatConfig.BLUE_SPLASH : GuardianCombatConfig.SPLASH).get().floatValue();
            if (tag.getBoolean(WitherVolley.BOMB)) splash = GuardianCombatConfig.damage(GuardianAttack.BARRAGE) * .7F;
            if (tag.getBoolean("WitherConstellation")) splash = GuardianCombatConfig.damage(GuardianAttack.SKULL_CONSTELLATION) * .65F;
            event.setAmount(splash);
        }
        if (event.getEntity() instanceof net.minecraft.world.entity.monster.warden.Warden warden) {
            var record = trial(warden);
            if (record != null && record.ready && record.combat != null) {
                float adjusted = record.combat.incoming(event.getSource(), event.getAmount());
                if (adjusted <= 0) {
                    event.setCanceled(true);
                    return;
                }
                event.setAmount(adjusted);
            }
        }
        Entity attacker = event.getSource().getEntity();
        if (attacker == null && event.getSource().getDirectEntity() instanceof Projectile shot) attacker = shot.getOwner();
        var target = event.getEntity();
        if (attacker instanceof Mob minion && WitherLegion.tagged(minion) && !WitherLegion.validTarget(minion, target)
                || attacker instanceof WitherBoss original && trial(original) != null && !permittedWitherHit(original, target)) {
            event.setCanceled(true);
            return;
        }
        if (attacker instanceof Mob source && event.getEntity() instanceof Mob victim
                && (GuardianAppearance.marked(source) && (GuardianAppearance.marked(victim)
                    || victim instanceof WitherBoss && GuardianAppearance.started(victim) >= 0)
                    || GuardianAppearance.marked(victim) && source instanceof WitherBoss && GuardianAppearance.started(source) >= 0)) {
            event.setCanceled(true);
            return;
        }
        if (attacker instanceof Mob minion && minion.getPersistentData().hasUUID(GuardianCombat.OWNER)
                && !(event.getEntity() instanceof ServerPlayer)) {
            event.setCanceled(true);
            return;
        }
        DomainCombat.damage(event, attacker);
        if (attacker instanceof LivingEntity boss) {
            var record = trial(boss);
            if (record == null) return;
            if (!record.ready) event.setCanceled(true);
            else if (boss instanceof WitherBoss) {
                int phase = ReincarnatedCombat.phase(boss.getHealth() / boss.getMaxHealth(), record.combatPhase);
                if (event.getSource().getDirectEntity() instanceof WitherSkull skull && GuardianAppearance.marked(skull))
                    phase = WitherVolley.shotPhase(skull, phase);
                else if (record.combat != null) phase = record.combat.witherDamagePhase(phase);
                event.setAmount(GuardianCombatConfig.scaled(RelicEnergy.DESTRUCTION, phase, event.getAmount()));
            }
        }
    }

    @SubscribeEvent
    public static void guardianMinionDrops(LivingDropsEvent event) {
        if (noServantLoot(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void guardianMinionExperience(LivingExperienceDropEvent event) {
        if (noServantLoot(event.getEntity())) event.setDroppedExperience(0);
    }

    private static boolean noServantLoot(LivingEntity entity) {
        return WitherLegion.tagged(entity) ? WitherLegion.created(entity) : entity.getPersistentData().hasUUID(GuardianCombat.OWNER);
    }

    private static boolean permittedWitherHit(WitherBoss boss, LivingEntity target) {
        var record = trial(boss);
        return record != null && record.ready && record.combat != null && record.combat.permitsWitherHit(target);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void shield(net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent event) {
        if (event.getDamageSource().getEntity() instanceof WitherBoss boss) {
            var record = trial(boss);
            if (record != null && record.combat != null) record.combat.blocked(event);
        }
    }

    public static float capDamage(LivingEntity boss, net.minecraft.world.damagesource.DamageSource source, float damage) {
        if (damage <= 0 || source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)
                || GuardianAppearance.started(boss) < 0) return damage;
        var guardian = trial(boss);
        if (guardian == null || !guardian.ready) return damage;
        Object attacker = source.getEntity() != null ? source.getEntity().getUUID() : source.typeHolder();
        return guardian.cap(boss.level().getGameTime(), attacker, boss.getHealth(),
                boss.getMaxHealth() * com.bich.shenron.world.fracture.abyssal.WRConfig.maxSingleHitFraction.get().floatValue(), damage);
    }

    private static GuardianCombat damageOwner(Entity attacker) {
        if (!(attacker instanceof LivingEntity owner) || !(owner.level() instanceof ServerLevel level)) return null;
        if (!(owner instanceof WitherBoss) && WitherLegion.owner(owner) == null) return null;
        var record = FractureData.get(level.getServer()).guardians.get(RelicEnergy.DESTRUCTION);
        if (record == null || !record.ready || record.combat == null) return null;
        if (owner instanceof WitherBoss) return record.id.equals(owner.getUUID()) ? record.combat : null;
        return record.combat.ownsServant(owner) ? record.combat : null;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void beforeDamage(LivingDamageEvent.Pre event) {
        var source = event.getSource();
        var combat = damageOwner(source.getEntity());
        if (combat != null) combat.healthBefore(event.getEntity(), source);
    }

    @SubscribeEvent
    public static void damage(LivingDamageEvent.Post event) {
        var boss = event.getEntity();
        if (event.getNewDamage() > 0 && event.getSource().getDirectEntity() instanceof WitherSkull skull
                && GuardianAppearance.marked(skull) && event.getSource().is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION))
            boss.addEffect(new MobEffectInstance(MobEffects.WITHER, 100, 1), skull.getOwner());
        if (event.getNewDamage() > 0 && event.getSource().getEntity() instanceof ServerPlayer player) {
            record(boss, player);
            if (boss instanceof WitherBoss wither && participating(player, wither)) {
                var guardian = trial(wither);
                if (guardian != null && guardian.ready && guardian.combat != null)
                    guardian.combat.threat(player, event.getNewDamage(), wither.level().getGameTime());
            }
            if (boss instanceof net.minecraft.world.entity.monster.warden.Warden warden && warden.isAlive()
                    && participating(player, warden)) {
                var guardian = trial(warden);
                if (guardian != null && guardian.ready && guardian.combat != null)
                    guardian.combat.damaged(player, event.getNewDamage(),
                            event.getSource().is(net.minecraft.tags.DamageTypeTags.IS_PROJECTILE)
                                    || event.getSource().getDirectEntity() instanceof Projectile, warden.level().getGameTime());
            }
        }
        var source = event.getSource();
        var combat = damageOwner(source.getEntity());
        if (combat != null && source.getEntity() instanceof LivingEntity attacker)
            combat.appliedDamage(attacker, source, boss, event.getNewDamage(), boss.level().getGameTime());
    }

    @SubscribeEvent
    public static void guardianShot(ProjectileImpactEvent event) {
        var shot = event.getProjectile();
        if (!(shot.level() instanceof ServerLevel level) || !shot.getPersistentData().hasUUID(GuardianCombat.OWNER)) return;
        var uid = shot.getPersistentData().getUUID(GuardianCombat.OWNER);
        if (level.getEntity(uid) instanceof Mob boss) {
            var guardian = trial(boss);
            if (boss.isAlive() && guardian != null && guardian.ready && guardian.combat != null) {
                GuardianCombat.impact(event, level, boss, guardian.combat);
                return;
            }
        }
        event.setCanceled(true);
        shot.discard();
    }

    public static boolean reflectedSkull(Entity shot, LivingEntity boss) {
        return GuardianCombat.reflected(shot, boss);
    }

    @SubscribeEvent
    public static void plasmaExplosion(net.neoforged.neoforge.event.level.ExplosionEvent.Detonate event) {
        // Direct and splash damage were already applied by the projectile. This blast is for terrain.
        if (event.getExplosion().getDirectSourceEntity() instanceof com.bich.shenron.reborn.entity.PlasmaBolt bolt
                && bolt.getOwner() instanceof EnderDragon dragon && GuardianAppearance.started(dragon) >= 0)
            event.getAffectedEntities().removeIf(entity -> entity instanceof LivingEntity || entity instanceof EnderDragonPart);
    }

    public static boolean reflectGuardianSkull(WitherSkull skull, ServerPlayer player) {
        return skull.getPersistentData().hasUUID(GuardianCombat.OWNER) && GuardianCombat.reflect(skull, player);
    }

    static void record(LivingEntity boss, ServerPlayer player) {
        if (!(boss.level() instanceof ServerLevel level) || !participating(player, boss)) return;
        var energy = source(boss);
        if (energy == null || !energy.accepts(level.dimension())) return;
        var data = FractureData.get(level.getServer());
        if (!data.fractured && boss instanceof EnderDragon) {
            var fight = level.getDragonFight();
            if (fight != null && boss.getUUID().equals(fight.getDragonUUID()) && !fight.saveData().dragonKilled())
                addContributor(boss, player);
            return;
        }
        var guardian = trial(data, energy, boss.getUUID());
        if (guardian != null && guardian.ready && DomainLifecycle.active(boss) && player.getUUID().equals(data.holder)
                && !RealityFracture.carriedRelic(data, player).isEmpty()) addContributor(boss, player);
    }

    private static void addContributor(LivingEntity boss, ServerPlayer player) {
        var tag = boss.getPersistentData();
        var contributors = tag.getCompound(CONTRIBUTORS);
        String id = player.getStringUUID();
        if (!contributors.contains(id)) {
            contributors.putBoolean(id, true);
            tag.put(CONTRIBUTORS, contributors);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void death(LivingDeathEvent event) {
        var boss = event.getEntity();
        if (!(boss.level() instanceof ServerLevel level)) return;
        var energy = source(boss);
        if (energy == null || energy == RelicEnergy.ETERNITY || !boss.isDeadOrDying()) return;
        if (boss instanceof WitherBoss wither && GuardianAppearance.started(wither) >= 0) {
            var bar = ((FractureWitherAccess)wither).shenron$guardianBossBar();
            bar.setProgress(0);
            bar.setVisible(false);
        }
        complete(level, boss, energy, FractureData.get(level.getServer()), !event.getSource().is(DamageTypes.GENERIC_KILL));
    }

    @SubscribeEvent
    public static void removed(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof LivingEntity boss)) return;
        if (boss instanceof WitherBoss) GuardianAppearance.witherBar(boss, null);
        if (boss instanceof Mob servant && WitherLegion.tagged(servant)) {
            var guardian = trial(FractureData.get(level.getServer()), RelicEnergy.DESTRUCTION, WitherLegion.owner(servant));
            if (guardian != null && guardian.combat != null) guardian.combat.servantDeparted(servant);
            return;
        }
        var energy = source(boss);
        if (energy == null) return;
        var data = FractureData.get(level.getServer());
        if (DomainBoundary.internal(boss) || boss.getRemovalReason() == Entity.RemovalReason.CHANGED_DIMENSION) return;
        DomainCombat.clearBoss(boss);
        var guardian = trial(data, energy, boss.getUUID());
        if (guardian == null) return;
        clearCombat(guardian, boss);
        guardian.clearBar();
        var reason = boss.getRemovalReason();
        if (reason == null) return;
        if (reason == Entity.RemovalReason.UNLOADED_TO_CHUNK || reason == Entity.RemovalReason.UNLOADED_WITH_PLAYER) {
            // Keep the original encounter's unloaded-chunk check on the actual last chunk.
            guardian.lastPosition = boss.blockPosition();
            guardian.missingSince = -1;
            data.setDirty();
            return;
        }
        if (boss instanceof EnderDragon dragon && dragon.dragonDeathTime == FractureTimeline.SKY) return;
        abandon(level, data, energy, guardian);
    }

    static void dragon(ServerLevel level, EnderDragon dragon, FractureData data) {
        complete(level, dragon, RelicEnergy.ETERNITY, data, true);
    }

    static void openingDragon(EnderDragon dragon, ServerLevel level, FractureData data) {
        // An operator can awaken the first fight before the world has a relic.
        var domain = data.domains.get(dragon.getUUID());
        if (domain != null) {
            if (domain.fighting()) DomainLifecycle.won(level, data, domain);
            else DomainLifecycle.abort(data, domain);
        }
        for (String contributor : takeContributors(dragon).getAllKeys()) {
            UUID id;
            try { id = UUID.fromString(contributor); }
            catch (IllegalArgumentException ignored) { continue; }
            data.victors.add(id);
        }
    }

    private static CompoundTag takeContributors(LivingEntity boss) {
        var tag = boss.getPersistentData();
        var contributions = tag.getCompound(CONTRIBUTORS);
        tag.remove(CONTRIBUTORS);
        return contributions;
    }

    private static void complete(ServerLevel level, LivingEntity boss, RelicEnergy energy, FractureData data, boolean validKill) {
        var guardian = trial(data, energy, boss.getUUID());
        if (guardian == null) return;
        clearCombat(guardian, boss);
        var contributions = takeContributors(boss);
        var holder = data.holder == null ? null : level.getServer().getPlayerList().getPlayer(data.holder);
        var domain = data.domains.get(guardian.id);
        if (!validKill || !guardian.ready || domain == null || !domain.fighting() || level.dimension() != energy.arena()
                || energy.present(data.energyMask)
                || data.essences.containsKey(energy) || holder == null || !participating(holder, boss)
                || !domain.accepts(holder) || !domain.applies(holder)
                || holder.distanceToSqr(boss) > RANGE * RANGE || !contributions.getBoolean(holder.getStringUUID())
                || RealityFracture.carriedRelic(data, holder).isEmpty()) {
            abandon(level, data, energy, guardian);
            return;
        }
        DomainLifecycle.won(level, data, domain);
        guardian.clearBar();
        var origin = boss.position().add(0, Math.min(boss.getBbHeight() * .55, 4), 0);
        GuardianScenes.absorb(level, data, energy, origin, holder, boss);
    }

    static boolean participating(ServerPlayer player, LivingEntity boss) {
        return !(player instanceof FakePlayer) && player.isAlive() && !player.isSpectator() && player.level() == boss.level();
    }

    static void clearCombat(GuardianEncounter guardian, LivingEntity boss) {
        if (guardian.combat != null) {
            guardian.combat.clear(boss);
            guardian.combat = null;
        }
    }

    private static void abandon(ServerLevel level, FractureData data, RelicEnergy energy, GuardianEncounter guardian) {
        data.guardians.remove(energy);
        guardian.clearBar();
        DomainLifecycle.abort(data, data.domains.get(guardian.id));
        data.checkpoint(level.getServer());
        cancelAwakening(level,data,energy,guardian);
    }

    static void cancelAwakening(ServerLevel level,FractureData data,RelicEnergy energy,GuardianEncounter guardian) {
        if (!guardian.ready) {
            for (var player : level.players()) {
                if (player.distanceToSqr(guardian.origin) <= RANGE * RANGE)
                    FracturePacket.send(player, data, new FracturePacket.Effect(FracturePacket.Kind.CANCEL_AWAKENING,
                            guardian.origin, 0, null, energy, 1, guardian.started, 0, data.energyMask));
            }
        }
    }

    static void tick(MinecraftServer server, FractureData data, long now) {
        if (!data.essences.isEmpty() || data.convergence != null) GuardianScenes.settle(server, data, now);
        DomainLifecycle.tick(server, data, now);
    }

    static void preparing(ServerLevel level, FractureData data, DomainInstance d, LivingEntity boss, long now) {
        var guardian = d.trial;
        if (guardian.ready) return;
        long age = now - guardian.started;
        if (boss instanceof WitherBoss wither && age % 2 == 0) witherBar(wither, guardian);
        if (age < GuardianEncounter.AWAKENING_TICKS) {
            if (now % 20 == 0) {
                guardian.viewers.removeIf(id -> {
                    var player = level.getServer().getPlayerList().getPlayer(id);
                    return player == null || player.level() != level;
                });
                for (var player : level.players()) sendAwakening(player, data, d.energy, guardian, now, false);
            }
            return;
        }
        guardian.empower(boss, d.energy, true);
        guardian.ready = true;
        if (boss instanceof WitherBoss wither) witherBar(wither, guardian);
        guardian.viewers.clear();
        for (var player : level.players()) sendAura(player, data, d.energy, guardian, boss);
        data.checkpoint(level.getServer());
    }

    static void combat(ServerLevel level, FractureData data, DomainInstance d, LivingEntity boss, long now) {
        var guardian = d.trial;
        int phase = guardian.combatPhase;
        if (d.energy.closed() && boss instanceof Mob mob) {
            if (guardian.combat == null) guardian.combat = new GuardianCombat();
            guardian.combat.tick(guardian, level, mob, now);
        }
        if (guardian.bar != null) guardian.bar.setProgress(boss.getHealth() / boss.getMaxHealth());
        if (boss instanceof WitherBoss wither)
            ((FractureWitherAccess) wither).shenron$guardianBossBar().setProgress(wither.getHealth() / wither.getMaxHealth());
        if (now % 10 == 0 || phase != guardian.combatPhase || now == d.since) {
            if (boss instanceof WitherBoss wither) witherBar(wither, guardian);
            if (d.energy == RelicEnergy.ABYSSAL) wardenBar(level, boss, guardian);
        }
        if (now % 80 == 0 || now == d.since)
            for (var player : level.players()) if (d.accepts(player)) sendAura(player, data, d.energy, guardian, boss);
    }

    static void wardenBar(ServerLevel level, LivingEntity boss, GuardianEncounter guardian) {
        if (guardian.bar == null) guardian.bar = new ServerBossEvent(GuardianEncounter.title(RelicEnergy.ABYSSAL),
                GuardianEncounter.color(RelicEnergy.ABYSSAL), BossEvent.BossBarOverlay.PROGRESS);
        var bar = guardian.bar;
        GuardianAppearance.abyssalBar(boss, bar.getId());
        bar.setColor(switch (guardian.combatPhase) {
            case 2 -> BossEvent.BossBarColor.GREEN;
            case 3 -> BossEvent.BossBarColor.WHITE;
            default -> BossEvent.BossBarColor.BLUE;
        });
        for (var player : java.util.List.copyOf(bar.getPlayers())) if (player.level() != level
                || !player.isAlive() || player.distanceToSqr(boss) > RANGE * RANGE) bar.removePlayer(player);
        if (!boss.isAlive()) { bar.removeAllPlayers(); return; }
        for (var player : level.players()) if (player.isAlive() && player.distanceToSqr(boss) <= RANGE * RANGE) bar.addPlayer(player);
        bar.setProgress(boss.getHealth() / boss.getMaxHealth());
    }

    static boolean ownsWitherEncounter(WitherBoss wither, GuardianEncounter guardian) {
        return guardian != null && guardian.started >= 0 && wither.getUUID().equals(guardian.id)
                && RelicEnergy.DESTRUCTION.accepts(wither.level().dimension());
    }

    static void witherBar(WitherBoss wither, GuardianEncounter guardian) {
        long started = GuardianAppearance.started(wither);
        if (!ownsWitherEncounter(wither, guardian) || started != guardian.started) {
            GuardianAppearance.witherBar(wither, null);
            if (started >= 0 && wither.isAlive()) {
                var vanilla = ((FractureWitherAccess) wither).shenron$guardianBossBar();
                vanilla.setName(wither.getDisplayName());
                vanilla.setColor(BossEvent.BossBarColor.PURPLE);
                int spawn = wither.getInvulnerableTicks();
                vanilla.setProgress(spawn > 0 ? 1f - spawn / 220f : wither.getHealth() / wither.getMaxHealth());
                vanilla.setVisible(true);
            }
            return;
        }
        var bar = ((FractureWitherAccess) wither).shenron$guardianBossBar();
        GuardianAppearance.witherBar(wither, bar.getId());
        var title = GuardianEncounter.title(RelicEnergy.DESTRUCTION);
        if (!bar.getName().equals(title)) bar.setName(title);
        if (guardian.ready) {
            // The vanilla event already transmits color to all tracking clients.
            bar.setColor(switch (guardian.combatPhase) {
                case 2 -> BossEvent.BossBarColor.YELLOW;
                case 3 -> BossEvent.BossBarColor.PURPLE;
                default -> GuardianEncounter.color(RelicEnergy.DESTRUCTION);
            });
            bar.setProgress(wither.getHealth() / wither.getMaxHealth());
        } else {
            // WHITE is reserved for the summon texture on this one translated event.
            bar.setColor(BossEvent.BossBarColor.WHITE);
            long age = wither.level().getGameTime() - guardian.started;
            bar.setProgress(Math.clamp((float) age / GuardianEncounter.AWAKENING_TICKS, 0f, 1f));
        }
        bar.setVisible(wither.isAlive());
    }

    public static boolean dragonBar(ServerLevel level, UUID dragon, ServerBossEvent bar, boolean visible) {
        var guardian = trial(FractureData.get(level.getServer()), RelicEnergy.ETERNITY, dragon);
        var title = GuardianEncounter.title(RelicEnergy.ETERNITY);
        if (guardian == null) {
            if (bar.getName().equals(title)) {
                bar.setName(Component.translatable("entity.minecraft.ender_dragon"));
                bar.setColor(BossEvent.BossBarColor.PINK);
                bar.setOverlay(BossEvent.BossBarOverlay.PROGRESS);
            }
            return visible;
        }
        bar.setName(title);
        bar.setColor(GuardianEncounter.color(RelicEnergy.ETERNITY));
        bar.setOverlay(BossEvent.BossBarOverlay.NOTCHED_20);
        return visible && guardian.ready;
    }

    static void sync(ServerPlayer player, FractureData data, long now) {
        data.domains.values().forEach(d -> {
            var energy = d.energy;
            var guardian = d.trial;
            if (d.failed || d.resolved || player.level().dimension() != (d.legacyTransfer ? d.world() : energy.realm())) return;
            if (!guardian.ready) sendAwakening(player, data, energy, guardian, now, true);
            else {
                var boss = guardian.find(player.serverLevel());
                if (boss != null) sendAura(player, data, energy, guardian, boss);
            }
        });
        data.channel.sync(player, data, now);
        GuardianScenes.sync(player, data, now);
    }

    private static void sendAura(ServerPlayer player, FractureData data, RelicEnergy energy, GuardianEncounter guardian, LivingEntity boss) {
        if (!boss.isAlive() || player.distanceToSqr(boss) > 104 * 104) return;
        Vec3 origin = auraOrigin(boss);
        FracturePacket.send(player, data, new FracturePacket.Effect(FracturePacket.Kind.GUARDIAN_ACTIVE, origin,
                boss.getId(), origin, energy, 1, guardian.started, 0, data.energyMask));
    }

    private static void sendAwakening(ServerPlayer player, FractureData data, RelicEnergy energy, GuardianEncounter guardian,
                                      long now, boolean force) {
        long age = now - guardian.started;
        if (guardian.ready || age < 0 || age >= GuardianEncounter.AWAKENING_TICKS || player.level().dimension() != energy.realm()) return;
        var domain = data.domains.get(guardian.id);
        if (energy.closed() && data.parties.get(player.getUUID()) != domain) return;
        if (player.distanceToSqr(guardian.origin) > RANGE * RANGE
                && (domain == null || !domain.members.containsKey(player.getUUID()))) return;
        if (!guardian.viewers.add(player.getUUID()) && !force) return;
        var boss = guardian.find(player.serverLevel());
        FracturePacket.send(player, data, new FracturePacket.Effect(FracturePacket.Kind.AWAKENING, guardian.origin,
                boss == null ? 0 : boss.getId(), guardian.relicOrigin, energy, 1, guardian.started, (int) age, data.energyMask));
    }
}

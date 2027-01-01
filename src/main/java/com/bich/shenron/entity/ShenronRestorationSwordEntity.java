package com.bich.shenron.entity;

import com.bich.shenron.combat.ShenronRestorationRules;
import com.bich.shenron.combat.ShenronStunHandler;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** A living hit target for melee, projectiles and spells. Only the owner's ledger can change HP. */
public final class ShenronRestorationSwordEntity extends Mob {
    public static final float WIDTH = 1.4F, HEIGHT = 6.6F;
    public static final byte SHATTER = 84, CONVERGE = 85, HIT = 86;
    private static final EntityDataAccessor<Integer> OWNER = SynchedEntityData.defineId(
            ShenronRestorationSwordEntity.class, EntityDataSerializers.INT);
    private ShenronBossEntity caster;
    private int slot = -1;
    private Vec3 anchor;

    public ShenronRestorationSwordEntity(EntityType<? extends ShenronRestorationSwordEntity> type, Level level) {
        super(type, level);
        setNoAi(true);
        setNoGravity(true);
        setPersistenceRequired();
        noPhysics = true;
    }

    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, ShenronRestorationRules.BASE_HP)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1).add(Attributes.MOVEMENT_SPEED, 0);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(OWNER, -1);
    }

    void bind(ShenronBossEntity boss, int index, Vec3 point, float hp, float max) {
        caster = boss;
        slot = index;
        anchor = point;
        entityData.set(OWNER, boss.getId());
        setPos(point);
        syncHealth(hp, max);
    }

    void syncHealth(float hp, float max) {
        var attr = getAttribute(Attributes.MAX_HEALTH);
        if (attr != null) {
            if (!attr.getModifiers().isEmpty()) attr.removeModifiers();
            if (attr.getBaseValue() != max) attr.setBaseValue(max);
        }
        if (getHealth() != hp) super.setHealth(hp);
    }

    public ShenronBossEntity ownerBoss() {
        if (!level().isClientSide) return caster;
        return level().getEntity(entityData.get(OWNER)) instanceof ShenronBossEntity b ? b : null;
    }

    @Override public void tick() {
        // Static no-save proxy. No pathfinding, effect processing, despawn, gravity or mob AI.
        if (level().isClientSide) return;
        if (caster == null || caster.isRemoved() || !caster.isAlive()
                || !caster.restoration().owns(this, slot)) {
            discard();
            return;
        }
        if (!position().equals(anchor)) setPos(anchor);
        if (getDeltaMovement().lengthSqr() != 0) setDeltaMovement(Vec3.ZERO);
        if ((tickCount & 15) == 0) caster.restoration().syncSword(this, slot);
    }

    private static Player player(Entity source) {
        if (source instanceof Player p) return p;
        if (!(source instanceof LivingEntity) && source instanceof TraceableEntity spell
                && spell.getOwner() instanceof Player p) return p;
        return null;
    }

    @Override public boolean hurt(DamageSource source, float damage) {
        if (!(level() instanceof ServerLevel) || caster == null || isRemoved()
                || source == null || source.is(DamageTypes.GENERIC_KILL)
                || !Float.isFinite(damage) || damage <= 0) return false;
        Player player = player(source.getEntity());
        if (player == null) player = player(source.getDirectEntity());
        if (player == null || !player.isAlive() || player.isSpectator() || player.level() != level()
                || ShenronStunHandler.isStunned(player) || caster.isAlliedTo(player) || player.isAlliedTo(caster)
                || (com.bich.shenron.world.altar.AltarEncounter.bound(caster)
                    && !com.bich.shenron.world.altar.AltarEncounter.affects(caster, player))) return false;
        return caster.restoration().hit(this, slot, damage);
    }

    @Override
    @SuppressWarnings("deprecation") // NeoForge retains this override-only effect hook.
    public boolean canBeAffected(MobEffectInstance effect) { return false; }
    @Override public void setHealth(float hp) {
        if (caster == null) super.setHealth(hp); // constructor and client initialization only
    }
    @Override public void die(DamageSource source) { /* no loot or vanilla death sequence */ }
    @Override public boolean isPushable() { return false; }
    @Override public void teleportTo(double x, double y, double z) {}
    @Override public boolean teleportTo(ServerLevel level, double x, double y, double z,
            java.util.Set<RelativeMovement> relatives, float yaw, float pitch) { return false; }
    @Override public boolean isPickable() { return !isRemoved(); }
    @Override public void move(MoverType type, Vec3 motion) {}
    @Override public boolean startRiding(Entity vehicle, boolean force) { return false; }
    @Override public void checkDespawn() {}

    @Override public void handleEntityEvent(byte event) {
        if (event != SHATTER && event != CONVERGE && event != HIT) { super.handleEntityEvent(event); return; }
        if (!level().isClientSide) return;
        if (event == HIT) {
            for (int i = 0; i < 6; i++) {
                level().addParticle(ParticleTypes.ELECTRIC_SPARK,
                        getX(), getY() + HEIGHT * (.2 + .6 * random.nextDouble()), getZ(),
                        random.nextGaussian() * .08, .05, random.nextGaussian() * .08);
            }
            return;
        }
        Vec3 hilt = position().add(0, HEIGHT, 0);
        var boss = ownerBoss();
        if (boss == null) return;
        Vec3 core = boss.getBoundingBox().getCenter();
        // One vanilla entity event per removed sword. All fragments are client-side.
        if (event == SHATTER) {
            for (int i = 0; i < 16; i++) {
                Vec3 p = position().add(0, random.nextDouble() * HEIGHT, 0);
                level().addParticle(ParticleTypes.END_ROD, p.x, p.y, p.z,
                        random.nextGaussian() * .17, random.nextDouble() * .20, random.nextGaussian() * .17);
            }
        }
        for (int i = 0; i < 14; i++) {
            Vec3 p = hilt.lerp(core, i / 14D);
            Vec3 v = core.subtract(p).scale(.065);
            if (event == CONVERGE)
                level().addParticle(ParticleTypes.END_ROD, p.x, p.y, p.z, v.x, v.y, v.z);
            else level().addParticle(ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z,
                    random.nextGaussian() * .1, random.nextGaussian() * .1, random.nextGaussian() * .1);
        }
    }
}

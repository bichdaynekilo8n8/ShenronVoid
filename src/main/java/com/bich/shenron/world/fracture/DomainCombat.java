package com.bich.shenron.world.fracture;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.reborn.entity.PlasmaBolt;
import com.bich.shenron.reborn.entity.SkyBeam;
import com.bich.shenron.reborn.entity.VoidOrb;
import com.bich.shenron.registry.ModMobEffects;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.projectile.DragonFireball;
import net.minecraft.world.entity.projectile.Projectile;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.Map;
import java.util.WeakHashMap;

import static com.bich.shenron.world.fracture.DomainConfig.fraction;

/** All damage scaling is performed in the existing HIGH priority guardian hook. */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class DomainCombat {
    private static final ResourceLocation HASTE = id("domain_guardian_speed");
    private static final ResourceLocation FORMING = id("domain_forming");
    static void cinematic(ServerPlayer p,double slow) { adjust(p,Attributes.MOVEMENT_SPEED,FORMING,-slow); }
    private static final ResourceLocation SLOW = id("domain_pressure");
    private static final ResourceLocation JUMP = id("domain_gravity");
    private static final Map<ServerPlayer, RelicEnergy> INSIDE = new WeakHashMap<>();

    private DomainCombat() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, path);
    }

    private static Holder<MobEffect> effect(RelicEnergy type) {
        return switch (type) {
            case ABYSSAL -> ModMobEffects.ABYSSAL_PRESSURE;
            case DESTRUCTION -> ModMobEffects.CURSE_OF_RUIN;
            case ETERNITY -> ModMobEffects.VOID_DISTORTION;
        };
    }

    private static void adjust(LivingEntity actor, Holder<Attribute> key, ResourceLocation id, double amount) {
        var attribute = actor.getAttribute(key);
        if (attribute == null) return;
        var old = attribute.getModifier(id);
        if (old != null) {
            if (old.amount() == amount) return;
            attribute.removeModifier(id);
        }
        if (amount != 0) attribute.addTransientModifier(new AttributeModifier(id, amount,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }

    static void clearBoss(LivingEntity boss) { adjust(boss, Attributes.MOVEMENT_SPEED, HASTE, 0); }

    static void updateBoss(DomainInstance d, LivingEntity boss) {
        double bonus = boss.isAlive() && d.applies(boss) ? fraction(DomainConfig.of(d.energy).speed) : 0;
        if (!(boss instanceof EnderDragon)) adjust(boss, Attributes.MOVEMENT_SPEED, HASTE, bonus);
    }

    static double flightSpeed(WitherBoss boss) {
        var attribute = boss.getAttribute(Attributes.MOVEMENT_SPEED);
        var bonus = attribute == null ? null : attribute.getModifier(HASTE);
        return bonus == null ? 1 : 1 + bonus.amount();
    }

    private static RelicEnergy inside(FractureData data, ServerPlayer player) {
        if (!player.isAlive() || player.isSpectator() || player instanceof FakePlayer) return null;
        var party = data.parties.get(player.getUUID());
        if (party != null && party.applies(player)) return party.energy;
        if (player.level().dimension() != RelicEnergy.ETERNITY.arena()) return null;
        for (var d : data.domains.values()) if (d.layout == null && d.applies(player)) return d.energy;
        return null;
    }

    static boolean tracked(ServerPlayer player) { return INSIDE.containsKey(player); }

    private static final String HAZARD = "ShenronDomainHazard";

    // Mark only our own short, ambient effects. Leave existing potions and stronger replacements alone.
    static void afflict(ServerPlayer player, LivingEntity boss, Holder<MobEffect> effect, int ticks) {
        var tag = player.getPersistentData();
        var current = player.getEffect(effect);
        if (current != null && (!tag.contains(HAZARD) || !current.isAmbient() || current.isVisible()
                || current.getAmplifier() != 0 || current.isInfiniteDuration() || current.getDuration() > ticks)) return;
        if (player.addEffect(new MobEffectInstance(effect, ticks, 0, true, false), boss))
            tag.putBoolean(HAZARD, effect == net.minecraft.world.effect.MobEffects.WITHER);
    }

    private static void clearPlayer(ServerPlayer player) {
        var tag = player.getPersistentData();
        if (tag.contains(HAZARD)) {
            boolean curse = tag.getBoolean(HAZARD);
            var effect = curse ? net.minecraft.world.effect.MobEffects.WITHER : net.minecraft.world.effect.MobEffects.DARKNESS;
            var current = player.getEffect(effect);
            if (current != null && current.isAmbient() && !current.isVisible() && current.getAmplifier() == 0
                    && !current.isInfiniteDuration() && current.getDuration() <= (curse ? 65 : 110)) player.removeEffect(effect);
            tag.remove(HAZARD);
        }
        INSIDE.remove(player);
        for (var type : RelicEnergy.LIST)
            if (player.hasEffect(effect(type))) player.removeEffect(effect(type));
        adjust(player, Attributes.MOVEMENT_SPEED, SLOW, 0);
        adjust(player, Attributes.JUMP_STRENGTH, JUMP, 0);
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) clearPlayer(player);
    }

    static void updatePlayer(FractureData data, ServerPlayer player, boolean refresh) {
        var type = inside(data, player);
        var last = INSIDE.get(player);
        if (last != type || refresh && last == null && (player.getPersistentData().contains(HAZARD) || player.hasEffect(ModMobEffects.ABYSSAL_PRESSURE)
                || player.hasEffect(ModMobEffects.CURSE_OF_RUIN) || player.hasEffect(ModMobEffects.VOID_DISTORTION)))
            clearPlayer(player);
        if (type == null) return;
        var debuff = effect(type);
        if (last != type || refresh) {
            INSIDE.put(player, type);
            player.addEffect(new MobEffectInstance(debuff, 60, 0, true, false, true));
        }
        // Milk clears both damage and attribute penalties until the next refresh.
        boolean enabled = player.hasEffect(debuff);
        var rule = DomainConfig.of(type);
        adjust(player, Attributes.MOVEMENT_SPEED, SLOW, enabled ? -fraction(rule.slow) : 0);
        adjust(player, Attributes.JUMP_STRENGTH, JUMP, enabled ? -fraction(rule.jump) : 0);
    }

    private static DomainConfig penalty(FractureData data, Entity actor) {
        if (!(actor instanceof ServerPlayer player)) return null;
        var type = inside(data, player);
        return type != null && player.hasEffect(effect(type)) ? DomainConfig.of(type) : null;
    }

    @SubscribeEvent public static void heal(LivingHealEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getAmount() <= 0) return;
        var rule = penalty(FractureData.get(player.server), player);
        if (rule != null && rule.healing != null)
            event.setAmount((float)(event.getAmount() * (1 - fraction(rule.healing))));
    }

    // Preserve vanilla damage types, aggro, attribution and invulnerability on unlabelled guardian hits.
    private record Hit(DamageSource source, LivingEntity target, Entity owner, boolean energy) {}
    private static final ThreadLocal<Hit> SKILL = new ThreadLocal<>();

    private static boolean hit(Hit hit, float damage) {
        var previous = SKILL.get();
        SKILL.set(hit);
        try {
            return hit.target.hurt(hit.source, damage);
        } finally {
            if (previous == null) SKILL.remove();
            else SKILL.set(previous);
        }
    }

    public static boolean magic(Entity fx, LivingEntity target, float damage) {
        var source = fx.damageSources().magic();
        if (!(fx.level() instanceof ServerLevel level) || !fx.getPersistentData().hasUUID(GuardianCombat.OWNER))
            return target.hurt(source, damage);
        var owner = level.getEntity(fx.getPersistentData().getUUID(GuardianCombat.OWNER));
        return hit(new Hit(source, target, owner, false), damage);
    }

    static void special(LivingEntity boss, LivingEntity target, float damage) {
        hit(new Hit(boss.damageSources().indirectMagic(boss, boss), target, boss, true), damage);
    }

    public static void crystalLaser(EnderDragon dragon, ServerPlayer player, float damage) {
        if (damage <= 0) return;
        player.invulnerableTime = 0;
        hit(new Hit(dragon.damageSources().mobAttack(dragon), player, dragon, true), damage);
    }

    private static DomainConfig owner(FractureData data, Entity actor) {
        if (!(actor instanceof LivingEntity)) return null;
        var field = data.domains.get(actor.getUUID());
        return field != null && field.view().owns(actor) && field.applies(actor) ? DomainConfig.of(field.energy) : null;
    }

    static void damage(LivingIncomingDamageEvent event, Entity attacker) {
        var target = event.getEntity();
        var source = event.getSource();
        if (!(target.level() instanceof ServerLevel level) || source.is(DamageTypes.GENERIC_KILL)
                || !Float.isFinite(event.getAmount()) || event.getAmount() <= 0) return;
        var data = FractureData.get(level.getServer());
        if (data.domains.isEmpty()) return;
        var skill = SKILL.get();
        boolean tagged = skill != null && skill.target == target && skill.source == source;
        if (tagged) {
            SKILL.remove();
            attacker = skill.owner;
        }
        Entity direct = source.getDirectEntity();
        if (attacker == null && direct instanceof AreaEffectCloud cloud) attacker = cloud.getOwner();
        if (attacker != null && attacker.level() != level) attacker = null;
        double scale = 1;
        var offensive = owner(data, attacker);
        if (offensive != null && (!(target instanceof ServerPlayer)
                || data.domains.get(attacker.getUUID()).applies(target))) {
            boolean energy = tagged && skill.energy || direct instanceof PlasmaBolt || direct instanceof VoidOrb
                    || direct instanceof SkyBeam || direct instanceof DragonFireball || direct instanceof AreaEffectCloud
                    || source.is(DamageTypes.DRAGON_BREATH) || source.is(DamageTypes.INDIRECT_MAGIC);
            scale *= 1 + fraction(offensive.damage) + (energy ? fraction(offensive.energy) : 0);
        }
        var defense = owner(data, target);
        if (defense != null) scale *= 1 - fraction(defense.defense);
        var shooter = penalty(data, attacker);
        if (shooter != null) {
            scale *= 1 - fraction(shooter.outgoing);
            if (direct instanceof Projectile || source.is(DamageTypeTags.IS_PROJECTILE))
                scale *= 1 - fraction(shooter.ranged);
        }
        if (source.is(DamageTypeTags.IS_FIRE)) {
            var victim = penalty(data, target);
            if (victim != null) scale *= 1 + fraction(victim.fire);
        }
        if (scale != 1) event.setAmount((float)Math.min(Float.MAX_VALUE, event.getAmount() * scale));
    }
}

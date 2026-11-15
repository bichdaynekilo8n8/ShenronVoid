package com.bich.shenron.combat;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.registry.ModDamageTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import java.util.UUID;

/** Explicit raw-damage contract for inherited Giant Sword. No fourth compensation hit.
 * Three independently attributed full budgets in one server tick, one terminal death callback.
 * Direct health/absorption application bypasses hurt caps, DPS/i-frame gates and reflection hooks.
 */
public final class ShenronSwordDamage {
    private static final ThreadLocal<UUID> IN_PROGRESS=new ThreadLocal<>();
    private ShenronSwordDamage() { }
    public static boolean blocksReturn(ShenronBossEntity boss,DamageSource source) {
        return boss.getUUID().equals(IN_PROGRESS.get())&&!source.is(DamageTypes.GENERIC_KILL);
    }
    public static boolean apply(ShenronBossEntity boss,LivingEntity victim,double multiplier) {
        if(!(boss.level() instanceof ServerLevel level)||!boss.isAlive()||boss.isAwakening()
                ||boss.isCombatSuppressed()||!boss.isPhase2()||!boss.isValidCombatTarget(victim)
                ||victim.isAlliedTo(boss))return false;
        float amount=(float)ShenronSwordRules.componentDamage(victim.getMaxHealth(),boss.getMaxHealth(),
                multiplier * boss.getAttackGrowthMultiplier() * boss.getAttackOutputScale()
                        * (boss.isFinalRage() ? 2D : 1D));
        if(amount<=0||!Float.isFinite(amount))return false;
        DamageSource[] sources={boss.damageSources().mobAttack(boss),
                boss.damageSources().source(DamageTypes.MAGIC,boss),
                boss.damageSources().source(ModDamageTypes.SHENRON_VOID,boss)};
        UUID previous=IN_PROGRESS.get();IN_PROGRESS.set(boss.getUUID());
        float before=victim.getHealth(),absorption=victim.getAbsorptionAmount();
        try {
            victim.setLastHurtByMob(boss);
            // Do not skip components 2/3 merely because component 1 was lethal.
            // All three belong to the same simultaneous impact, with deferred die().
            for(DamageSource source:sources) {
                if (boss.isRemoved() || !boss.isAlive() || boss.isCombatSuppressed()
                        || victim.isRemoved() || boss.isAlliedTo(victim) || victim.isAlliedTo(boss)) break;
                float shield=Math.max(0,victim.getAbsorptionAmount());
                float absorbed=Math.min(shield,amount);
                victim.setAbsorptionAmount(Math.max(0,shield-absorbed));
                float healthDamage=amount-absorbed;
                if(healthDamage>0) {
                    com.bich.shenron.command.CommandImmortality.record(victim, healthDamage);
                    victim.getCombatTracker().recordDamage(source,healthDamage);
                    victim.setHealth((float)Math.max(0,(double)victim.getHealth()-healthDamage));
                }
                level.broadcastDamageEvent(victim,source);
            }
            victim.hurtMarked=true;
            if(victim instanceof Player player) {
                player.getFoodData().setFoodLevel(0);player.getFoodData().setSaturation(0);
            }
            if(victim.getHealth()<=0&&!victim.isRemoved())victim.die(sources[2]);
            return com.bich.shenron.command.CommandImmortality.enabled(victim)||victim.getHealth()<before||victim.getAbsorptionAmount()<absorption;
        } finally {
            if(previous==null)IN_PROGRESS.remove();else IN_PROGRESS.set(previous);
        }
    }
}

package com.bich.shenron.combat;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.combat.LindverHomingBarrageSystem;
import net.minecraft.world.damagesource.DamageTypes;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

/**
 * Day 15-16: mot diem xu ly duy nhat cho damage Shield + khoa HP.
 * Duoc NeoForge tu dang ky vao GAME event bus; KHONG dang ky lan nua trong class mod.
 */
@EventBusSubscriber(modid = "shenronvoid")
public final class ShenronShieldDamageHandler {

    private ShenronShieldDamageHandler() {
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof LindverEntity lindver) {
            if (event.getSource().is(DamageTypes.GENERIC_KILL)) return;
            if (lindver.isSummoning()) {
                event.setCanceled(true);
                return;
            }
            if (LindverHomingBarrageSystem.isActive(lindver)) {
                event.setCanceled(true);
                return;
            }
            ShenronBossEntity owner = ShenronPhase4Controller.findOwner(lindver);
            if (lindver.level().isClientSide || event.isCanceled()) return;
            if (owner == null) {
                if (lindver.getPersistentData().hasUUID(ShenronPhase4Controller.OWNER_TAG))
                    event.setCanceled(true);
                return;
            }
            // Final cap after any other incoming-damage listeners.
            if (!Float.isFinite(event.getAmount()) || event.getAmount() <= 0.0F) {
                event.setCanceled(true);
                return;
            }
            event.setAmount(Math.min(100.0F, event.getAmount()));
            owner.rememberLastAttacker(event.getSource());
            if (ShenronDamageRules.isImmuneDamage(event.getSource())) {
                event.setCanceled(true);
            } else if (owner.hasShield()) {
                // The first hit that breaks the shield never spills into HP.
                owner.recordIncomingAttack(event.getSource(),
                        ShenronShieldSystem.calculateShieldDamage(
                                event.getAmount(), owner.getMaxShield()));
                float before = owner.getShield();
                owner.tryAbsorbIncomingDamage(event.getAmount());
                if (owner.getShield() < before)
                    LindverCombatController.recordSuccessfulIncomingDamage(lindver);
                event.setCanceled(true);
            } else if (owner.isHpDamageLocked() || owner.hasSpecialHpProtection()) {
                event.setCanceled(true);
            }
            return;
        }
        if (!(event.getEntity() instanceof ShenronBossEntity boss)) {
            return;
        }

        // Quan ly HP/Shield tren server, khong xu ly hai lan o client.
        if (boss.level().isClientSide || event.isCanceled()) {
            return;
        }

        // Lenh /kill la thao tac quan tri, khong bi co che boss can thiep.
        if (event.getSource().is(DamageTypes.GENERIC_KILL)) {
            return;
        }
        if (boss.isPhase4()) {
            event.setCanceled(true);
            return;
        }

        boss.enforceCombatIntegrity();

        // Van ghi nho nguoi danh gan nhat, ngay ca don dang duoc mien nhiem.
        boss.rememberLastAttacker(event.getSource());

        // Shenron mien nhiem Void va nhung damage type duoc danh dau.
        // Khong mat Shield hay HP.
        if (ShenronDamageRules.isImmuneDamage(event.getSource())
                || ShenronDamageRules.isSelfInflicted(event.getSource(), boss)) {
            event.setCanceled(true);
            return;
        }

        if (ShenronPhase3SkillSystem.tryReflectDamage(
                boss, event.getSource(), event.getAmount())) {
            event.setCanceled(true);
            return;
        }

        if (boss.tryPhase3Dodge(event.getSource())) {
            event.setCanceled(true);
            return;
        }

        // Lay damage goc truoc moi khang damage cua Shenron.
        // Shield KHONG nhan noi tai, cap damage HP hay khoa HP 1 giay.
        float incomingDamage = event.getAmount();
        if (!Float.isFinite(incomingDamage) || incomingDamage <= 0.0F) {
            event.setCanceled(true);
            return;
        }

        if (boss.hasShield()) {
            float actualShieldDamage = ShenronShieldSystem.calculateShieldDamage(
                    incomingDamage, boss.getMaxShield());
            boss.recordIncomingAttack(event.getSource(), actualShieldDamage);
            boss.tryAbsorbIncomingDamage(incomingDamage);
            // Shield du chi 1 diem cung hap thu tron don danh, khong tran sang HP.
            event.setCanceled(true);
            return;
        }

        // Chi khi Shield da het moi cho damage di tiep den pipeline HP.
        // Cap 100 va noi tai HP duoc xu ly dung mot lan
        // trong LivingDamageEvent.Pre, sau giap/thuoc cua vanilla.
        if (boss.isHpDamageLocked() || boss.hasSpecialHpProtection()) {
            event.setCanceled(true);
        }
    }

    /** Gioi han 100 va ap dung noi tai 1 sau giap/thuoc, truoc khi HP giam. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDamageBeforeHealth(LivingDamageEvent.Pre event) {
        if (event.getEntity() instanceof LindverEntity lindver) {
            if (event.getSource().is(DamageTypes.GENERIC_KILL)) return;
            if (lindver.isSummoning()) {
                event.setNewDamage(0.0F);
                return;
            }
            if (LindverHomingBarrageSystem.isActive(lindver)) {
                event.setNewDamage(0.0F);
                return;
            }
            ShenronBossEntity owner = ShenronPhase4Controller.findOwner(lindver);
            if (owner == null && !lindver.level().isClientSide
                    && lindver.getPersistentData().hasUUID(ShenronPhase4Controller.OWNER_TAG)) {
                event.setNewDamage(0.0F);
                return;
            }
            if (owner != null && !lindver.level().isClientSide) {
                float damage = Math.min(100.0F, event.getNewDamage());
                // Let vanilla calculate damage, then consume it before LindverEntity HP changes.
                event.setNewDamage(0.0F);
                if (owner.receiveLindverHealthDamage(event.getSource(), damage))
                    LindverCombatController.recordSuccessfulIncomingDamage(lindver);
                ShenronPhase4Controller.syncHealth(owner, lindver);
            }
            return;
        }
        if (!(event.getEntity() instanceof ShenronBossEntity boss)
                || boss.level().isClientSide
                || event.getSource().is(DamageTypes.GENERIC_KILL)) {
            return;
        }
        // Cua cuoi cho damage bi mod chen thang vao giai doan Pre.
        if (ShenronDamageRules.isImmuneDamage(event.getSource())
                || ShenronDamageRules.isSelfInflicted(event.getSource(), boss)) {
            event.setNewDamage(0.0F);
            return;
        }
        // Lop chan cuoi: khong cho bat ky damage pipeline nao tru HP khi con giap.
        if (boss.hasShield() || boss.isHpDamageLocked()
                || boss.hasSpecialHpProtection()) {
            event.setNewDamage(0.0F);
            return;
        }

        // Toan bo quy tac rieng cua HP nam tai mot diem duy nhat:
        // Khong cong them mot lop khang damage an nao ngoai noi tai 1.
        float cappedDamage = ShenronDamageRules.capIncomingDamage(event.getNewDamage());
        float finalDamage = ShenronDamageRules.applyPassiveOneToHealth(
                cappedDamage, boss.getHealth(), boss.getMaxHealth()
        );

        if (!Float.isFinite(finalDamage) || finalDamage <= 0.0F) {
            event.setNewDamage(0.0F);
            return;
        }

        // Counter/Combo Break doc dung damage se tru vao HP; khong tao event moi.
        boss.recordIncomingAttack(event.getSource(), finalDamage);

        // Don chi mang cua Phase 1 se kich hoat thuc tinh, khong cho HP ve 0.
        // Phase 2 nhan damage va co the chet binh thuong.
        if (finalDamage > 0.0F && boss.isPhase1()
                && finalDamage >= boss.getHealth()
                && boss.awakenInsteadOfDying(event.getSource())) {
            event.setNewDamage(0.0F);
            return;
        }

        if (finalDamage > 0.0F && boss.isPhase2() && !boss.isPhase3()
                && boss.getCombatPhase() == 2
                && finalDamage >= boss.getHealth()
                && boss.enterPhaseThreeInsteadOfDying(event.getSource())) {
            event.setNewDamage(0.0F);
            return;
        }

        if (finalDamage > 0.0F && boss.isPhase3()
                && finalDamage >= boss.getHealth()
                && boss.enterPhaseFourInsteadOfDying(event.getSource())) {
            event.setNewDamage(0.0F);
            return;
        }

        event.setNewDamage(finalDamage);
    }

    @SubscribeEvent
    public static void onHpActuallyDamaged(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof ShenronBossEntity boss)) {
            return;
        }

        if (!boss.level().isClientSide && event.getNewDamage() > 0.0F) {
            // Chay SAU khi HP that su giam, khong chay khi chi tru Shield.
            boss.markHpDamaged();
        }
    }
}

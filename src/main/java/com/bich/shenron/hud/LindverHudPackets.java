package com.bich.shenron.hud;

import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.hud.client.LindverHudClientState;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.UUID;

import static com.bich.shenron.hud.LindverHudSyncPayload.*;

/** Only the viewers of this exact HP event receive the combined HUD. */
public final class LindverHudPackets {
    public static final String PHASE_FOUR_MARKER = "boss.shenronvoid.lindver_phase4";
    private LindverHudPackets() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("lindver_hud_3").playToClient(TYPE, STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> LindverHudClientState.accept(payload)));
    }

    public static void send(ServerPlayer viewer, ServerBossEvent bar, UUID owner, LindverEntity body,
                            int age, boolean completed) {
        int flags = GLASS | (body.isUltimateLaserAimLocked() ? LOCKED : 0) | (completed ? COMPLETED : 0);
        float maximum = body.getBossMaxShield();
        PacketDistributor.sendToPlayer(viewer, new LindverHudSyncPayload(bar.getId(), owner,
                body.getHealth() / body.getMaxHealth(), maximum > 0 ? body.getBossShield() / maximum : 0,
                4, flags, age, body.getUltimateLaserPhase()));
    }

    public static void stop(ServerPlayer viewer, ServerBossEvent bar) {
        PacketDistributor.sendToPlayer(viewer, LindverHudSyncPayload.stop(bar.getId()));
    }

    /** Per-entity cache. No viewer map or entity references survive despawn. */
    public static final class Publisher {
        private LindverHudSyncPayload previous;
        private long lastSent;
        public void update(ShenronBossEntity boss, ServerBossEvent bar, int castAge, ServerPlayer joined) {
            if (boss.level().isClientSide || boss.isShadowClone() || bar.getPlayers().isEmpty()
                    || boss.isPhase4() && !boss.isPhaseFourSummoning()) return;
            int phase = Math.max(1, boss.getCombatPhase());
            boolean dying = boss.isDeathCinematic() || boss.isDeathCharging() || boss.isDeathLanding();
            int flags = dying ? DEATH : boss.isFinalRage() ? FINAL : boss.hasCinematicPose() ? CINEMATIC
                    : (boss.isVoidRage() ? VOID_RAGE : 0) | (boss.isUltimateCasting() ? CAST : 0);
            int clock = dying ? Math.min(48, boss.getDeathCinematicTicks())
                    : boss.isFinalRage() ? boss.getFinalRageTicks()
                    : boss.hasCinematicPose() ? boss.getCinematicElapsed()
                    : boss.isUltimateCasting() ? Math.max(0, castAge) : 0;
            if (boss.isRestoring() && (flags & (CINEMATIC | FINAL | DEATH)) == 0) {
                flags |= LOCKED;
                clock = restorationClock(boss.restorationRemaining(), boss.restorationCount());
            }
            float hp = dying ? 0 : boss.getDisplayedBossHealth() / boss.getMaxHealth();
            float armor = dying ? 0 : boss.getShieldRatio();
            long now = boss.level().getGameTime();
            if (joined == null && previous != null && previous.phase() == phase && previous.flags() == flags
                    && previous.clock() == clock && previous.hp() == hp && previous.armor() == armor
                    && now >= lastSent && now - lastSent < 40) return;
            var sample = new LindverHudSyncPayload(bar.getId(), boss.getUUID(), hp, armor, phase, flags, clock, 0);
            if (joined != null) {
                PacketDistributor.sendToPlayer(joined, sample);
                return;
            }
            previous = sample;
            lastSent = now;
            for (ServerPlayer viewer : bar.getPlayers()) PacketDistributor.sendToPlayer(viewer, sample);
        }
    }
}

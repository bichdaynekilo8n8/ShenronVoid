package com.bich.shenron.client.event;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.Comparator;

/** One local, streamed soundtrack for the nearby Shenron encounter. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class ShenronBossMusicHandler {
    private static final double MUSIC_RANGE = 48.0D;
    private static final int DEATH_MUSIC_FADE_END_TICK = 350;
    private static BossTrack currentTrack;
    private static BossTrack outgoingTrack;
    private static long clientTicks;

    private ShenronBossMusicHandler() { }

    private static boolean isOutro(ShenronBossEntity boss) {
        return boss.isDeathCharging() || boss.isDeathLanding()
                || (boss.isDeathCinematic()
                && boss.getDeathCinematicTicks() < DEATH_MUSIC_FADE_END_TICK);
    }

    private static boolean canHear(Minecraft mc, ShenronBossEntity boss) {
        return boss.level() == mc.level && !boss.isRemoved() && boss.isAlive()
                && !boss.isShadowClone()
                && (!boss.isDeathCinematic()
                    || boss.getDeathCinematicTicks() < DEATH_MUSIC_FADE_END_TICK)
                && (boss.isBossMusicActive() || isOutro(boss))
                && boss.distanceToSqr(mc.player) <= MUSIC_RANGE * MUSIC_RANGE;
    }

    private static int availableGroup(Minecraft mc, int phase) {
        int group = ShenronMusicRules.trackGroup(phase);
        String file = group == 4 ? ModSounds.PHASE4_MUSIC_ID
                : group == 5 ? ModSounds.PHASE5_MUSIC_ID : "shenron_boss_music";
        ResourceLocation resource = ResourceLocation.fromNamespaceAndPath(
                ShenronMod.MODID, "sounds/music/" + file + ".ogg");
        // Optional phase files fall back to the working base soundtrack.
        return group != 1 && mc.getResourceManager().getResource(resource).isEmpty() ? 1 : group;
    }

    private static SoundEvent soundFor(int group) {
        return group == 4 ? ModSounds.LINDVER_PHASE4_MUSIC.get()
                : group == 5 ? ModSounds.SHENRON_PHASE5_MUSIC.get()
                : ModSounds.SHENRON_BOSS_MUSIC.get();
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ++clientTicks;
        if (mc.level == null || mc.player == null || !mc.player.isAlive()
                || mc.player.isSpectator()
                || mc.options.getSoundSourceVolume(SoundSource.MASTER) <= 0.0F
                || mc.options.getSoundSourceVolume(SoundSource.RECORDS) <= 0.0F) {
            stopTrack();
            return;
        }
        ShenronBossEntity boss = mc.level.getEntitiesOfClass(ShenronBossEntity.class,
                mc.player.getBoundingBox().inflate(MUSIC_RANGE), entity -> canHear(mc, entity))
                .stream().min(Comparator.comparingDouble(entity -> entity.distanceToSqr(mc.player)))
                .orElse(null);
        // Keep the existing death outro if the final ascent leaves the search box.
        if (boss == null && currentTrack != null && currentTrack.boss.level() == mc.level
                && !currentTrack.boss.isRemoved() && isOutro(currentTrack.boss))
            boss = currentTrack.boss;
        if (boss == null) {
            stopTrack();
            return;
        }

        // Retain the Phase-4 bed until the release; do not announce Phase 5 at tick zero.
        int audiblePhase = boss.isPhaseFourSummoning()&&boss.getPhaseFourSummonTicks()<120?3:boss.isPhaseFiveAwakening()
                && boss.getPhaseFiveAwakeningTicks() < 380 ? 4 : boss.getCombatPhase();
        int group = availableGroup(mc, audiblePhase);
        if (currentTrack == null || ShenronMusicRules.shouldRestart(
                currentTrack.boss == boss, currentTrack.group == group,
                currentTrack.isStopped(), mc.getSoundManager().isActive(currentTrack),
                (int) Math.min(Integer.MAX_VALUE, clientTicks - currentTrack.startedAt))) {
            if (outgoingTrack != null) mc.getSoundManager().stop(outgoingTrack);
            outgoingTrack = currentTrack;
            if (outgoingTrack != null) outgoingTrack.fadeOutTicks = 30;
            currentTrack = new BossTrack(boss, group, clientTicks);
            mc.getMusicManager().stopPlaying();
            mc.getSoundManager().play(currentTrack);
        }
        if (clientTicks % 100L == 0L) mc.getMusicManager().stopPlaying();
    }

    private static void stopTrack() {
        if (currentTrack != null) Minecraft.getInstance().getSoundManager().stop(currentTrack);
        if (outgoingTrack != null) Minecraft.getInstance().getSoundManager().stop(outgoingTrack);
        currentTrack = null;
        outgoingTrack = null;
    }

    private static final class BossTrack extends AbstractTickableSoundInstance {
        private final ShenronBossEntity boss;
        private final int group;
        private final long startedAt;
        private int age;
        private int fadeOutTicks = -1;
        private float retireVolume;
        private float abyssalGain=1,abyssalRecoveryStart=1;
        private int abyssalRecovery=16;
        private boolean wasAbyssal;

        private BossTrack(ShenronBossEntity boss, int group, long startedAt) {
            super(soundFor(group), SoundSource.RECORDS, RandomSource.create());
            this.boss = boss;
            this.group = group;
            this.startedAt = startedAt;
            this.looping = true;
            this.attenuation = Attenuation.NONE;
            this.relative = true;
            this.volume = 0.0F;
            this.pitch = 1.0F;
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }

        @Override
        public void tick() {
            Minecraft mc = Minecraft.getInstance();
            if(mc.isPaused()&&(boss.isPhase3Awakening()||wasAbyssal||abyssalRecovery<16))return;
            if (mc.level == null || mc.player == null || !mc.player.isAlive()
                    || mc.player.isSpectator() || boss.level() != mc.level
                    || boss.isRemoved() || !boss.isAlive()) {
                this.stop();
                return;
            }
            if (fadeOutTicks >= 0) {
                if (fadeOutTicks == 30) retireVolume = this.volume;
                this.volume = retireVolume * fadeOutTicks-- / 30.0F;
                if (fadeOutTicks <= 0) this.stop();
                return;
            }
            this.volume = .85F * Math.min(1.0F, ++age / 40.0F);
            if(boss.getCombatPhase()!=3){abyssalGain=1;wasAbyssal=false;abyssalRecovery=16;}
            if(boss.isPhase3Awakening()){
                abyssalGain=com.bich.shenron.combat.AbyssalAwakeningRules.music(boss.getCinematicTicks(0));
                wasAbyssal=true;abyssalRecovery=0;
            }else if(wasAbyssal){
                wasAbyssal=false;abyssalRecoveryStart=abyssalGain;abyssalRecovery=0;
            }
            if(!boss.isPhase3Awakening()&&abyssalRecovery<16)
                abyssalGain=abyssalRecoveryStart+(1-abyssalRecoveryStart)*(float)com.bich.shenron.combat.AbyssalAwakeningRules.h(++abyssalRecovery/16D);
            this.volume*=abyssalGain;
            if(boss.isPhaseFourSummoning()){
                float t=boss.getCinematicTicks(0);
                float mix=group==1?(t<120?1-.85F*(float)com.bich.shenron.combat.LindverInvocationRules.smooth((t-60)/40):.15F+.85F*(float)com.bich.shenron.combat.LindverInvocationRules.smooth((t-120)/20))
                        :(float)com.bich.shenron.combat.LindverInvocationRules.smooth((t-120)/20);
                this.volume*=mix;
            }
            if (boss.isPhaseFiveAwakening()) {
                float t = boss.getPhaseFiveAwakeningTicks();
                float duck = 1.0F - .78F * com.bich.shenron.combat.ShenronPhase5Rules.between(t, 0, 60);
                if (t < 380) duck *= 1.0F - com.bich.shenron.combat.ShenronPhase5Rules.between(t, 300, 380);
                else duck = .3F + .7F * com.bich.shenron.combat.ShenronPhase5Rules.between(t, 380, 400);
                this.volume *= duck;
            }
            if (boss.isPhase5() && boss.isDeathCharging()) {
                float t = boss.getDeathChargeTicks();
                this.volume *= 1 - com.bich.shenron.combat.ShenronPhase5Rules.between(t, 20, 110);
                return;
            }
            if (boss.isPhase5() && boss.isDeathCinematic()) {
                float t = boss.getDeathCinematicTicks();
                this.volume *= .32F * com.bich.shenron.combat.ShenronPhase5Rules.between(t, 45, 120)
                        * (1-com.bich.shenron.combat.ShenronPhase5Rules.between(t, 260, 350));
                if (t >= 350) this.stop();
                return;
            }
            if (boss.isDeathCinematic()) {
                int tick = boss.getDeathCinematicTicks();
                double progress = Math.min(1.0D, Math.max(0.0D,
                        tick / (double) DEATH_MUSIC_FADE_END_TICK));
                this.volume = 0.85F * (float) (0.5D + 0.5D * Math.cos(Math.PI * progress));
                if (tick >= DEATH_MUSIC_FADE_END_TICK) this.stop();
                return;
            }
            if (boss.isDeathCharging() || boss.isDeathLanding()) return;
            if (!canHear(mc, boss)) this.stop();
        }
    }
}

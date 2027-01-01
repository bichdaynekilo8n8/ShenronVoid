package com.bich.shenron.client.event;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.ShenronDeathCinematic;
import com.bich.shenron.registry.ModSounds;
import com.bich.shenron.world.UnknownRealm;
import com.bich.shenron.world.altar.ShenronMusicPacket;
import com.bich.shenron.world.altar.ShenronMusicPacket.Cue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

import java.util.Comparator;
import java.util.UUID;

import static com.bich.shenron.world.altar.ShenronMusicPacket.DEATH_FADE_END;
import static com.bich.shenron.world.altar.ShenronMusicPacket.INVOCATION_HANDOFF;
import static com.bich.shenron.world.altar.ShenronMusicPacket.REBIRTH_HANDOFF;

/** One streamed soundtrack for the current Shenron encounter. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class ShenronBossMusicHandler {
    private static final double MUSIC_RANGE = 48.0D;
    private static BossTrack currentTrack;
    private static BossTrack outgoingTrack;
    private static long clientTicks;

    private ShenronBossMusicHandler() { }

    public static boolean isBossTrack(SoundInstance sound) {
        return sound instanceof BossTrack;
    }

    public static boolean occupiesMusicChannel() {
        return currentTrack != null || outgoingTrack != null;
    }

    private static boolean isOutro(ShenronBossEntity boss) {
        return boss.isDeathCharging() || boss.isDeathLanding()
                || (boss.isDeathCinematic()
                && boss.getDeathCinematicTicks() < (boss.isLastCovenant() ? ShenronDeathCinematic.BATTLE_FADE : DEATH_FADE_END));
    }

    private static boolean canHear(Minecraft mc, ShenronBossEntity boss) {
        return boss.level() == mc.level && !boss.isRemoved() && boss.isAlive()
                && !boss.isShadowClone()
                && (!boss.isDeathCinematic()
                    || isOutro(boss))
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
        boolean dimensionWide = mc.level != null && mc.level.dimension().equals(UnknownRealm.KEY);
        if (mc.level == null || mc.player == null || (!dimensionWide && (!mc.player.isAlive() || mc.player.isSpectator()))
                || mc.options.getSoundSourceVolume(SoundSource.MASTER) <= 0.0F
                || mc.options.getSoundSourceVolume(SoundSource.RECORDS) <= 0.0F) {
            stopTrack();
            return;
        }
        if (currentTrack != null && currentTrack.level != mc.level) stopTrack();
        if (outgoingTrack != null && outgoingTrack.isStopped()) outgoingTrack = null;

        if (dimensionWide) {
            var snapshot = ShenronMusicPacket.clientSnapshot(mc.level);
            if (snapshot == null) {
                stopTrack();
                return;
            }
            var packet = snapshot.packet();
            int ticks = snapshot.ticks(mc.level.getGameTime());
            if (packet.cue() == Cue.LAST_COVENANT) {
                if (currentTrack == null || !currentTrack.bossId.equals(packet.bossId())
                        || ticks >= ShenronDeathCinematic.BATTLE_FADE) stopTrack();
                return;
            }
            if (packet.cue() == Cue.DEATH_ASCENT && ticks >= DEATH_FADE_END) {
                stopTrack();
                if (clientTicks % 100L == 0L) mc.getMusicManager().stopPlaying();
                return;
            }
            int phase = ShenronMusicRules.audiblePhase(packet.phase(),
                    packet.cue() == Cue.INVOCATION && ticks < INVOCATION_HANDOFF,
                    packet.cue() == Cue.REBIRTH && ticks < REBIRTH_HANDOFF);
            play(mc, null, packet.bossId(), phase);
            return;
        }

        ShenronBossEntity boss = mc.level.getEntitiesOfClass(ShenronBossEntity.class,
                mc.player.getBoundingBox().inflate(MUSIC_RANGE), entity -> canHear(mc, entity))
                .stream().min(Comparator.comparingDouble(entity -> entity.distanceToSqr(mc.player)))
                .orElse(null);
        // Keep the existing death outro if the final ascent leaves the search box.
        if (boss == null && currentTrack != null && currentTrack.boss != null
                && currentTrack.boss.level() == mc.level
                && !currentTrack.boss.isRemoved() && isOutro(currentTrack.boss))
            boss = currentTrack.boss;
        if (boss == null) {
            stopTrack();
            return;
        }

        int phase = ShenronMusicRules.audiblePhase(boss.getCombatPhase(),
                boss.isPhaseFourSummoning() && boss.getPhaseFourSummonTicks() < INVOCATION_HANDOFF,
                boss.isPhaseFiveAwakening() && boss.getPhaseFiveAwakeningTicks() < REBIRTH_HANDOFF);
        play(mc, boss, boss.getUUID(), phase);
    }

    private static void play(Minecraft mc, ShenronBossEntity boss, UUID bossId, int phase) {
        int group = availableGroup(mc, phase);
        if (currentTrack == null || ShenronMusicRules.shouldRestart(
                boss == null ? bossId.equals(currentTrack.bossId) : currentTrack.boss == boss,
                currentTrack.group == group,
                currentTrack.isStopped(), mc.getSoundManager().isActive(currentTrack),
                (int) Math.min(Integer.MAX_VALUE, clientTicks - currentTrack.startedAt))) {
            if (outgoingTrack != null) mc.getSoundManager().stop(outgoingTrack);
            outgoingTrack = currentTrack;
            if (outgoingTrack != null) outgoingTrack.fadeOutTicks = 30;
            currentTrack = new BossTrack(mc.level, boss, bossId, group, clientTicks);
            mc.getMusicManager().stopPlaying();
            mc.getSoundManager().play(currentTrack);
        }
        if (clientTicks % 100L == 0L) mc.getMusicManager().stopPlaying();
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (!(event.getLevel() instanceof ClientLevel level)) return;
        ShenronMusicPacket.clearClientSnapshot(level);
        if (currentTrack != null && currentTrack.level == level) stopTrack();
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        ShenronMusicPacket.clearClientSnapshot(Minecraft.getInstance().level);
        stopTrack();
    }

    private static void stopTrack() {
        if (currentTrack != null) Minecraft.getInstance().getSoundManager().stop(currentTrack);
        if (outgoingTrack != null) Minecraft.getInstance().getSoundManager().stop(outgoingTrack);
        currentTrack = null;
        outgoingTrack = null;
    }

    private static final class BossTrack extends AbstractTickableSoundInstance {
        private final ClientLevel level;
        private final ShenronBossEntity boss;
        private final UUID bossId;
        private final int group;
        private final long startedAt;
        private int age;
        private int fadeOutTicks = -1;
        private float retireVolume;
        private float abyssalGain=1,abyssalRecoveryStart=1;
        private int abyssalRecovery=16;
        private boolean wasAbyssal;

        private BossTrack(ClientLevel level, ShenronBossEntity boss, UUID bossId, int group, long startedAt) {
            super(soundFor(group), SoundSource.RECORDS, RandomSource.create());
            this.level = level;
            this.boss = boss;
            this.bossId = bossId;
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
            var snapshot = boss == null ? ShenronMusicPacket.clientSnapshot(level) : null;
            if (mc.level != level || mc.player == null
                    || (boss == null ? snapshot == null
                    : !mc.player.isAlive() || mc.player.isSpectator() || boss.level() != level
                            || boss.isRemoved() || !boss.isAlive())) {
                this.stop();
                return;
            }
            Cue cue = boss == null ? snapshot.packet().cue() : Cue.of(boss);
            if (mc.isPaused() && (cue == Cue.ABYSSAL || wasAbyssal || abyssalRecovery < 16)) return;
            if (fadeOutTicks >= 0) {
                if (fadeOutTicks == 30) retireVolume = this.volume;
                this.volume = retireVolume * fadeOutTicks-- / 30.0F;
                if (fadeOutTicks <= 0) this.stop();
                return;
            }
            // The level tick hands a different UUID off to a new track.
            if (boss == null && !bossId.equals(snapshot.packet().bossId())) return;
            int phase = boss == null ? snapshot.packet().phase() : boss.getCombatPhase();
            float t = boss == null ? snapshot.ticks(level.getGameTime()) : cue.ticks(boss);
            this.volume = .85F * Math.min(1.0F, ++age / 40.0F);
            if(phase!=3){abyssalGain=1;wasAbyssal=false;abyssalRecovery=16;}
            if(cue == Cue.ABYSSAL){
                abyssalGain=com.bich.shenron.combat.AbyssalAwakeningRules.music(t);
                wasAbyssal=true;abyssalRecovery=0;
            }else if(wasAbyssal){
                wasAbyssal=false;abyssalRecoveryStart=abyssalGain;abyssalRecovery=0;
            }
            if(cue != Cue.ABYSSAL && abyssalRecovery<16)
                abyssalGain=abyssalRecoveryStart+(1-abyssalRecoveryStart)*(float)com.bich.shenron.combat.AbyssalAwakeningRules.h(++abyssalRecovery/16D);
            this.volume*=abyssalGain;
            if (cue != Cue.ABYSSAL)
                this.volume *= com.bich.shenron.client.renderer.ShenronCinematicVfx.musicGain(bossId);
            if(cue == Cue.INVOCATION){
                float mix=group==1?(t<INVOCATION_HANDOFF?1-.85F*(float)com.bich.shenron.combat.LindverInvocationRules.smooth((t-60)/40):.15F+.85F*(float)com.bich.shenron.combat.LindverInvocationRules.smooth((t-INVOCATION_HANDOFF)/20))
                        :(float)com.bich.shenron.combat.LindverInvocationRules.smooth((t-INVOCATION_HANDOFF)/20);
                this.volume*=mix;
            }
            if (cue == Cue.REBIRTH) {
                float duck = 1.0F - .78F * com.bich.shenron.combat.ShenronPhase5Rules.between(t, 0, 60);
                if (t < REBIRTH_HANDOFF) duck *= 1.0F - com.bich.shenron.combat.ShenronPhase5Rules.between(t, 300, REBIRTH_HANDOFF);
                else duck = .3F + .7F * com.bich.shenron.combat.ShenronPhase5Rules.between(t, REBIRTH_HANDOFF, 400);
                this.volume *= duck;
            }
            if (phase == 5 && cue == Cue.DEATH_CHARGE) {
                this.volume *= 1 - com.bich.shenron.combat.ShenronPhase5Rules.between(t, 20, 110);
                return;
            }
            if (cue == Cue.LAST_COVENANT) {
                this.volume *= 1 - ShenronDeathCinematic.smooth(t, 0, ShenronDeathCinematic.BATTLE_FADE);
                if (t >= ShenronDeathCinematic.BATTLE_FADE) this.stop();
                return;
            }
            if (phase == 5 && cue == Cue.DEATH_ASCENT) {
                this.volume *= .32F * com.bich.shenron.combat.ShenronPhase5Rules.between(t, 45, 120)
                        * (1-com.bich.shenron.combat.ShenronPhase5Rules.between(t, 260, DEATH_FADE_END));
                if (t >= DEATH_FADE_END) this.stop();
                return;
            }
            if (cue == Cue.DEATH_ASCENT) {
                double progress = Math.min(1.0D, Math.max(0.0D,
                        t / (double) DEATH_FADE_END));
                this.volume = 0.85F * (float) (0.5D + 0.5D * Math.cos(Math.PI * progress));
                if (t >= DEATH_FADE_END) this.stop();
                return;
            }
            if (cue == Cue.DEATH_CHARGE || cue == Cue.DEATH_LANDING) return;
            if (boss != null && !canHear(mc, boss)) this.stop();
        }
    }
}

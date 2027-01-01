package com.bich.shenron.reborn.client;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.event.ShenronBossMusicHandler;
import com.bich.shenron.client.renderer.abyssal.BossMusicInstance;
import com.bich.shenron.reborn.BEDConfig;
import com.bich.shenron.reborn.BetterEnderDragon;
import com.bich.shenron.reborn.effects.BossMusicPlan;
import com.bich.shenron.registry.ModSounds;
import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.fracture.GuardianAppearance;
import com.bich.shenron.world.fracture.FracturePacket;
import com.bich.shenron.world.fracture.ReincarnatedSounds;
import com.bich.shenron.world.fracture.abyssal.WRSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.warden.Warden;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.SelectMusicEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

import java.util.ArrayList;

import static com.bich.shenron.reborn.effects.BossMusicPlan.*;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class BossMusic {
    private static final ArrayList<LivingEntity> TRACKED = new ArrayList<>();
    private static LivingEntity owner;
    private static BossMusicPlan stage;
    private static BossMusicInstance music;
    private static long nextCue;
    private static boolean dragonNearby;

    private BossMusic() {}

    @SubscribeEvent public static void joined(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide()) return;
        var e = event.getEntity();
        if ((e instanceof WitherBoss || e instanceof Warden || e instanceof EnderDragon) && !TRACKED.contains(e))
            TRACKED.add((LivingEntity) e);
    }

    @SubscribeEvent public static void left(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide()) return;
        var e = event.getEntity();
        if (e instanceof WitherBoss || e instanceof Warden || e instanceof EnderDragon) TRACKED.remove(e);
        if (e == owner) leaveBoss();
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (!event.getLevel().isClientSide()) return;
        TRACKED.removeIf(e -> e.level() == event.getLevel());
        if (owner != null && owner.level() == event.getLevel()) leaveBoss();
        dragonNearby = false;
    }

    private static void leaveBoss() { reset(); }

    static void disconnect() {
        TRACKED.clear();
        dragonNearby = false;
        reset();
    }

    static void reset() {
        if (music != null) Minecraft.getInstance().getSoundManager().stop(music);
        music = null;
        owner = null;
        stage = null;
        nextCue = 0;
    }

    public static void onSelectMusic(SelectMusicEvent event) {
        if (owner != null || ShenronBossMusicHandler.occupiesMusicChannel()) event.setMusic(null);
    }

    public static boolean isGuardianMusic(SoundInstance sound) {
        return sound instanceof BossMusicInstance;
    }

    static boolean dragonNearby() { return dragonNearby; }

    // EndDragonFight has one active guardian. Reuse entity tracking even when music is muted.
    static EnderDragon awakenedDragon(Minecraft mc) {
        for (int i = 0; i < TRACKED.size(); i++) {
            if (TRACKED.get(i) instanceof EnderDragon dragon && dragon.level() == mc.level && !dragon.isRemoved()
                    && GuardianAppearance.started(dragon) >= 0) return dragon;
        }
        return null;
    }

    public static Warden nearbyWarden(Minecraft mc) {
        Warden best = null;
        double distance = Double.MAX_VALUE;
        var area = new net.minecraft.world.phys.AABB(mc.player.blockPosition()).inflate(48);
        for (int i = 0; i < TRACKED.size(); i++) {
            if (TRACKED.get(i) instanceof Warden w && w.level() == mc.level && w.isAlive()
                    && GuardianAppearance.started(w) >= 0 && GuardianAppearance.combat(w).phase() > 0
                    && area.intersects(w.getBoundingBox()) && w.distanceToSqr(mc.player) < distance) {
                best = w;
                distance = w.distanceToSqr(mc.player);
            }
        }
        return best;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onClientTick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) { reset(); dragonNearby = false; return; }
        if (mc.isPaused()) return;
        long now = mc.level.getGameTime();
        LivingEntity chosen = null;
        BossMusicPlan want = null;
        int priority = -1;
        double distance = Double.MAX_VALUE;
        dragonNearby = false;
        var receipts=FracturePacket.clientEffects(mc.level);
        for (int i = 0; i < TRACKED.size(); i++) {
            var boss = TRACKED.get(i);
            if (boss.level() != mc.level || boss.isRemoved()) continue;
            long start = GuardianAppearance.started(boss);
            if (start < 0) {
                for (var active:receipts) {
                    var effect=active.effect();
                    var source=effect.source();
                    if (effect.kind()==FracturePacket.Kind.AWAKENING && source!=null
                            && source.id()==boss.getId() && source.uuid().equals(boss.getUUID())) {
                        start=effect.started();
                        break;
                    }
                }
                if (start<0) continue;
            }
            double range = boss.distanceToSqr(mc.player);
            BossMusicPlan candidate;
            int rank;
            if (boss instanceof EnderDragon dragon) {
                if (!mc.player.getBoundingBox().inflate(256).intersects(dragon.getBoundingBox())) continue;
                // Visual effects still follow the original spawn timeline.
                if (BetterEnderDragon.visible(dragon) && now >= GuardianAppearance.awakeningEnd(dragon))
                    dragonNearby = true;
                if (!BEDConfig.on(BEDConfig.BOSS_MUSIC)) continue;
                candidate = DRAGON;
                rank = 4;
            } else if (boss instanceof WitherBoss wither) {
                if (range > 128 * 128) continue;
                candidate = WITHER;
                rank = wither.isPowered() ? 5 : 4;
            } else {
                if (!CovenantClientConfig.ABYSSAL_MUSIC.get() || range >= (boss == owner ? 4096 : 2304)) continue;
                candidate = ABYSSAL;
                rank = 3;
            }
            if (!BossMusicPlan.active(start, now, boss.isAlive())) continue;
            if (boss == owner) range *= .75;
            if (rank > priority || rank == priority && range < distance) {
                chosen = boss;
                want = candidate;
                priority = rank;
                distance = range;
            }
        }
        if (ShenronBossMusicHandler.occupiesMusicChannel() || !mc.player.isAlive() || mc.player.isSpectator()
                || mc.options.getSoundSourceVolume(SoundSource.RECORDS) <= 0
                || mc.options.getSoundSourceVolume(SoundSource.MASTER) <= 0) {
            reset();
            return;
        }
        if (chosen == null) {
            if (stage == ABYSSAL && music != null && !music.isStopped() && owner.level() == mc.level
                    && mc.getSoundManager().isActive(music)) music.fadeOut(true);
            else reset();
            return;
        }
        if (want != stage || chosen != owner) {
            reset();
            owner = chosen;
            stage = want;
        }
        if (music != null) music.fadeOut(false);
        if (now < nextCue) return;
        var sounds = mc.getSoundManager();
        if (music != null && !music.isStopped() && sounds.isActive(music)) return;
        var sound = switch (stage) {
            case ABYSSAL -> WRSounds.BOSS_MUSIC.get();
            case WITHER -> ReincarnatedSounds.get(stage.key);
            case DRAGON -> ModSounds.DRAGON_THEME.get();
        };
        music = new BossMusicInstance(owner, sound, stage, 0);
        mc.getMusicManager().stopPlaying();
        sounds.play(music);
        nextCue = now + 40; // Allow the Vorbis stream to open before retrying.
    }
}

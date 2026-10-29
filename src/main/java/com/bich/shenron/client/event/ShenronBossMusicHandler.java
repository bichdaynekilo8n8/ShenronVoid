package com.bich.shenron.client.event;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.registry.ModSounds;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.Comparator;

@EventBusSubscriber(
        modid = ShenronMod.MODID,
        value = Dist.CLIENT
)
public final class ShenronBossMusicHandler {

    // Phạm vi phát nhạc: 48 block
    private static final double MUSIC_RANGE = 48.0D;

    // Bản nhạc đang phát
    private static BossTrack currentTrack;

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {

        Minecraft mc = Minecraft.getInstance();

        // Không phát nếu chưa vào thế giới
        // hoặc người chơi đã chết
        if (mc.level == null
                || mc.player == null
                || !mc.player.isAlive()
                || mc.player.isSpectator()) {

            stopTrack();
            return;
        }

        // Tìm boss chính đang chiến đấu gần nhất
        ShenronBossEntity boss =
                mc.level.getEntitiesOfClass(
                                ShenronBossEntity.class,

                                mc.player.getBoundingBox()
                                        .inflate(MUSIC_RANGE),

                                entity -> entity.isAlive()
                                        && !entity.isShadowClone()
                                        && entity.isBossMusicActive()
                                        && entity.distanceToSqr(mc.player)
                                        <= MUSIC_RANGE * MUSIC_RANGE

                        ).stream()
                        .min(Comparator.comparingDouble(
                                entity -> entity.distanceToSqr(mc.player)
                        ))
                        .orElse(null);

        // Không tìm thấy boss đang chiến đấu
        if (boss == null) {

            stopTrack();
            return;
        }

        // Chỉ phát nhạc một lần, tránh âm thanh chồng nhau
        if (currentTrack == null
                || currentTrack.boss != boss) {

            stopTrack();

            currentTrack = new BossTrack(boss);

            mc.getSoundManager().play(currentTrack);
        }

        // Dừng nhạc nền Minecraft mặc định
        if (mc.level.getGameTime() % 100L == 0L) {

            mc.getMusicManager().stopPlaying();
        }
    }

    // Dừng bản nhạc hiện tại
    private static void stopTrack() {

        if (currentTrack != null) {

            Minecraft.getInstance()
                    .getSoundManager()
                    .stop(currentTrack);

            currentTrack = null;
        }
    }

    // Class quản lý nhạc của một boss
    private static final class BossTrack
            extends AbstractTickableSoundInstance {

        private final ShenronBossEntity boss;

        private BossTrack(ShenronBossEntity boss) {

            super(
                    ModSounds.SHENRON_BOSS_MUSIC.get(),
                    SoundSource.MUSIC,
                    RandomSource.create()
            );

            this.boss = boss;

            // Tự động lặp nhạc
            this.looping = true;

            // Nhạc không giảm âm lượng theo khoảng cách
            this.attenuation = Attenuation.NONE;
            this.relative = true;

            // Âm lượng
            this.volume = 0.85F;

            // Tốc độ phát
            this.pitch = 1.0F;
        }

        @Override
        public void tick() {

            Minecraft mc = Minecraft.getInstance();

            // Dừng nhạc khi boss chết,
            // hết chiến đấu hoặc người chơi đi quá xa
            if (mc.player == null
                    || !mc.player.isAlive()
                    || boss.isRemoved()
                    || !boss.isAlive()
                    || !boss.isBossMusicActive()
                    || boss.distanceToSqr(mc.player)
                    > MUSIC_RANGE * MUSIC_RANGE) {

                this.stop();
            }
        }
    }

    private ShenronBossMusicHandler() {
    }
}
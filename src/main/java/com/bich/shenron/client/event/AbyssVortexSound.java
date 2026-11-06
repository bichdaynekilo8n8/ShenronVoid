package com.bich.shenron.client.event;

import com.bich.shenron.entity.ShenronAbyssVortexEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/** One positional wind loop per tracked storm; no sound packet spam or global weather change. */
@EventBusSubscriber(modid = "shenronvoid", value = Dist.CLIENT)
public final class AbyssVortexSound extends AbstractTickableSoundInstance {
    private final ShenronAbyssVortexEntity storm;
    private AbyssVortexSound(ShenronAbyssVortexEntity storm) {
        super(SoundEvents.BREEZE_IDLE_AIR, SoundSource.HOSTILE, RandomSource.create());
        this.storm = storm; looping = true; delay = 0; volume = .02F; pitch = .6F;
        x=storm.getX(); y=storm.getY()+4; z=storm.getZ();
    }
    @Override public boolean canStartSilent() { return true; }
    @Override public void tick() {
        if (storm.isRemoved() || storm.level() != Minecraft.getInstance().level
                || (storm.end() > 0 && storm.level().getGameTime() >= storm.end())) { stop(); return; }
        x=storm.getX(); y=storm.getY()+4; z=storm.getZ();
        volume = .9F * (float)storm.visibility(0);
        pitch = .6F + .035F * (float)Math.sin(storm.age(0) * .035D);
    }
    @SubscribeEvent public static void join(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide && event.getEntity() instanceof ShenronAbyssVortexEntity storm)
            Minecraft.getInstance().execute(() -> {
                if (!storm.isRemoved()) Minecraft.getInstance().getSoundManager().play(new AbyssVortexSound(storm));
            });
    }
}

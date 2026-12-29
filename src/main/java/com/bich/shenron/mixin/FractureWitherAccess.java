package com.bich.shenron.mixin;

import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(WitherBoss.class)
public interface FractureWitherAccess {
    @Accessor("bossEvent")
    ServerBossEvent shenron$guardianBossBar();

    @Accessor("yRotOHeads")
    float[] shenron$oldHeadYaw();

    @Accessor("xRotOHeads")
    float[] shenron$oldHeadPitch();
}

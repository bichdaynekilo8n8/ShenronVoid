package com.bich.shenron.mixin;
import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
@Mixin(ThreadedLevelLightEngine.class)
public interface CelestialLightAccess {
    @Invoker("updateChunkStatus") void shenron$clearChunkLight(ChunkPos pos);
}

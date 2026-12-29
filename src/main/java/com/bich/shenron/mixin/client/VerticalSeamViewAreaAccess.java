package com.bich.shenron.mixin.client;

import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher.RenderSection;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ViewArea.class)
public interface VerticalSeamViewAreaAccess {
    @Invoker("getRenderSectionAt")
    RenderSection shenron$getSection(BlockPos pos);
}

package com.bich.shenron.reborn.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.function.BiConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;

public final class Mesh {
    private Mesh() {}
    public static void submit(MultiBufferSource buffers, PoseStack stack, RenderType type,
                              BiConsumer<PoseStack.Pose, VertexConsumer> geometry) {
        geometry.accept(stack.last(), buffers.getBuffer(type));
    }
}

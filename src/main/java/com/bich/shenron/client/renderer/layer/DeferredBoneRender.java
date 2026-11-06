package com.bich.shenron.client.renderer.layer;

import com.mojang.blaze3d.vertex.PoseStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Defers auxiliary bone geometry until GeckoLib has finished the parent mesh.
 * Changing RenderType inside renderForBone can close the parent's BufferBuilder
 * while GeckoLib is still writing vertices to its original VertexConsumer.
 */
public final class DeferredBoneRender {
    private record Draw(PoseStack pose, Consumer<PoseStack> action) { }

    private final List<Draw> pending = new ArrayList<>();
    private boolean flushing;

    public void beginFrame() {
        pending.clear();
        flushing = false;
    }

    public void enqueue(PoseStack current, Consumer<PoseStack> action) {
        if (flushing) return;
        // Do not retain the mutable pose stack owned by GeckoLib's bone walk.
        PoseStack snapshot = new PoseStack();
        snapshot.last().pose().set(current.last().pose());
        snapshot.last().normal().set(current.last().normal());
        pending.add(new Draw(snapshot, action));
    }

    public void flush() {
        if (pending.isEmpty()) return;
        List<Draw> draws = List.copyOf(pending);
        pending.clear();
        flushing = true;
        try {
            for (Draw draw : draws) draw.action().accept(draw.pose());
        } finally {
            pending.clear();
            flushing = false;
        }
    }

    public void discard() {
        pending.clear();
        flushing = false;
    }
}

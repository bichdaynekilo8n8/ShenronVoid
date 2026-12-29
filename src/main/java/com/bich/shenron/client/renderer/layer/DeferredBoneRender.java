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
    private record Draw(PoseStack pose, Consumer<PoseStack> action, boolean castsShadow) { }

    private final List<Draw> pending = new ArrayList<>();
    private boolean flushing;

    public void beginFrame() {
        pending.clear();
        flushing = false;
    }

    public void enqueue(PoseStack current, Consumer<PoseStack> action) {
        enqueue(current, action, false);
    }

    void weapon(PoseStack current, Consumer<PoseStack> action) {
        enqueue(current, action, true);
    }

    private void enqueue(PoseStack current, Consumer<PoseStack> action, boolean castsShadow) {
        if (flushing) return;
        // Do not retain the mutable pose stack owned by GeckoLib's bone walk.
        PoseStack snapshot = new PoseStack();
        snapshot.last().pose().set(current.last().pose());
        snapshot.last().normal().set(current.last().normal());
        pending.add(new Draw(snapshot, action, castsShadow));
    }

    public void flush() {
        if (pending.isEmpty()) return;
        boolean shadow = com.bich.shenron.client.renderer.ShaderPackState.shadowPass();
        flushing = true;
        try {
            for (int i = 0; i < pending.size(); i++) {
                Draw draw = pending.get(i);
                if (!shadow || draw.castsShadow()) draw.action().accept(draw.pose());
            }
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

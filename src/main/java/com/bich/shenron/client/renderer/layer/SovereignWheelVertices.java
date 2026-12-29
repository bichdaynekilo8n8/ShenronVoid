package com.bich.shenron.client.renderer.layer;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Reusable NEW_ENTITY quad writer. The consumer belongs to the current render pass only. */
final class SovereignWheelVertices implements SovereignWheelMesh.Sink {
    private VertexConsumer out;
    private Matrix4f pose;
    private int corner;

    void submit(VertexConsumer target, Matrix4f matrix, SovereignWheelMesh.Motion motion,
                double distanceSquared, int setting, Vector3f camera) {
        out = target;
        pose = matrix;
        corner = 0;
        try {
            SovereignWheelMesh.draw(this, motion, motion.cinematic, distanceSquared, setting,
                    camera.x, camera.y, camera.z);
        } finally {
            out = null;
            pose = null;
        }
    }

    @Override public void vertex(float x, float y, float z, int argb) {
        // Even on solid white, distinct UVs matter for packs that derive a tangent per quad.
        int i = corner++ & 3;
        float u = i == 1 || i == 2 ? .75F : .25F;
        float v = i >= 2 ? .75F : .25F;
        out.addVertex(pose,x,y,z).setColor(argb).setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT).setNormal(0,1,0);
    }
}

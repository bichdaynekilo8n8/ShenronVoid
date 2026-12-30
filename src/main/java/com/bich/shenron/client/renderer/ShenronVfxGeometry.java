package com.bich.shenron.client.renderer;

import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;

/** Depth-tested material and packed vertex attributes for existing models. */
public final class ShenronVfxGeometry {
    private ShenronVfxGeometry() { }

    public static final RenderType SILVER = CinematicRenderPipeline.mesh("shenron_silver",
            CinematicRenderPipeline.WHITE, VertexFormat.Mode.TRIANGLES, true, false);

    public static void surface(VertexConsumer vertex) {
        vertex.setUv(.5F, .5F).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT).setNormal(0, 1, 0);
    }

    public static int color(double alpha,int rgb){return (Math.clamp((int)Math.round(alpha*255),0,255)<<24)|rgb;}
}

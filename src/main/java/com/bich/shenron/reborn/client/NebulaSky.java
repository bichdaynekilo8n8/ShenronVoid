package com.bich.shenron.reborn.client;

import com.bich.shenron.client.renderer.ShaderPackState;
import com.bich.shenron.reborn.BEDConfig;
import com.bich.shenron.reborn.BetterEnderDragon;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;

public final class NebulaSky {
    private static ShaderInstance shader;
    private NebulaSky() {}

    public static void register(RegisterShadersEvent e) {
        shader = null;
        try {
            e.registerShader(new ShaderInstance(e.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath("betterenderdragon", "end_nebula"),
                    DefaultVertexFormat.POSITION), instance -> shader = instance);
        } catch (java.io.IOException | RuntimeException failure) {
            BetterEnderDragon.LOGGER.warn("Reborn nebula shader unavailable", failure);
        }
    }
    public static boolean render(PoseStack pose) {
        if (shader == null || !EpicBossBar.fighting() || !BEDConfig.on(BEDConfig.NEBULA_SKY)
                || ModList.get().isLoaded("betterend") || ShaderPackState.shadowPass()) return false;
        var previous = RenderSystem.getShader();
        RenderSystem.setShader(() -> shader);
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        try {
            BufferBuilder mesh = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
            for (int face = 0; face < 6; face++) {
                pose.pushPose();
                if (face < 4) pose.mulPose(Axis.XP.rotationDegrees(90 * face));
                else pose.mulPose(Axis.ZP.rotationDegrees(face == 4 ? 90 : -90));
                var mat = pose.last().pose();
                mesh.addVertex(mat, -100, -100, -100);
                mesh.addVertex(mat, -100, -100, 100);
                mesh.addVertex(mat, 100, -100, 100);
                mesh.addVertex(mat, 100, -100, -100);
                pose.popPose();
            }
            BufferUploader.drawWithShader(mesh.buildOrThrow());
            return true;
        } finally {
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            RenderSystem.setShader(() -> previous);
        }
    }
}

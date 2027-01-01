package com.bich.shenron.client.renderer.layer;

import com.bich.shenron.combat.ShenronPhase5Rules;
import com.bich.shenron.entity.LindverEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import com.bich.shenron.client.renderer.CinematicMaterials;
import com.bich.shenron.client.renderer.ShaderPackState;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

/** UV-bound luminous fissures remain attached to Lindver's animated body and folded wings. */
public final class LindverEmissiveLayer extends GeoRenderLayer<LindverEntity> {
    private static final ResourceLocation TEXTURE=ResourceLocation.fromNamespaceAndPath(
            "shenronvoid","textures/entity/lindver_soul_fissures.png");
    public LindverEmissiveLayer(GeoRenderer<LindverEntity> renderer) { super(renderer); }
    @Override
    public void render(PoseStack stack,LindverEntity body,BakedGeoModel model,RenderType base,
                       MultiBufferSource buffers,VertexConsumer buffer,float partial,int light,int overlay) {
        if (body.isInvisible() || ShaderPackState.shadowPass()) return;
        float amount;
        int tint;
        var aura = body.powerAura();
        if (body.isPhaseFourFarewell()) {
            float t = Math.min(60, body.getFarewellTicks() + partial);
            amount = ShenronPhase5Rules.between(t, 10, 30) * ShenronPhase5Rules.farewellOpacity(t);
            tint = 0xdfeaff;
        } else if (body.isAlive() && aura != null) {
            double time = com.bich.shenron.temporal.TemporalEntityTime.time(body) + partial;
            double age = time - aura.start();
            double envelope = Math.min(Math.clamp(age / 4, 0, 1), Math.clamp((aura.end() - time + 8) / 8, 0, 1));
            amount = (float) (envelope * (.52 + .25 * Math.sin(age * .64)));
            tint = 0xe1efff;
        } else if (body.hasRageVisual() && body.isAlive()) {
            amount = (float) (.58 + .25 * Math.sin((body.tickCount + partial) * .8));
            tint = 0xf4d6db;
        } else return;
        if (amount <= 0) return;
        if (CinematicMaterials.reduced()) amount = Math.min(.42F, amount);
        RenderType type = CinematicMaterials.glow(TEXTURE);
        int color = (int) Math.round(225 * amount * CinematicMaterials.emission()) << 24 | tint;
        getRenderer().reRender(model,stack,buffers,body,type,buffers.getBuffer(type),
                partial,CinematicMaterials.emissiveLight(),overlay,color);
    }
}

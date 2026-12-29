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
public final class LindverFarewellLayer extends GeoRenderLayer<LindverEntity> {
    private static final ResourceLocation TEXTURE=ResourceLocation.fromNamespaceAndPath(
            "shenronvoid","textures/entity/lindver_soul_fissures.png");
    public LindverFarewellLayer(GeoRenderer<LindverEntity> renderer) { super(renderer); }
    @Override
    public void render(PoseStack stack,LindverEntity body,BakedGeoModel model,RenderType base,
                       MultiBufferSource buffers,VertexConsumer buffer,float partial,int light,int overlay) {
        if (!body.isPhaseFourFarewell() || body.isInvisible() || ShaderPackState.shadowPass()) return;
        float t=Math.min(60,body.getFarewellTicks()+partial);
        float amount=ShenronPhase5Rules.between(t,10,30)*ShenronPhase5Rules.farewellOpacity(t);
        if(amount<=0)return;
        RenderType type=CinematicMaterials.glow(TEXTURE);
        int color=(Math.round(225*amount)<<24)|0xE6CFFF;
        getRenderer().reRender(model,stack,buffers,body,type,buffers.getBuffer(type),
                partial,CinematicMaterials.emissiveLight(),overlay,color);
    }
}

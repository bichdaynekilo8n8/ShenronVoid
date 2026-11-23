package com.bich.shenron.client.renderer.layer;

import com.bich.shenron.client.renderer.ShenronScytheRenderer;
import com.bich.shenron.combat.ShenronScythe;
import com.bich.shenron.entity.ShenronBossEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

/** Defers the independent Gecko weapon until the boss's vertex buffer is finished. */
public final class ShenronScytheLayer extends GeoRenderLayer<ShenronBossEntity> {
    private final DeferredBoneRender deferred;
    private final ShenronScytheRenderer weapon=new ShenronScytheRenderer();
    public ShenronScytheLayer(GeoRenderer<ShenronBossEntity> renderer,DeferredBoneRender deferred){super(renderer);this.deferred=deferred;}
    public void begin(ShenronBossEntity boss,float partial,PoseStack stack,MultiBufferSource buffers){
        if(ShenronScythe.active(boss))deferred.enqueue(stack,p->weapon.draw(boss,partial,p,buffers));
    }
}

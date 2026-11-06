package com.bich.shenron.client.renderer.layer;

import com.bich.shenron.entity.ShenronGiantShadowEntity;
import software.bernie.geckolib.renderer.GeoRenderer;

public final class ShenronGiantShadowSwordLayer extends ShenronSwordHeldLayer<ShenronGiantShadowEntity> {
    public ShenronGiantShadowSwordLayer(GeoRenderer<ShenronGiantShadowEntity> renderer, DeferredBoneRender deferred) {
        super(renderer, deferred);
    }
    @Override protected Frame frame(ShenronGiantShadowEntity entity,float partial) {
        return new Frame(entity.elapsed(partial),Math.min(1F, entity.opacity(partial) * 2F));
    }
}

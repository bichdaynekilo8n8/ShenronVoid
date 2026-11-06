package com.bich.shenron.client.renderer.layer;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.ShenronGiantSwordEntity;
import software.bernie.geckolib.renderer.GeoRenderer;

public final class ShenronHeldSwordLayer extends ShenronSwordHeldLayer<ShenronBossEntity> {
    public ShenronHeldSwordLayer(GeoRenderer<ShenronBossEntity> renderer, DeferredBoneRender deferred) {
        super(renderer, deferred);
    }
    @Override protected Frame frame(ShenronBossEntity owner,float partial) {
        if(!owner.isAlive()||owner.isDeathCinematic())return null;
        var sword=ShenronGiantSwordEntity.findFor(owner);
        return sword==null?null:new Frame(sword.poseTime(partial),sword.opacity(partial));
    }
}

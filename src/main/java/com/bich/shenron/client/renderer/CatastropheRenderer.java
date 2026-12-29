package com.bich.shenron.client.renderer;

import com.bich.shenron.world.fracture.FracturePacket.Effect;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;

final class CatastropheRenderer {
    private CatastropheRenderer() {}

    static void draw(PoseStack pose, ClientLevel level, Effect effect, Vec3 eye,
                     double age, double gain, boolean detail) {
        var state = PhenomenonPresentation.state(effect);
        if (state == null || gain < .003) return;
        if (CosmicWorld.handles(effect.kind())) CosmicWorld.draw(pose, level, effect, state, eye, age, gain, detail);
        else OverworldPhenomenaRenderer.draw(pose, level, effect, state, eye, age, gain, detail);
    }
}
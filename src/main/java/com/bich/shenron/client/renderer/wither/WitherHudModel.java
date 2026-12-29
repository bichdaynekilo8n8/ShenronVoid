package com.bich.shenron.client.renderer.wither;

import com.bich.shenron.client.model.GuardianRig;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import static com.bich.shenron.client.renderer.wither.WitherHudState.*;

/** A separate bake keeps portrait transforms out of the world renderer. */
final class WitherHudModel {
    static WitherHudModel instance;
    final GuardianRig<WitherBoss> base, shell;
    private final ModelPart all, body, heads, wings, left, right, tail, star;
    final ModelPart[] skull;

    WitherHudModel(GuardianRig.Loaded<WitherBoss> rig) {
        base = rig.base();
        shell = rig.armor();
        all = base.root().getChild("everything");
        body = all.getChild("body");
        heads = body.getChild("heads");
        skull = new ModelPart[]{heads.getChild("mHead"), heads.getChild("lHead"), heads.getChild("rHead")};
        wings = body.getChild("wings");
        left = wings.getChild("leftWing");
        right = wings.getChild("rightWing");
        tail = body.getChild("tail");
        star = body.getChild("netherStar");
    }

    void pose(WitherHudState s) {
        base.reset();
        float assembly = 1 - smooth((s.spawn - .84f) / .16f);
        base.sample("constant", s.constant, 1);
        base.sample("spawning", base.duration("spawning") * s.spawn, assembly);
        if (s.stunned) base.sample("stunned", s.elapsed, 1);
        else base.sample("idle",s.constant,1-assembly);
        if (s.charge >= 0) base.sample("charge",s.charge,1);
        if (s.barrage >= 0) base.sample("barrage",s.barrage,1);
        if (s.dying) base.sample("death",s.death,1);

        // Stabilize the portrait during the original 720-degree roll. Keep the phase of the
        // roll, but limit projected travel so the skulls stay between the two name plates.
        all.zRot = all.zRot * .46f + Mth.DEG_TO_RAD * s.lean * .17f;
        body.xRot = body.xRot * .35f + s.forward * .002f - s.open * .12f;
        body.zRot = sin(body.zRot) * .21f;
        body.z *= .42f;
        heads.xRot = -.92f * body.xRot + heads.xRot * .32f - .14f * s.open;
        heads.z = -3;
        tail.y = 11;
        tail.yScale = .4f;
        wings.visible = true;
        wings.xRot = -body.xRot + wings.xRot * .28f;
        wings.zRot -= body.zRot * .9f;
        wings.z = 5;
        wings.y = -5;
        wings.xScale = (1.58f + .32f * s.open) * (.45f + .55f * smooth(s.spawn * 1.65f));
        wings.yScale = .72f;
        for (int j = 0; j < 2; j++) {
            ModelPart wing = j == 0 ? left : right;
            wing.xRot *= .25f;
            wing.yRot *= .59f - .38f * s.open;
            wing.zRot = wing.zRot * .22f + (j == 0 ? -1 : 1) * (.045f + .09f * s.open);
        }
        for (int i = 0; i < 3; i++) {
            ModelPart head = skull[i];
            float free = s.targets[i] <= 0 && !s.aiming && !s.dying ? 1 : 0;
            float follow = s.dying || s.stunned ? 0 : 1 - assembly;
            float bob = sin(s.constant * (.093f + i * .008f) + i * 2.4f);
            float kick = s.recoil[i] * (s.dangerous[i] ? 1.4f : 1);
            float form = smooth((s.spawn - i * .105f) / .36f);
            head.xRot = head.xRot * (s.spawning ? .65f : 1) + follow * s.pitch[i] * Mth.DEG_TO_RAD
                    + free * bob * .046f - kick * .23f;
            head.yRot += follow * s.yaw[i] * Mth.DEG_TO_RAD + free * .10f * sin(s.constant * .071f + i * 2.2f);
            head.zRot += free * .04f * bob;
            head.y += (i == 0 ? 0 : i == 1 ? 1 : -1) + .46f * bob + 4 * (1 - form);
            head.z += 2.4f * kick - (i == 0 ? 2 : 0);
            head.x *= 1.015f + .17f * s.cracks;
            float size = (i == 0 ? 1.32f : 1.09f) * (.08f + .92f * form);
            head.xScale = head.yScale = head.zScale = size;
        }
        star.z = -13;
        // Counter the rib cage tilt enough to keep the item above the status plate.
        star.y = -.9f - body.xRot * 9;
        shell.copyPose(base);
    }

    void toHeads(PoseStack p) {
        base.transformBone(p, heads);
    }
}

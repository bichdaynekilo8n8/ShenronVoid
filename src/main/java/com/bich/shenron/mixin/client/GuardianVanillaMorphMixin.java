package com.bich.shenron.mixin.client;

import com.bich.shenron.client.renderer.GuardianModels;
import com.bich.shenron.client.renderer.GuardianMorphMaterials;
import com.bich.shenron.world.fracture.GuardianAwakening;
import com.bich.shenron.world.fracture.FractureTimeline;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.WardenModel;
import net.minecraft.client.model.WitherBossModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.layers.WitherArmorLayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LivingEntityRenderer.class)
abstract class GuardianVanillaMorphMixin {
    @WrapOperation(method = "render", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;getRenderType(Lnet/minecraft/world/entity/LivingEntity;ZZZ)Lnet/minecraft/client/renderer/RenderType;"))
    private RenderType shenron$dissolve(LivingEntityRenderer<?, ?> renderer, LivingEntity boss, boolean visible,
            boolean translucent, boolean outline, Operation<RenderType> vanilla, @Local(argsOnly = true, ordinal = 1) float partial) {
        if ((renderer.getModel() instanceof WardenModel || renderer.getModel() instanceof WitherBossModel)
                && GuardianModels.dissolving(boss, partial)) {
            var profile = GuardianModels.profile(boss);
            double age = GuardianModels.age(boss, partial);
            if (profile.original(age) <= 0) return null;
            var base = profile == GuardianAwakening.SCULK ? GuardianMorphMaterials.OLD_WARDEN : GuardianMorphMaterials.OLD_WITHER;
            return RenderType.entityCutoutNoCull(GuardianMorphMaterials.outgoing(base, profile, age));
        }
        return vanilla.call(renderer, boss, visible, translucent, outline);
    }

    @WrapOperation(method = "render", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/model/EntityModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"))
    private void shenron$bodyMorph(EntityModel<?> model, PoseStack pose, VertexConsumer buffer, int light,
            int overlay, int color, Operation<Void> draw, @Local(argsOnly = true) LivingEntity boss,
            @Local(argsOnly = true, ordinal = 1) float partial, @Local(argsOnly = true) MultiBufferSource buffers) {
        if (boss instanceof net.minecraft.world.entity.boss.wither.WitherBoss && boss.deathTime > 0
                && model instanceof com.bich.shenron.client.model.GuardianRig<?>) {
            draw.call(model, pose, buffer, light, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, color);
            return;
        }
        if (!(model instanceof WardenModel || model instanceof WitherBossModel) || !GuardianModels.dissolving(boss, partial)) {
            draw.call(model, pose, buffer, light, overlay, color);
            return;
        }
        double age = GuardianModels.age(boss, partial);
        var profile = GuardianModels.profile(boss);
        var texture = profile == GuardianAwakening.SCULK ? GuardianMorphMaterials.OLD_WARDEN : GuardianMorphMaterials.OLD_WITHER;
        var edge = GuardianMorphMaterials.originalEdge(texture, profile, age);
        Runnable pass = () -> {
            draw.call(model, pose, buffer, light, overlay, color);
            if (edge != null) draw.call(model, pose, buffers.getBuffer(RenderType.entityTranslucentEmissive(edge, false)),
                    LightTexture.FULL_BRIGHT, overlay, 0xffffffff);
        };
        if (model instanceof WitherBossModel<?> wither) {
            float spread = GuardianModels.brace(profile, age);
            var left = wither.root().getChild("left_head");
            var right = wither.root().getChild("right_head");
            var middle = wither.root().getChild("center_head");
            var l = left.storePose();
            var r = right.storePose();
            var m = middle.storePose();
            try {
                GuardianModels.braceWitherHead(left, 1, age, 1);
                GuardianModels.braceWitherHead(right, -1, age, 1);
                middle.y -= 2.5F * spread;
                middle.xRot += .22F * spread;
                if (GuardianModels.tracksMorph(boss, partial)) {
                    var root = wither.root();
                    GuardianModels.morphPart(boss, partial, 0, pose, 0, .22F, 0, root, root.getChild("ribcage"));
                    GuardianModels.morphPart(boss, partial, 1, pose, 0, -.11F, -.21F, root, middle);
                    GuardianModels.morphPart(boss, partial, 2, pose, 0, -.08F, -.17F, root, left);
                    GuardianModels.morphPart(boss, partial, 3, pose, 0, -.08F, -.17F, root, right);
                    GuardianModels.morphPart(boss, partial, 4, pose, 0, .29F, 0, root, root.getChild("tail"));
                }
                pass.run();
            } finally {
                left.loadPose(l);
                right.loadPose(r);
                middle.loadPose(m);
            }
        } else if (model instanceof WardenModel<?> warden) {
            GuardianModels.poseVanillaWarden(warden, age, () -> {
                if (GuardianModels.tracksMorph(boss, partial)) {
                    var root = warden.root();
                    var pelvis = root.getChild("bone");
                    var chest = pelvis.getChild("body");
                    GuardianModels.morphPart(boss, partial, 0, pose, 0, -.35F, -.29F, root, pelvis, chest);
                    GuardianModels.morphPart(boss, partial, 1, pose, 0, -.48F, -.26F, root, pelvis, chest, chest.getChild("head"));
                    GuardianModels.morphPart(boss, partial, 2, pose, 0, 1.35F, -.06F, root, pelvis, chest, chest.getChild("left_arm"));
                    GuardianModels.morphPart(boss, partial, 3, pose, 0, 1.35F, -.06F, root, pelvis, chest, chest.getChild("right_arm"));
                    GuardianModels.morphPart(boss, partial, 4, pose, 0, .58F, 0, root, pelvis, pelvis.getChild("left_leg"));
                    GuardianModels.morphPart(boss, partial, 5, pose, 0, .58F, 0, root, pelvis, pelvis.getChild("right_leg"));
                }
                pass.run();
            });
        }
    }

    @WrapOperation(method = "render", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/renderer/entity/layers/RenderLayer;render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/Entity;FFFFFF)V"))
    private void shenron$witherArmor(RenderLayer<?, ?> layer, PoseStack pose, MultiBufferSource buffers, int light,
            net.minecraft.world.entity.Entity entity, float swing, float amount, float partial, float age, float yaw,
            float pitch, Operation<Void> draw) {
        if (layer instanceof WitherArmorLayer && entity instanceof LivingEntity boss && GuardianModels.dissolving(boss, partial)
                && GuardianModels.age(boss, partial) >= GuardianAwakening.SOUL.transform) return;
        draw.call(layer, pose, buffers, light, entity, swing, amount, partial, age, yaw, pitch);
    }

}

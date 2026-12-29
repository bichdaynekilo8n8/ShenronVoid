package com.bich.shenron.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.projectile.WitherSkull;

final class BetterWitherSkullModel<T extends WitherSkull> extends EntityModel<T> {
   public final ModelPart root;
   public final ModelPart everything;
   public final ModelPart head;

   public BetterWitherSkullModel(ModelPart root) {
      this.root = root;
      this.everything = root.getChild("everything");
      this.head = this.everything.getChild("head");
   }

   public static LayerDefinition createBodyLayer() {
      MeshDefinition meshdefinition = new MeshDefinition();
      PartDefinition partdefinition = meshdefinition.getRoot();
      PartDefinition partdefinition1 = partdefinition.addOrReplaceChild("everything", CubeListBuilder.create(), PartPose.offset(0.0F, 21.0F, 0.0F));
      PartDefinition partdefinition2 = partdefinition1.addOrReplaceChild(
         "head",
         CubeListBuilder.create().texOffs(100, 114).addBox(-3.0F, -3.0F, -3.0F, 6.0F, 6.0F, 8.0F, new CubeDeformation(0.0F)),
         PartPose.offset(0.0F, 0.0F, 0.0F)
      );
      return LayerDefinition.create(meshdefinition, 128, 128);
   }

   public static LayerDefinition createBodyLayerDangerous() {
      MeshDefinition meshdefinition = new MeshDefinition();
      PartDefinition partdefinition = meshdefinition.getRoot();
      PartDefinition partdefinition1 = partdefinition.addOrReplaceChild("everything", CubeListBuilder.create(), PartPose.offset(0.0F, 20.5F, 0.0F));
      PartDefinition partdefinition2 = partdefinition1.addOrReplaceChild(
         "head",
         CubeListBuilder.create().texOffs(80, 0).addBox(-5.0F, -5.0F, -5.0F, 10.0F, 10.0F, 14.0F, new CubeDeformation(0.0F)),
         PartPose.offset(0.0F, 0.0F, 0.0F)
      );
      return LayerDefinition.create(meshdefinition, 128, 128);
   }

   public void setupAnim(WitherSkull entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
      float f = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
      float f1 = Mth.rotLerp(f, entity.yRotO, entity.getYRot());
      float f2 = Mth.lerp(f, entity.xRotO, entity.getXRot());
      this.everything.yRot = (float)Math.toRadians(f1);
      this.everything.xRot = (float)Math.toRadians(f2);
      this.head.zRot = (float)Math.toRadians(entity.tickCount * 9);
   }

   public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, int color) {
      this.everything.render(poseStack, vertexConsumer, packedLight, packedOverlay, color);
   }
}

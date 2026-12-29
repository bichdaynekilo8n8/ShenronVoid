package com.bich.shenron.client.renderer.abyssal;

import com.bich.shenron.world.fracture.abyssal.*;

import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;

public class SculkSpikeModel extends HierarchicalModel<SculkSpike> {
   private final ModelPart root;
   private final ModelPart cluster;

   public SculkSpikeModel(ModelPart root) {
      this.root = root;
      this.cluster = root.getChild("cluster");
   }

   public static LayerDefinition createBodyLayer() {
      MeshDefinition mesh = new MeshDefinition();
      PartDefinition root = mesh.getRoot();
      PartDefinition cluster = root.addOrReplaceChild("cluster", CubeListBuilder.create(), PartPose.offset(0.0F, 24.0F, 0.0F));
      cluster.addOrReplaceChild(
         "spike_main",
         CubeListBuilder.create().texOffs(0, 0).addBox(-2.0F, -18.0F, -2.0F, 4.0F, 18.0F, 4.0F),
         PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, (float)Math.toRadians(2.0))
      );
      cluster.addOrReplaceChild(
         "spike_two",
         CubeListBuilder.create().texOffs(16, 0).addBox(-1.5F, -12.0F, -1.5F, 3.0F, 12.0F, 3.0F),
         PartPose.offsetAndRotation(3.0F, 0.0F, 1.0F, 0.0F, 0.6F, (float)Math.toRadians(14.0))
      );
      cluster.addOrReplaceChild(
         "spike_three",
         CubeListBuilder.create().texOffs(16, 0).addBox(-1.5F, -10.0F, -1.5F, 3.0F, 10.0F, 3.0F),
         PartPose.offsetAndRotation(-3.0F, 0.0F, -1.0F, 0.0F, 1.1F, (float)Math.toRadians(-12.0))
      );
      cluster.addOrReplaceChild(
         "spike_four",
         CubeListBuilder.create().texOffs(0, 22).addBox(-1.0F, -8.0F, -1.0F, 2.0F, 8.0F, 2.0F),
         PartPose.offsetAndRotation(0.5F, 0.0F, 3.0F, (float)Math.toRadians(-14.0), 0.3F, 0.0F)
      );
      return LayerDefinition.create(mesh, 32, 32);
   }

   public ModelPart root() {
      return this.root;
   }

   public void setupAnim(SculkSpike entity, float raiseProgress, float p1, float p2, float yaw, float pitch) {
      this.cluster.y = 24.0F + (1.0F - raiseProgress) * 19.0F;
   }
}

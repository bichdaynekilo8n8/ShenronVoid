package com.bich.shenron.odm;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoArmorRenderer;

public class ODMGearRenderer extends GeoArmorRenderer<ODMGearItem> {
   private static final String LEFT_TANK = "LeftSegment";
   private static final String RIGHT_TANK = "RightSegment";
   private static final float WALK_LEG_INFLUENCE = 0.1F;
   private static final float BLEND_RATE = 8.0F;
   private final Map<GeoBone, float[]> legPivots = new WeakHashMap<>();
   private final Map<Integer, Blend> blends = new HashMap<>();

   public ODMGearRenderer() {
      super(new ODMGearModel());
   }

   @Override
   protected void applyBoneVisibilityBySlot(EquipmentSlot currentSlot) {
      this.setAllVisible(true);
   }

   @Override
   public void preRender(
      PoseStack poseStack,
      ODMGearItem animatable,
      BakedGeoModel model,
      @Nullable MultiBufferSource bufferSource,
      @Nullable VertexConsumer buffer,
      boolean isReRender,
      float partialTick,
      int packedLight,
      int packedOverlay,
      int colour
   ) {
      super.preRender(poseStack, animatable, model, bufferSource, buffer, isReRender, partialTick, packedLight, packedOverlay, colour);
      Entity wearer = this.currentEntity;
      if (!isReRender || wearer == null || this.body == null
            || (model.getBone(LEFT_TANK).isEmpty() && model.getBone(RIGHT_TANK).isEmpty())) {
         return;
      }

      boolean onLegs = wearer.isPassenger() || ODMAnimationHandler.isOdmAnimating(wearer.getUUID());
      float legWeight = WALK_LEG_INFLUENCE + (1.0F - WALK_LEG_INFLUENCE) * this.blendToward(wearer.getId(), onLegs);
      this.blendTankLeg(this.leftLeg, legWeight);
      this.blendTankLeg(this.rightLeg, legWeight);
   }

   private float blendToward(int entityId, boolean onLegs) {
      long now = System.nanoTime();
      Blend blend = this.blends.get(entityId);
      if (blend == null) {
         blend = new Blend();
         blend.toLegs = onLegs ? 1.0F : 0.0F;
         blend.lastNanos = now;
         this.blends.put(entityId, blend);
         if (this.blends.size() > 256) {
            this.blends.clear();
         }

         return blend.toLegs;
      } else {
         float dt = Math.min(0.25F, (float)(now - blend.lastNanos) / 1.0E9F);
         blend.lastNanos = now;
         float step = 1.0F - (float)Math.exp(-BLEND_RATE * dt);
         blend.toLegs = blend.toLegs + ((onLegs ? 1.0F : 0.0F) - blend.toLegs) * step;
         return blend.toLegs;
      }
   }

   private void blendTankLeg(GeoBone leg, float legWeight) {
      if (leg != null) {
         float[] own = this.legPivots.computeIfAbsent(leg, b -> new float[]{b.getPivotX(), b.getPivotY(), b.getPivotZ()});
         leg.updatePivot(own[0], own[1], own[2]);
         GeoBone body = this.body;
         Matrix3f rot = new Matrix3f().rotateZ(body.getRotZ()).rotateY(body.getRotY()).rotateX(body.getRotX());
         Vector3f d = new Vector3f(body.getPivotX() - own[0], body.getPivotY() - own[1], body.getPivotZ() - own[2]);
         Vector3f rd = rot.transform(new Vector3f(d));
         Vector3f t = new Vector3f(-body.getPosX(), body.getPosY(), body.getPosZ()).add(d).sub(rd);
         float torsoPosX = -t.x;
         float torsoPosY = t.y;
         float torsoPosZ = t.z;
         leg.updateRotation(
            Mth.lerp(legWeight, body.getRotX(), leg.getRotX()),
            Mth.lerp(legWeight, body.getRotY(), leg.getRotY()),
            Mth.lerp(legWeight, body.getRotZ(), leg.getRotZ())
         );
         leg.updatePosition(
            Mth.lerp(legWeight, torsoPosX, leg.getPosX()),
            Mth.lerp(legWeight, torsoPosY, leg.getPosY()),
            Mth.lerp(legWeight, torsoPosZ, leg.getPosZ())
         );
      }
   }

   private static final class Blend {
      float toLegs;
      long lastNanos;
   }
}

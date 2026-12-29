package com.bich.shenron.client.renderer.abyssal;

import com.bich.shenron.world.fracture.abyssal.*;
import com.bich.shenron.client.renderer.CinematicRenderPipeline;
import com.bich.shenron.client.renderer.CinematicMaterials;
import com.bich.shenron.client.renderer.SkillMeshes;
import com.bich.shenron.client.renderer.BossCombatVfx;
import com.bich.shenron.client.renderer.SharedVfx;
import com.bich.shenron.world.fracture.AbyssalTerrain;
import net.minecraft.world.phys.Vec3;

import static com.bich.shenron.client.renderer.SkillMeshes.Asset.*;
import static com.bich.shenron.client.renderer.SkillMeshes.Priority.*;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider.Context;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.util.Color;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

public class FxRenderer<T extends FxEntity> extends GeoEntityRenderer<T> {
   private final boolean energy;
   private record Trace(net.minecraft.world.phys.Vec3 point, float size, int tick) {}
   private final java.util.Map<T, java.util.ArrayDeque<Trace>> trails = new java.util.WeakHashMap<>();
   private float opacity = 1;

   @Override
   public void render(T fx, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
      boolean shadow = com.bich.shenron.client.renderer.ShaderPackState.shadowPass();
      if (energy && shadow) return;
      boolean main = CinematicRenderPipeline.mainView();
      if (!(fx instanceof LeapMarker marker) || marker.gaps() == 0)
         super.render(fx,yaw,partialTick,pose,buffers,light);
      if (!main || shadow) return;
      double distance = fx.distanceToSqr(entityRenderDispatcher.camera.getPosition());
      surface(fx,partialTick,pose,buffers);
      if (!(fx instanceof SonicWave || fx instanceof SoulOrb) || distance > 48*48) return;
      int limit = switch (com.bich.shenron.world.altar.CovenantClientConfig.GUARDIAN_QUALITY.get()) {
         case LOW -> 0;
         case MEDIUM -> 2;
         default -> 4;
      };
      if (limit == 0) return;
      var trail = trails.computeIfAbsent(fx, key -> new java.util.ArrayDeque<>(4));
      int life = fx instanceof SonicWave ? 8 : 7;
      while (!trail.isEmpty() && fx.tickCount - trail.getFirst().tick >= life) trail.removeFirst();
      if (trail.isEmpty() || fx.tickCount - trail.getLast().tick >= 2) {
         if (trail.size() >= limit) trail.removeFirst();
         trail.addLast(new Trace(fx.position(), fx.getScaleXZ(), fx.tickCount));
      }
      for (var trace : trail) {
         if (trace.tick == fx.tickCount) continue;
         var offset = trace.point.subtract(fx.getPosition(partialTick));
         if (offset.lengthSqr() < .04) continue;
         float ratio = trace.size / Math.max(.01F, fx.getScaleXZ());
         pose.pushPose();
         try {
            pose.translate(offset.x, offset.y, offset.z);
            pose.scale(ratio, ratio, ratio);
            opacity = .55F * (1 - (fx.tickCount + partialTick - trace.tick) / life);
            super.render(fx, yaw, partialTick, pose, buffers, light);
         } finally {
            opacity = 1;
            pose.popPose();
         }
      }
   }


   private record Edge(int slot, Vec3 at) {}
   private record Ring(int gaps, long tick, java.util.List<Edge> markers) {}
   private final java.util.Map<LeapMarker,Ring> rings = new java.util.WeakHashMap<>();

   private void surface(T fx,float partial,PoseStack pose, MultiBufferSource buffers) {
      double age = fx.tickCount+partial;
      var at = fx.getPosition(partial);
      double opacity = fx.getAlpha(partial);
      if (fx instanceof LeapMarker marker && marker.gaps() != 0) {
         long now = fx.level().getGameTime();
         var ring = rings.get(marker);
         if (ring == null || ring.gaps != marker.gaps() || now-ring.tick > 12) {
            var markers = new java.util.ArrayList<Edge>(10);
            for (int i=0; i<16; i++) {
               if ((marker.gaps() & (1 << i)) != 0) continue;
               double angle = Math.TAU*i/16;
               Vec3 target = at.add(Math.cos(angle)*6,0,Math.sin(angle)*6);
               var floor = AbyssalTerrain.surface(marker,at,target);
               if (floor != null) markers.add(new Edge(i,floor.add(0,.037,0)));
            }
            ring = new Ring(marker.gaps(),now,markers);
            rings.put(marker,ring);
         }
         if (age < 38) for (var edge : ring.markers) {
            SkillMeshes.ground(WARDEN_SCULK,new SkillMeshes.Key(fx.getUUID(),0,edge.slot),edge.at,
                  .99,.99,.63*opacity,age,CUE);
         }
         return;
      }
      if (fx instanceof LeapMarker || fx instanceof SculkMound || fx instanceof SculkHand || fx instanceof Shockwave) {
         double extent = fx instanceof SculkMound ? 1.48 : fx instanceof SculkHand ? 1.43 : fx.getScaleXZ();
         SkillMeshes.ground(WARDEN_SCULK,fx.getUUID(),at.add(0,.04,0),extent,extent,
               opacity*(fx instanceof LeapMarker ? .54 : .43),age,CUE);
         if (fx instanceof Shockwave) BossCombatVfx.pressure(pose, buffers, BossCombatVfx.eye(fx, partial),
               new Vec3(0, .07, 0), SharedVfx.Profile.ABYSSAL, age, 1, extent, .68 * opacity, fx.getId());
      }
      if (fx instanceof SonicWave wave) {
         var dir = Vec3.directionFromRotation(wave.getFxPitch(),wave.getYRot());
         // The tracked entity carries the same ray as collision. Its shell stays in world space after the cast.
         if (wave.bladeShape()) {
            SkillMeshes.model(WARDEN_CLAW,fx.getUUID(),at,dir,1.65,.49,1.22,.61*opacity,age,CUE);
         } else {
            pose.pushPose();
            try {
               pose.mulPose(new org.joml.Quaternionf().rotationTo(0, 1, 0, (float) dir.x, (float) dir.y, (float) dir.z));
               BossCombatVfx.pressure(pose, buffers, BossCombatVfx.eye(fx, partial), Vec3.ZERO, SharedVfx.Profile.ABYSSAL,
                     age, 1, .69 * fx.getScaleXZ(), .68 * opacity, fx.getId());
            } finally { pose.popPose(); }
         }
      } else if (fx instanceof SoulOrb) {
         BossCombatVfx.orb(pose, buffers, BossCombatVfx.eye(fx, partial), Vec3.ZERO,
               SharedVfx.Profile.ABYSSAL, age, .47, .79 * opacity, fx.getId());
      }
   }

   public FxRenderer(Context context, String name, boolean energy) {
      super(context, new DefaultedEntityGeoModel(ResourceLocation.fromNamespaceAndPath("shenronvoid", name)));
      this.energy = energy;
      this.shadowRadius = 0.0F;
      if (!energy) {
         this.addRenderLayer(new AutoGlowingGeoLayer(this));
      }
   }

   public RenderType getRenderType(T fx, ResourceLocation texture, MultiBufferSource bufferSource, float partialTick) {
      return this.energy ? CinematicMaterials.glow(texture) : super.getRenderType(fx, texture, bufferSource, partialTick);
   }

   public Color getRenderColor(T fx, float partialTick, int packedLight) {
      if (!energy) return super.getRenderColor(fx, partialTick, packedLight);
      float gain = com.bich.shenron.client.renderer.ShaderPackState.active() ? .76F : 1;
      return Color.ofRGBA(.60F*gain,.97F*gain,.92F*gain,opacity*fx.getAlpha(partialTick));
   }

   @Override
   public void preRender(
      PoseStack poseStack,
      T fx,
      BakedGeoModel model,
      MultiBufferSource bufferSource,
      VertexConsumer buffer,
      boolean isReRender,
      float partialTick,
      int packedLight,
      int packedOverlay,
      int renderColor
   ) {
      if (!isReRender) {
         poseStack.mulPose(Axis.YP.rotationDegrees(-fx.getYRot()));
         float pitch = fx.getFxPitch();
         if (pitch != 0.0F) {
            poseStack.mulPose(Axis.XP.rotationDegrees(-pitch));
         }

         float xz = fx.getScaleXZ();
         poseStack.scale(xz, fx.getScaleY(), xz);
      }

      super.preRender(poseStack, fx, model, bufferSource, buffer, isReRender, partialTick, packedLight, packedOverlay, renderColor);
   }

   protected int getBlockLightLevel(T fx, BlockPos pos) {
      return 15;
   }
}

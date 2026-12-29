package com.bich.shenron.reborn.client;

import com.bich.shenron.reborn.BEDConfig;
import com.bich.shenron.reborn.network.ChainBreakPayload;
import com.bich.shenron.reborn.world.IslandChains;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack.Pose;
import java.util.HashMap;
import com.bich.shenron.reborn.client.render.Mesh;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.jetbrains.annotations.Nullable;

public final class CrystalChains {
   private static final RenderType TYPE = RenderType.entityCutoutNoCull(ResourceLocation.withDefaultNamespace("textures/block/chain.png"));
   private static final Map<Long, CrystalChains.Anchor> ANCHORS = new HashMap<>();
   private static final int RECHECK = 20;

   static void reset() { ANCHORS.clear(); }
   private CrystalChains() {
   }

   private static boolean enabled(Level level) {
      return level.dimension() == Level.END && EpicBossBar.fighting() && BEDConfig.on(BEDConfig.ISLAND_CHAINS);
   }

   public static boolean chained(EndCrystal crystal) {
      return enabled(crystal.level()) && IslandChains.isTowerCrystal(crystal.level(), crystal);
   }

   private static Chain extract(EndCrystal crystal, float partialTicks) {
      Level level = crystal.level();
      if (chained(crystal)) {
         BlockPos anchor = anchor(level, crystal.getX(), crystal.getY(), crystal.getZ());
         if (anchor != null) {
            Vec3 origin = crystal.getPosition(partialTicks);
            float[] points = IslandChains.curve(origin.add(0.0, 1.0, 0.0), IslandChains.landing(anchor));
            int pieces = points.length / 3 - 1;
            int[] lights = new int[pieces];
            MutableBlockPos pos = new MutableBlockPos();

            for (int i = 0; i < pieces; i++) {
               pos.set((points[i * 3] + points[i * 3 + 3]) * 0.5, (points[i * 3 + 1] + points[i * 3 + 4]) * 0.5, (points[i * 3 + 2] + points[i * 3 + 5]) * 0.5);
               lights[i] = LightTexture.pack(level.getBrightness(LightLayer.BLOCK, pos), level.getBrightness(LightLayer.SKY, pos));
            }

            for (int i = 0; i < points.length; i += 3) {
               points[i] -= (float)origin.x;
               points[i + 1] = points[i + 1] - (float)origin.y;
               points[i + 2] = points[i + 2] - (float)origin.z;
            }

            return new Chain(points, lights);
         }
      }
      return null;
   }

   private static @Nullable BlockPos anchor(Level level, double x, double y, double z) {
      long key = BlockPos.asLong((int)Math.floor(x), 0, (int)Math.floor(z));
      long now = level.getGameTime();
      CrystalChains.Anchor known = ANCHORS.get(key);
      if (known == null || now - known.checkedAt() >= 20L || now < known.checkedAt()) {
         known = new CrystalChains.Anchor(IslandChains.findAnchor(level, x, z, (int)Math.floor(y), Math.max(level.getMinBuildHeight(), (int)y - 120)), now);
         ANCHORS.put(key, known);
      }

      return known.pos();
   }

   public static void submit(EndCrystal crystal, float partial, PoseStack poseStack, MultiBufferSource collector) {
      CrystalChains.Chain chain = extract(crystal, partial);
      if (chain != null) {
         Mesh.submit(collector, poseStack, TYPE, (pose, buffer) -> {
            float[] p = chain.points();
            Vector3f d = new Vector3f();
            Vector3f side = new Vector3f();
            Vector3f other = new Vector3f();

            for (int i = 0; i < chain.lights().length; i++) {
               float x0 = p[i * 3];
               float y0 = p[i * 3 + 1];
               float z0 = p[i * 3 + 2];
               float x1 = p[i * 3 + 3];
               float y1 = p[i * 3 + 4];
               float z1 = p[i * 3 + 5];
               d.set(x1 - x0, y1 - y0, z1 - z0);
               float len = d.length();
               if (!(len < 1.0E-4F)) {
                  d.div(len);
                  d.cross(0.0F, 1.0F, 0.0F, side);
                  if (side.lengthSquared() < 1.0E-6F) {
                     side.set(1.0F, 0.0F, 0.0F);
                  }

                  side.normalize();
                  d.cross(side, other).normalize();
                  float v = len / 2.0F;
                  int light = chain.lights()[i];
                  quad(buffer, pose, x0, y0, z0, x1, y1, z1, side, other, 0.0F, 0.1875F, v, light);
                  quad(buffer, pose, x0, y0, z0, x1, y1, z1, other, side, 0.1875F, 0.375F, v, light);
               }
            }
         });
      }
   }

   private static void quad(
      VertexConsumer buffer,
      Pose pose,
      float x0,
      float y0,
      float z0,
      float x1,
      float y1,
      float z1,
      Vector3f across,
      Vector3f normal,
      float u0,
      float u1,
      float v,
      int light
   ) {
      float w = 0.1875F;
      float ax = across.x * w;
      float ay = across.y * w;
      float az = across.z * w;
      vertex(buffer, pose, x0 - ax, y0 - ay, z0 - az, u0, 0.0F, light, normal);
      vertex(buffer, pose, x0 + ax, y0 + ay, z0 + az, u1, 0.0F, light, normal);
      vertex(buffer, pose, x1 + ax, y1 + ay, z1 + az, u1, v, light, normal);
      vertex(buffer, pose, x1 - ax, y1 - ay, z1 - az, u0, v, light, normal);
   }

   private static void vertex(VertexConsumer buffer, Pose pose, float x, float y, float z, float u, float v, int light, Vector3f n) {
      buffer.addVertex(pose, x, y, z).setColor(-1).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, n.x, n.y, n.z);
   }

   public static void snap(ChainBreakPayload payload) {
      ClientLevel level = Minecraft.getInstance().level;
      if (level != null && enabled(level)) {
         BlockPos anchor = IslandChains.findAnchor(
            level, payload.x(), payload.z(), (int)Math.floor(payload.y()), Math.max(level.getMinBuildHeight(), (int)payload.y() - 120)
         );
         ANCHORS.clear();
         if (anchor != null) {
            float[] p = IslandChains.curve(new Vec3(payload.x(), payload.y() + 1.0, payload.z()), IslandChains.landing(anchor));
            RandomSource random = level.getRandom();
            BlockParticleOption debris = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.CHAIN.defaultBlockState());
            int points = p.length / 3;

            for (int i = 0; i < points - 1; i++) {
               for (int k = 0; k < 6; k++) {
                  float f = random.nextFloat();
                  double x = p[i * 3] + (p[i * 3 + 3] - p[i * 3]) * f;
                  double y = p[i * 3 + 1] + (p[i * 3 + 4] - p[i * 3 + 1]) * f;
                  double z = p[i * 3 + 2] + (p[i * 3 + 5] - p[i * 3 + 2]) * f;
                  level.addParticle(debris, x, y, z, random.nextGaussian() * 0.15, random.nextDouble() * 0.2, random.nextGaussian() * 0.15);
                  if (k == 0 && random.nextInt(3) == 0) {
                     level.addParticle(ParticleTypes.REVERSE_PORTAL, x, y, z, random.nextGaussian() * 0.05, 0.05, random.nextGaussian() * 0.05);
                  }
               }
            }

            int[] at = new int[]{0, points / 2, points - 1};

            for (int i : at) {
               level.playLocalSound(
                  p[i * 3], p[i * 3 + 1], p[i * 3 + 2], SoundEvents.CHAIN_BREAK, SoundSource.BLOCKS, 3.0F, 0.5F + random.nextFloat() * 0.15F, false
               );
            }
         }
      }
   }

   private record Anchor(@Nullable BlockPos pos, long checkedAt) {
   }

   public record Chain(float[] points, int[] lights) {
   }
}

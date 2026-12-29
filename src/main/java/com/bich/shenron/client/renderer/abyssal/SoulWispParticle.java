package com.bich.shenron.client.renderer.abyssal;

import com.bich.shenron.world.fracture.abyssal.*;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;

public class SoulWispParticle extends TextureSheetParticle {
   private final SpriteSet sprites;
   private final float wanderPhase;

   protected SoulWispParticle(ClientLevel level, double x, double y, double z, double dx, double dy, double dz, SpriteSet sprites) {
      super(level, x, y, z, dx, dy, dz);
      this.sprites = sprites;
      this.wanderPhase = this.random.nextFloat() * 20.0F;
      this.lifetime = 24 + this.random.nextInt(16);
      this.gravity = -0.02F;
      this.friction = 0.94F;
      this.quadSize = .072F + this.random.nextFloat()*.069F;
      float tone = this.random.nextFloat();
      setColor(.35F+.40F*tone,.76F+.22F*tone,.69F+.28F*tone);
      this.hasPhysics = false;
      this.xd = dx + (this.random.nextDouble() - 0.5) * 0.01;
      this.yd = dy;
      this.zd = dz + (this.random.nextDouble() - 0.5) * 0.01;
      this.setSpriteFromAge(sprites);
   }

   public void tick() {
      super.tick();
      this.xd = this.xd + Mth.sin((this.age + this.wanderPhase) * 0.22F) * 8.0E-4;
      this.zd = this.zd + Mth.cos((this.age + this.wanderPhase) * 0.19F) * 8.0E-4;
      this.alpha = Mth.clamp(1.4F - (float)this.age / this.lifetime * 1.4F, 0.0F, 1.0F);
      this.setSpriteFromAge(this.sprites);
   }

   public ParticleRenderType getRenderType() {
      return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
   }

   public int getLightColor(float partialTick) {
      return net.minecraft.client.renderer.LightTexture.pack(13,7);
   }

   public static class Provider implements ParticleProvider<SimpleParticleType> {
      private final SpriteSet sprites;

      public Provider(SpriteSet sprites) {
         this.sprites = sprites;
      }

      public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z, double dx, double dy, double dz) {
         return new SoulWispParticle(level, x, y, z, dx, dy, dz, this.sprites);
      }
   }
}

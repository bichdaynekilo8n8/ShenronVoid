package com.bich.shenron.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;

/** Silver-white orbiting trail, ported from the supplied Cataclysm effect. */
public final class StormParticle extends TextureSheetParticle {
    private final SpriteSet sprites;
    private final double centerX;
    private final double centerY;
    private final double centerZ;
    private final double radius;
    private final double height;
    private final double initialAngle;

    private StormParticle(ClientLevel level, double x, double y, double z,
                          double radius, double height, double angle, SpriteSet sprites) {
        super(level, x, y, z);
        this.sprites = sprites;
        this.centerX = x;
        this.centerY = y;
        this.centerZ = z;
        this.radius = Math.max(0.15D, Math.min(3.0D, Math.abs(radius)));
        this.height = Math.max(0.0D, Math.min(8.0D, height));
        this.initialAngle = angle;
        this.gravity = 0.0F;
        this.friction = 1.0F;
        this.lifetime = 20 + random.nextInt(20);
        this.quadSize = 0.40F + random.nextFloat() * 0.32F;
        this.setColor(0.88F, 0.93F, 1.0F);
        this.setAlpha(0.82F);
        this.setSpriteFromAge(sprites);
        orbit();
        this.xo = this.x;
        this.yo = this.y;
        this.zo = this.z;
    }

    private void orbit() {
        double angle = initialAngle + age * 0.38D;
        this.setPos(centerX + Math.cos(angle) * radius,
                centerY + height + age * 0.015D,
                centerZ + Math.sin(angle) * radius);
    }

    @Override
    public void tick() {
        super.tick();
        if (removed) return;
        orbit();
        setAlpha(0.82F * Math.max(0.0F, 1.0F - age / (float) lifetime));
        setSpriteFromAge(sprites);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    @Override
    public int getLightColor(float partialTick) {
        return 0xF000F0;
    }

    public static final class Factory implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;

        public Factory(SpriteSet sprites) { this.sprites = sprites; }

        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                                       double xSpeed, double ySpeed, double zSpeed) {
            return new StormParticle(level, x, y, z, xSpeed, ySpeed, zSpeed, sprites);
        }
    }
}

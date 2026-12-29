package com.bich.shenron.client.particle;

import com.bich.shenron.particle.ShenronHealOptions;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Emerald three-ring healing aura and finishing shockwave.
 * All motion and rendering are client-only; server HP changes remain authoritative.
 */
public final class ShenronHealParticle extends TextureSheetParticle {
    private static final int RING_LIFETIME = 14;
    private static final int BLOOM_LIFETIME = 10;
    private final int ownerId;
    private final int style;
    private final int delay;
    private final boolean ritualCharge;
    private final SpriteSet sprites;

    private ShenronHealParticle(ClientLevel level, double x, double y, double z,
                                SpriteSet sprites, ShenronHealOptions options) {
        super(level, x, y, z);
        this.ownerId = options.ownerId();
        this.ritualCharge = options.style() == 2;
        this.style = ritualCharge ? 0 : Mth.clamp(options.style(), 0, 1);
        this.delay = Mth.clamp(options.delay(), 0, 8);
        this.sprites = sprites;
        this.lifetime = this.style == 0 ? RING_LIFETIME + this.delay : BLOOM_LIFETIME;
        this.gravity = 0.0F;
        this.hasPhysics = false;
        this.friction = 1.0F;
        this.setSprite(sprites.get(this.style, 1));
    }

    @Override
    public void tick() {
        this.xo = this.x;
        this.yo = this.y;
        this.zo = this.z;
        if (this.age++ >= this.lifetime) {
            this.remove();
            return;
        }
        Entity owner = this.level.getEntity(this.ownerId);
        if (ritualCharge && this.age > 2
                && (!(owner instanceof com.bich.shenron.entity.ShenronBossEntity boss) || !boss.isRestoring())) {
            remove();
            return;
        }
        if (owner != null) {
            if (!owner.isAlive()) {
                this.remove();
                return;
            }
            this.x = owner.getX();
            this.y = owner.getY();
            this.z = owner.getZ();
        }
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partialTick) {
        float duration = this.style == 0 ? RING_LIFETIME : BLOOM_LIFETIME;
        float progress = (this.age + partialTick - this.delay) / duration;
        if (progress < 0.0F || progress >= 1.0F) return;

        Entity owner = this.level.getEntity(this.ownerId);
        float height = owner == null ? 2.1F : owner.getBbHeight();
        float width = owner == null ? 0.9F : owner.getBbWidth();
        Vec3 view = camera.getPosition();
        float px = (float) (Mth.lerp(partialTick, this.xo, this.x) - view.x());
        float py = (float) (Mth.lerp(partialTick, this.yo, this.y) - view.y());
        float pz = (float) (Mth.lerp(partialTick, this.zo, this.z) - view.z());

        if (this.style == 0) {
            // Three rings begin at staggered times and follow a moving Shenron.
            this.setSprite(this.sprites.get(0, 1));
            float rise = 0.14F + height * 0.78F * progress;
            float scale = Mth.clamp(width * 0.84F, 0.72F, 1.30F)
                    * (0.78F + 0.28F * progress);
            float brightness = (float) Math.pow(Math.sin(Math.PI * progress), 0.7D);
            float angle = (this.level.getGameTime() + partialTick) * 0.047F
                    * (this.delay == 4 ? -1.0F : 1.0F);
            float opacity = 0.83F * brightness;
            ring(buffer, px, py + rise, pz, scale, angle, opacity, true);
        } else {
            // A single luminous expansion is created only after health was restored.
            float eased = 1.0F - (1.0F - progress) * (1.0F - progress);
            float scale = Mth.clamp(width * 0.9F, 0.82F, 1.34F)
                    * (0.40F + 1.20F * eased);
            float centerY = py + height * 0.53F;
            this.setSprite(this.sprites.get(0, 1));
            ring(buffer, px, centerY, pz, scale, 0, 0.80F * (1.0F - progress), true);
            this.setSprite(this.sprites.get(1, 1));
            glow(buffer, camera.rotation(), px, centerY, pz,
                    scale * 1.05F, 0.85F * (1.0F - progress));
        }
    }

    private void ring(VertexConsumer buffer, float x, float y, float z,
                      float size, float angle, float opacity, boolean verticalGlow) {
        float co = Mth.cos(angle);
        float si = Mth.sin(angle);
        Vector3f a = spin(x, y, z, -size, 0, -size, co, si);
        Vector3f b = spin(x, y, z, -size, 0, size, co, si);
        Vector3f c = spin(x, y, z, size, 0, size, co, si);
        Vector3f d = spin(x, y, z, size, 0, -size, co, si);
        quad(buffer, a, b, c, d, opacity);
        if (verticalGlow) {
            // Crossed transparent planes preserve the circle's visibility side-on.
            quad(buffer,
                    spin(x, y, z, -size, -size, 0, co, si),
                    spin(x, y, z, -size, size, 0, co, si),
                    spin(x, y, z, size, size, 0, co, si),
                    spin(x, y, z, size, -size, 0, co, si), opacity * 0.25F);
            quad(buffer,
                    spin(x, y, z, 0, -size, -size, co, si),
                    spin(x, y, z, 0, size, -size, co, si),
                    spin(x, y, z, 0, size, size, co, si),
                    spin(x, y, z, 0, -size, size, co, si), opacity * 0.25F);
        }
    }

    private static Vector3f spin(float px, float py, float pz,
                                 float x, float y, float z, float co, float si) {
        return new Vector3f(px + x * co - z * si, py + y, pz + x * si + z * co);
    }

    private void glow(VertexConsumer buffer, Quaternionf rotation,
                      float x, float y, float z, float radius, float opacity) {
        Vector3f a = billboard(rotation, x, y, z, -radius, -radius);
        Vector3f b = billboard(rotation, x, y, z, -radius, radius);
        Vector3f c = billboard(rotation, x, y, z, radius, radius);
        Vector3f d = billboard(rotation, x, y, z, radius, -radius);
        quad(buffer, a, b, c, d, opacity);
    }

    private static Vector3f billboard(Quaternionf rotation, float x, float y, float z,
                                     float localX, float localY) {
        Vector3f point = new Vector3f(localX, localY, 0.0F);
        rotation.transform(point);
        return point.add(x, y, z);
    }

    private void quad(VertexConsumer buffer, Vector3f a, Vector3f b,
                      Vector3f c, Vector3f d, float opacity) {
        vertex(buffer, a, 0, 0, opacity);
        vertex(buffer, b, 0, 1, opacity);
        vertex(buffer, c, 1, 1, opacity);
        vertex(buffer, d, 1, 0, opacity);
        vertex(buffer, d, 1, 0, opacity);
        vertex(buffer, c, 1, 1, opacity);
        vertex(buffer, b, 0, 1, opacity);
        vertex(buffer, a, 0, 0, opacity);
    }

    private void vertex(VertexConsumer buffer, Vector3f position,
                        float u, float v, float opacity) {
        buffer.addVertex(position.x(), position.y(), position.z())
                .setUv(Mth.lerp(u, this.getU0(), this.getU1()),
                        Mth.lerp(v, this.getV0(), this.getV1()))
                .setColor(0.24F, 0.96F, 0.52F, opacity)
                .setLight(0xF000F0);
    }

    @Override
    protected int getLightColor(float partialTick) {
        return 0xF000F0;
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    public static final class Factory implements ParticleProvider<ShenronHealOptions> {
        private final SpriteSet sprites;

        public Factory(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(ShenronHealOptions options, ClientLevel level,
                                       double x, double y, double z,
                                       double sx, double sy, double sz) {
            return new ShenronHealParticle(level, x, y, z, sprites, options);
        }
    }
}

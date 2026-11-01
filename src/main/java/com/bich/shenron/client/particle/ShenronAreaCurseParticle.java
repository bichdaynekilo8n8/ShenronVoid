package com.bich.shenron.client.particle;

import com.bich.shenron.particle.AreaCurseOptions;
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
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Huge, translucent silver ground sigil based on the visual approach of
 * Goety's AoE/GroundCircle particles. This is an original texture/renderer:
 * the real debuffs are applied only once by the server at remainingTicks=16.
 * Its visual circle does NOT replace the AABB used by AREA_CURSE.
 */
public final class ShenronAreaCurseParticle extends TextureSheetParticle {
    private final int ownerId;
    private final int style;
    private final float maxRadius;
    private final SpriteSet sprites;
    private final float initialRotation;

    private ShenronAreaCurseParticle(ClientLevel level, double x, double y, double z,
                                     SpriteSet sprites, AreaCurseOptions options) {
        super(level, x, y, z);
        this.sprites = sprites;
        this.ownerId = options.ownerId();
        this.style = Mth.clamp(options.style(), 0, 1);
        this.maxRadius = Mth.clamp(options.radius(), 1.0F, 30.0F);
        this.initialRotation = random.nextFloat() * (float) (Math.PI * 2.0D);
        this.lifetime = this.style == 0 ? 36 : 14;
        this.gravity = 0.0F;
        this.hasPhysics = false;
        this.friction = 1.0F;
        this.xd = 0.0D;
        this.yd = 0.0D;
        this.zd = 0.0D;
        this.setSprite(this.sprites.get(this.style, 1));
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
        Entity owner = level.getEntity(ownerId);
        if (owner != null && owner.isAlive()) {
            // The sigil follows a flying/moving Shenron, as Goety's AoE does.
            this.setPos(owner.getX(), owner.getY() + 0.07D, owner.getZ());
        }
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partialTick) {
        float time = this.age + partialTick;
        float progress = Mth.clamp(time / this.lifetime, 0.0F, 1.0F);
        if (progress >= 1.0F) return;
        Vec3 view = camera.getPosition();
        float x = (float) (Mth.lerp(partialTick, this.xo, this.x) - view.x());
        float y = (float) (Mth.lerp(partialTick, this.yo, this.y) - view.y());
        float z = (float) (Mth.lerp(partialTick, this.zo, this.z) - view.z());

        if (style == 0) {
            // Reach all 15 blocks by the precise debuff tick, 12 ticks later.
            float opening = Mth.clamp(time / 12.0F, 0.0F, 1.0F);
            float eased = 1.0F - (float) Math.pow(1.0F - opening, 3.0D);
            float radius = maxRadius * Math.max(0.015F, eased);
            float fadeIn = Mth.clamp(time / 3.0F, 0.0F, 1.0F);
            float fadeOut = Mth.clamp((this.lifetime - time) / 12.0F, 0.0F, 1.0F);
            float opacity = 0.70F * fadeIn * fadeOut * (0.94F + 0.06F * Mth.sin(time * 0.32F));
            setSprite(sprites.get(0, 1));
            ring(buffer, x, y + 0.03F, z, radius,
                    initialRotation + time * 0.008F, opacity);
            ring(buffer, x, y + 0.09F, z, radius * 0.985F,
                    -initialRotation - time * 0.012F, opacity * 0.28F);
        } else {
            // A fast silver shockwave expands outward from Shenron on impact.
            float eased = 1.0F - (float) Math.pow(1.0F - progress, 2.0D);
            float radius = maxRadius * (0.055F + 0.945F * eased);
            float opacity = 0.91F * (1.0F - progress) * (1.0F - progress * 0.35F);
            setSprite(sprites.get(1, 1));
            ring(buffer, x, y + 0.12F, z, radius, 0.0F, opacity);
        }
    }

    private void ring(VertexConsumer buffer, float x, float y, float z,
                      float radius, float angle, float opacity) {
        float co = Mth.cos(angle), si = Mth.sin(angle);
        Vector3f a = corner(x, y, z, -radius, -radius, co, si);
        Vector3f b = corner(x, y, z, -radius, radius, co, si);
        Vector3f c = corner(x, y, z, radius, radius, co, si);
        Vector3f d = corner(x, y, z, radius, -radius, co, si);
        quad(buffer, a, b, c, d, opacity);
        // Render the underside as well, so the circle remains visible when
        // the boss is above the camera or the viewer is below its altitude.
        quad(buffer, d, c, b, a, opacity * 0.66F);
    }

    private static Vector3f corner(float x, float y, float z,
                                   float px, float pz, float c, float s) {
        return new Vector3f(x + px*c - pz*s, y, z + px*s + pz*c);
    }

    private void quad(VertexConsumer buffer, Vector3f a, Vector3f b,
                      Vector3f c, Vector3f d, float opacity) {
        vertex(buffer, a, 0.0F, 0.0F, opacity);
        vertex(buffer, b, 0.0F, 1.0F, opacity);
        vertex(buffer, c, 1.0F, 1.0F, opacity);
        vertex(buffer, d, 1.0F, 0.0F, opacity);
    }

    private void vertex(VertexConsumer buffer, Vector3f point, float u, float v, float opacity) {
        buffer.addVertex(point.x(), point.y(), point.z())
                .setUv(Mth.lerp(u, getU0(), getU1()), Mth.lerp(v, getV0(), getV1()))
                .setColor(0.86F, 0.90F, 0.99F, Mth.clamp(opacity, 0.0F, 1.0F))
                .setLight(0xF000F0);
    }

    @Override
    protected int getLightColor(float partialTick) {
        return 0xF000F0;
    }

    @Override
    public AABB getRenderBoundingBox(float partialTicks) {
        // NeoForge 1.21.1 culls particles using this box, not shouldCull().
        // Include the entire ground sigil (up to 30 blocks in radius).
        double x = Mth.lerp(partialTicks, this.xo, this.x);
        double y = Mth.lerp(partialTicks, this.yo, this.y);
        double z = Mth.lerp(partialTicks, this.zo, this.z);
        double radius = this.maxRadius + 1.0D;
        return new AABB(x - radius, y - 0.25D, z - radius,
                x + radius, y + 0.25D, z + radius);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    public static final class Factory implements ParticleProvider<AreaCurseOptions> {
        private final SpriteSet sprites;
        public Factory(SpriteSet sprites) {
            this.sprites = sprites;
        }
        @Override
        public Particle createParticle(AreaCurseOptions options, ClientLevel level,
                                       double x, double y, double z,
                                       double speedX, double speedY, double speedZ) {
            return new ShenronAreaCurseParticle(level, x, y, z, sprites, options);
        }
    }
}

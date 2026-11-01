package com.bich.shenron.client.particle;

import com.bich.shenron.particle.VoidPulseOptions;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Electric-cyan 3D missile and crossed luminous wake for Shenron's VOID_PULSE.
 * The authoritative projectile stays in ShenronPhase1ProjectileSystem: this is visual only.
 */
public final class VoidPulseParticle extends TextureSheetParticle {
    private static final int FACETS = 8;
    private static final float TAU = (float) (Math.PI * 2.0D);
    private final float yaw;
    private final float pitch;
    private final SpriteSet sprites;

    private VoidPulseParticle(ClientLevel level, double x, double y, double z,
                              SpriteSet sprites, VoidPulseOptions options) {
        super(level, x, y, z);
        this.sprites = sprites;
        this.yaw = options.yaw();
        this.pitch = options.pitch();
        this.lifetime = 2;
        this.hasPhysics = false;
        this.gravity = 0.0F;
        this.friction = 1.0F;
        this.alpha = 1.0F;
        this.setSprite(sprites.get(0, 1));

        // Interpolate a short distance between 20 Hz server snapshots.
        float yRad = (float) Math.toRadians(this.yaw);
        float pRad = (float) Math.toRadians(this.pitch);
        this.xd = Mth.sin(yRad) * Mth.cos(pRad) * 1.65D;
        this.yd = -Mth.sin(pRad) * 1.65D;
        this.zd = Mth.cos(yRad) * Mth.cos(pRad) * 1.65D;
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
        this.x += this.xd;
        this.y += this.yd;
        this.z += this.zd;
        this.alpha = 1.0F - 0.25F * this.age / this.lifetime;
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partialTick) {
        Vec3 cameraPosition = camera.getPosition();
        float px = (float) (Mth.lerp(partialTick, this.xo, this.x) - cameraPosition.x());
        float py = (float) (Mth.lerp(partialTick, this.yo, this.y) - cameraPosition.y());
        float pz = (float) (Mth.lerp(partialTick, this.zo, this.z) - cameraPosition.z());
        Quaternionf rotation = new Quaternionf()
                .rotationY((float) Math.toRadians(this.yaw))
                .rotateX((float) Math.toRadians(this.pitch))
                .rotateZ((this.level.getGameTime() + partialTick) * 0.12F);

        // Atlas frame 0: a rotating eight-facet cyan shell with a bright core.
        this.setSprite(this.sprites.get(0, 1));
        renderFacets(buffer, rotation, px, py, pz);
        renderCoreGlow(buffer, rotation, px, py, pz);

        // Atlas frame 1: translucent, tapering X-shaped flight trail.
        this.setSprite(this.sprites.get(1, 1));
        renderTrail(buffer, rotation, px, py, pz);
    }

    private void renderFacets(VertexConsumer buffer, Quaternionf rotation,
                              float px, float py, float pz) {
        Vector3f nose = point(rotation, px, py, pz, 0.0F, 0.0F, 0.48F);
        Vector3f tail = point(rotation, px, py, pz, 0.0F, 0.0F, -0.52F);
        for (int i = 0; i < FACETS; i++) {
            float angle0 = TAU * i / FACETS;
            float angle1 = TAU * (i + 1) / FACETS;
            Vector3f a = point(rotation, px, py, pz,
                    Mth.cos(angle0) * 0.245F, Mth.sin(angle0) * 0.245F, 0.02F);
            Vector3f b = point(rotation, px, py, pz,
                    Mth.cos(angle1) * 0.245F, Mth.sin(angle1) * 0.245F, 0.02F);
            float shade = (i & 1) == 0 ? 0.98F : 0.78F;
            // Degenerate quads are deliberate: the particle sheet uses QUADS.
            quad(buffer, nose, a, b, b,
                    shade * 0.17F, shade * 0.80F, shade,
                    0.96F * this.alpha);
            quad(buffer, a, tail, b, b,
                    shade * 0.10F, shade * 0.50F, shade * 0.80F, 0.85F * this.alpha);
        }
    }

    private void renderCoreGlow(VertexConsumer buffer, Quaternionf rotation,
                                float px, float py, float pz) {
        // Two luminous strips crossing the long axis give an actual 3D silhouette.
        Vector3f a = point(rotation, px, py, pz, -0.19F, 0, -0.34F);
        Vector3f b = point(rotation, px, py, pz, 0.19F, 0, -0.34F);
        Vector3f c = point(rotation, px, py, pz, 0.19F, 0, 0.38F);
        Vector3f d = point(rotation, px, py, pz, -0.19F, 0, 0.38F);
        quad(buffer, a, b, c, d, 0.18F, 0.91F, 1.0F, 0.62F * this.alpha);
        Vector3f e = point(rotation, px, py, pz, 0, -0.19F, -0.34F);
        Vector3f f = point(rotation, px, py, pz, 0, 0.19F, -0.34F);
        Vector3f g = point(rotation, px, py, pz, 0, 0.19F, 0.38F);
        Vector3f h = point(rotation, px, py, pz, 0, -0.19F, 0.38F);
        quad(buffer, e, f, g, h, 0.18F, 0.91F, 1.0F, 0.62F * this.alpha);
    }

    private void renderTrail(VertexConsumer buffer, Quaternionf rotation,
                             float px, float py, float pz) {
        Vector3f a = point(rotation, px, py, pz, -0.012F, 0, -1.45F);
        Vector3f b = point(rotation, px, py, pz, 0.012F, 0, -1.45F);
        Vector3f c = point(rotation, px, py, pz, 0.16F, 0, -0.24F);
        Vector3f d = point(rotation, px, py, pz, -0.16F, 0, -0.24F);
        quad(buffer, a, b, c, d, 0.13F, 0.73F, 1.0F, 0.72F * this.alpha);
        Vector3f e = point(rotation, px, py, pz, 0, -0.012F, -1.45F);
        Vector3f f = point(rotation, px, py, pz, 0, 0.012F, -1.45F);
        Vector3f g = point(rotation, px, py, pz, 0, 0.16F, -0.24F);
        Vector3f h = point(rotation, px, py, pz, 0, -0.16F, -0.24F);
        quad(buffer, e, f, g, h, 0.10F, 0.59F, 0.93F, 0.64F * this.alpha);
    }

    private static Vector3f point(Quaternionf rotation, float px, float py, float pz,
                                   float x, float y, float z) {
        Vector3f point = new Vector3f(x, y, z);
        rotation.transform(point);
        return point.add(px, py, pz);
    }

    private void quad(VertexConsumer buffer, Vector3f a, Vector3f b,
                      Vector3f c, Vector3f d,
                      float red, float green, float blue, float opacity) {
        vertex(buffer, a, 0, 0, red, green, blue, opacity);
        vertex(buffer, b, 0, 1, red, green, blue, opacity);
        vertex(buffer, c, 1, 1, red, green, blue, opacity);
        vertex(buffer, d, 1, 0, red, green, blue, opacity);
        // Double sided: remains visible from behind and during homing turns.
        vertex(buffer, d, 1, 0, red, green, blue, opacity);
        vertex(buffer, c, 1, 1, red, green, blue, opacity);
        vertex(buffer, b, 0, 1, red, green, blue, opacity);
        vertex(buffer, a, 0, 0, red, green, blue, opacity);
    }

    private void vertex(VertexConsumer buffer, Vector3f pos, float u, float v,
                        float red, float green, float blue, float opacity) {
        buffer.addVertex(pos.x(), pos.y(), pos.z())
                .setUv(Mth.lerp(u, this.getU0(), this.getU1()),
                        Mth.lerp(v, this.getV0(), this.getV1()))
                .setColor(red, green, blue, opacity)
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

    public static final class Factory implements ParticleProvider<VoidPulseOptions> {
        private final SpriteSet sprites;

        public Factory(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(VoidPulseOptions options, ClientLevel level,
                                       double x, double y, double z,
                                       double sx, double sy, double sz) {
            return new VoidPulseParticle(level, x, y, z, sprites, options);
        }
    }
}

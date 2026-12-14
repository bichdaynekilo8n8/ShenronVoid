package com.bich.shenron.client.particle;

import com.bich.shenron.client.renderer.PhotonCombatVfx;
import com.bich.shenron.client.renderer.ShaderPackState;
import com.bich.shenron.particle.DarkMeteorOptions;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Three DarkMeteor stages. Skill 26 supplies a server deadline and uses the storm mesh.
 */
public final class ShenronDarkMeteorParticle extends TextureSheetParticle {
    private static final int LAST_SPRITE = 5;
    private static final float TWO_PI = (float) (Math.PI * 2.0D);
    private final SpriteSet sprites;
    private final int stage;
    private final int slot;
    private final float radius;
    private final float twist;
    private final DarkMeteorMesh storm;
    private long impactTick;
    private long sampledAt;
    private int elapsed, playback;
    private Runnable onRemove;

    private ShenronDarkMeteorParticle(ClientLevel level, double x, double y, double z,
                                      SpriteSet sprites, DarkMeteorOptions options) {
        super(level, x, y, z);
        this.sprites = sprites;
        this.stage = Mth.clamp(options.stage(), DarkMeteorOptions.WARNING,
                DarkMeteorOptions.IMPACT);
        this.slot = Mth.clamp(options.slot(), 0, 2);
        this.radius = Mth.clamp(options.radius(), 0.5F, 6.0F);
        updateClock(options);
        long seed = Double.doubleToLongBits(x) ^ Long.rotateLeft(Double.doubleToLongBits(z), 23);
        this.twist = impactTick < 0 ? random.nextFloat() * TWO_PI : (seed & 1023) * TWO_PI / 1024F;
        this.storm = impactTick < 0 ? null : new DarkMeteorMesh(level, x, y, z, radius, stage);
        this.lifetime = Math.max(1, options.duration());
        this.gravity = 0.0F;
        this.friction = 1.0F;
        this.hasPhysics = false;
        this.xd = this.yd = this.zd = 0.0D;
        setSprite(sprites.get(0, LAST_SPRITE));
    }

    private void updateClock(DarkMeteorOptions options) {
        impactTick = options.impactTick();
        sampledAt = level.getGameTime();
        elapsed = options.elapsed();
        playback = options.playback();
    }

    @Override
    public void tick() {
        xo = x;
        yo = y;
        zo = z;
        if (stage != DarkMeteorOptions.IMPACT) {
            if (storm != null ? level.getGameTime() > impactTick + 3 : level.getGameTime() - sampledAt > 60) remove();
        } else if (age++ >= lifetime) remove();
    }

    @Override
    public void remove() {
        super.remove();
        if (onRemove != null) {
            onRemove.run();
            onRemove = null;
        }
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partialTick) {
        if (ShaderPackState.shadowPass()) return;
        float time = age + partialTick;
        if (stage != DarkMeteorOptions.IMPACT) {
            time = storm != null
                    ? Mth.clamp(lifetime - (impactTick - level.getGameTime()) + partialTick, 0, lifetime)
                    : Mth.clamp(elapsed + (level.getGameTime() == sampledAt ? playback * partialTick : playback),
                            0, Math.max(0, lifetime - .01F));
        }
        float t = Mth.clamp(time / lifetime, 0.0F, 1.0F);
        if (t >= 1.0F && (storm == null || stage == DarkMeteorOptions.IMPACT)) return;

        Vec3 view = camera.getPosition();
        float cx = (float) (Mth.lerp(partialTick, xo, x) - view.x());
        float cy = (float) (Mth.lerp(partialTick, yo, y) - view.y());
        float cz = (float) (Mth.lerp(partialTick, zo, z) - view.z());
        float angle = twist + time * 0.065F;
        if (storm != null) {
            TextureAtlasSprite solid = sprites.get(LAST_SPRITE, LAST_SPRITE);
            boolean detailed = cx * cx + cy * cy + cz * cz < 22 * 22
                    && net.minecraft.client.Minecraft.getInstance().options.particles().get().getId() == 0;
            storm.render(buffer, solid, sprites.get(1, LAST_SPRITE), stage, cx, cy, cz, time, t, twist, detailed);
            return;
        }

        if (stage == DarkMeteorOptions.WARNING) {
            warning(buffer, cx, cy, cz, angle, time, t);
        } else if (stage == DarkMeteorOptions.FALLING) {
            falling(buffer, cx, cy, cz, angle, t);
        } else {
            impact(buffer, cx, cy, cz, angle, t);
        }
    }

    private void warning(VertexConsumer buffer, float x, float y, float z,
                         float angle, float time, float t) {
        float entry = Mth.clamp(time / 4.0F, 0.0F, 1.0F);
        float finalWarning = Mth.clamp((time - (lifetime - 9.0F)) / 9.0F,
                0.0F, 1.0F);
        float pulse = 0.91F + 0.09F * Mth.sin(time * (0.27F + slot * 0.04F));
        float alpha = entry * (0.75F + 0.25F * pulse);

        // Both circles end at the exact locked hit point; no beam-sized marker.
        ring(buffer, x, y + 0.12F, z, radius, angle,
                0.92F, 0.43F, 0.16F, alpha * (0.36F + 0.27F * finalWarning));
        ring(buffer, x, y + 0.16F, z, radius * 0.92F,
                -angle * 0.8F, 0.49F, 0.22F, 0.56F,
                alpha * (0.23F + 0.21F * finalWarning));

        // A small inner pulse accelerates as this particular meteor approaches.
        float inner = radius * (0.21F + 0.05F * Mth.sin(time * 0.31F));
        ring(buffer, x, y + 0.20F, z, inner, -angle * 1.6F,
                1.0F, 0.73F, 0.32F, alpha * (0.28F + 0.38F * finalWarning));
        if (finalWarning > 0.0F) {
            bloom(buffer, x, y + 0.46F, z, 0.34F + 0.25F * finalWarning,
                    0.95F, 0.54F, 0.22F, finalWarning * 0.31F);
        }
    }

    private void falling(VertexConsumer buffer, float x, float y, float z,
                         float angle, float t) {
        // Eased descent: slow initial appearance, rapidly accelerating at hit.
        float height = 0.35F + 12.0F * (1.0F - t * t);
        float headY = y + height;
        float fade = Math.min(1.0F, 0.58F + t * 2.0F);
        float tailLength = 3.2F + 2.3F * t;

        // Two crossed, translucent amber strips are much cheaper than 80+
        // particles per tick and always converge on the locked coordinates.
        trail(buffer, x, headY + 0.24F, z, tailLength,
                0.38F, angle, 0.91F, 0.40F, 0.13F, fade * 0.66F);
        trail(buffer, x, headY + 0.24F, z, tailLength * 0.84F,
                0.21F, angle + (float) Math.PI * 0.5F,
                1.0F, 0.72F, 0.30F, fade * 0.75F);

        // Rotating intersecting glow planes make the head look round in 3D.
        float glowScale = 0.77F + 0.08F * Mth.sin(t * TWO_PI * 2.0F);
        bloom(buffer, x, headY, z, glowScale,
                0.66F, 0.29F, 0.12F, fade * 0.58F);
        ring(buffer, x, headY, z, 0.50F, angle * 3.1F,
                0.23F, 0.12F, 0.27F, fade * 0.85F);
        star(buffer, x, headY, z, 0.54F, angle * 2.1F,
                1.0F, 0.68F, 0.23F, fade * 0.95F);
        star(buffer, x, headY, z, 0.37F, -angle * 1.7F,
                0.95F, 0.39F, 0.18F, fade * 0.78F);
    }

    private void impact(VertexConsumer buffer, float x, float y, float z,
                        float angle, float t) {
        float wave = 1.0F - (1.0F - t) * (1.0F - t) * (1.0F - t);
        float fade = (1.0F - t) * (1.0F - 0.35F * t);
        // The entire 2.8-block area flashes at the exact server damage tick.
        ring(buffer, x, y + 0.12F, z, radius, angle * 0.2F,
                0.94F, 0.40F, 0.18F, fade * 0.49F);
        ring(buffer, x, y + 0.17F, z,
                radius * (0.06F + 0.94F * wave), -angle * 0.4F,
                1.0F, 0.76F, 0.33F, fade * 0.84F);
        ring(buffer, x, y + 0.23F, z,
                radius * (0.11F + 0.89F * wave), angle * 0.6F,
                0.47F, 0.24F, 0.59F, fade * 0.46F);
        bloom(buffer, x, y + 0.67F, z, 0.80F + 1.10F * wave,
                0.94F, 0.61F, 0.25F, fade * 0.47F);

        // Eight small fragments arc outward and disappear; no block edits.
        setSprite(sprites.get(4, LAST_SPRITE));
        for (int i = 0; i < 8; i++) {
            float theta = angle * 0.15F + TWO_PI * i / 8.0F;
            float distance = radius * 0.86F * wave;
            float px = x + Mth.cos(theta) * distance;
            float pz = z + Mth.sin(theta) * distance;
            float py = y + 0.28F + 1.25F * Mth.sin(t * (float) Math.PI)
                    + (i % 3) * 0.11F;
            float scale = 0.16F + (i % 3) * 0.055F;
            billboard(buffer, px, py, pz, scale,
                    0.91F, 0.52F, 0.24F, fade * 0.77F);
        }
    }

    private void ring(VertexConsumer buffer, float x, float y, float z,
                      float scale, float angle, float r, float g, float b,
                      float alpha) {
        setSprite(sprites.get(0, LAST_SPRITE));
        float c = Mth.cos(angle), s = Mth.sin(angle);
        plane(buffer, x, y, z, scale,
                c, 0.0F, s, -s, 0.0F, c, r, g, b, alpha);
    }

    private void bloom(VertexConsumer buffer, float x, float y, float z,
                       float scale, float r, float g, float b, float alpha) {
        setSprite(sprites.get(1, LAST_SPRITE));
        billboard(buffer, x, y, z, scale, r, g, b, alpha);
    }

    private void star(VertexConsumer buffer, float x, float y, float z,
                      float scale, float angle, float r, float g, float b,
                      float alpha) {
        setSprite(sprites.get(2, LAST_SPRITE));
        float c = Mth.cos(angle), s = Mth.sin(angle);
        plane(buffer, x, y, z, scale,
                c, 0.0F, s, 0.0F, 1.0F, 0.0F, r, g, b, alpha);
    }

    private void trail(VertexConsumer buffer, float x, float y, float z,
                       float length, float width, float angle,
                       float r, float g, float b, float alpha) {
        setSprite(sprites.get(3, LAST_SPRITE));
        float dx = Mth.cos(angle) * width;
        float dz = Mth.sin(angle) * width;
        texturedQuad(buffer,
                new Vec3(x - dx, y, z - dz),
                new Vec3(x - dx * 0.12F, y + length, z - dz * 0.12F),
                new Vec3(x + dx * 0.12F, y + length, z + dz * 0.12F),
                new Vec3(x + dx, y, z + dz),
                r, g, b, alpha);
    }

    private void billboard(VertexConsumer buffer, float x, float y, float z,
                           float scale, float r, float g, float b, float alpha) {
        // Camera is already the origin in these relative coordinates.
        float facing = (float) Math.atan2(-z, -x);
        plane(buffer, x, y, z, scale,
                -Mth.sin(facing), 0.0F, Mth.cos(facing),
                0.0F, 1.0F, 0.0F, r, g, b, alpha);
    }

    private void plane(VertexConsumer buffer, float x, float y, float z,
                       float scale, float ux, float uy, float uz,
                       float vx, float vy, float vz,
                       float r, float g, float b, float alpha) {
        Vec3 u = new Vec3(ux * scale, uy * scale, uz * scale);
        Vec3 v = new Vec3(vx * scale, vy * scale, vz * scale);
        Vec3 center = new Vec3(x, y, z);
        texturedQuad(buffer,
                center.subtract(u).subtract(v), center.subtract(u).add(v),
                center.add(u).add(v), center.add(u).subtract(v),
                r, g, b, alpha);
    }

    private void texturedQuad(VertexConsumer buffer,
                              Vec3 a, Vec3 b, Vec3 c, Vec3 d,
                              float r, float g, float blue, float alpha) {
        vertex(buffer, a, 0.0F, 0.0F, r, g, blue, alpha);
        vertex(buffer, b, 1.0F, 0.0F, r, g, blue, alpha);
        vertex(buffer, c, 1.0F, 1.0F, r, g, blue, alpha);
        vertex(buffer, d, 0.0F, 1.0F, r, g, blue, alpha);
        vertex(buffer, d, 0.0F, 1.0F, r, g, blue, alpha * 0.74F);
        vertex(buffer, c, 1.0F, 1.0F, r, g, blue, alpha * 0.74F);
        vertex(buffer, b, 1.0F, 0.0F, r, g, blue, alpha * 0.74F);
        vertex(buffer, a, 0.0F, 0.0F, r, g, blue, alpha * 0.74F);
    }

    private void vertex(VertexConsumer buffer, Vec3 pos, float u, float v,
                        float r, float g, float b, float alpha) {
        buffer.addVertex((float) pos.x, (float) pos.y, (float) pos.z)
                .setUv(Mth.lerp(u, getU0(), getU1()), Mth.lerp(v, getV0(), getV1()))
                .setColor(r, g, b, Mth.clamp(alpha, 0.0F, 1.0F))
                .setLight(0xF000F0);
    }

    @Override
    protected int getLightColor(float partialTick) {
        return 0xF000F0;
    }

    @Override
    public AABB getRenderBoundingBox(float partialTick) {
        double cx = Mth.lerp(partialTick, xo, x);
        double cy = Mth.lerp(partialTick, yo, y);
        double cz = Mth.lerp(partialTick, zo, z);
        double range = radius + 1.1D;
        if (storm != null) range = Math.max(range, stage == DarkMeteorOptions.IMPACT ? radius * 1.4 : 3);
        double top = stage == DarkMeteorOptions.FALLING ? 24.0D : storm != null ? radius + 2.0 : 4.0D;
        double bottom = storm == null ? 0.8 : stage == DarkMeteorOptions.IMPACT ? radius * 1.4 : 3.2;
        return new AABB(cx - range, cy - bottom, cz - range,
                cx + range, cy + top, cz + range);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    public static final class Factory implements ParticleProvider<DarkMeteorOptions> {
        private record Stage(int caster, long cast, int slot, boolean storm, int phase) {}
        private final Map<ClientLevel, Map<Stage, WeakReference<ShenronDarkMeteorParticle>>> scheduled = new WeakHashMap<>();
        private final SpriteSet sprites;

        public Factory(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(DarkMeteorOptions options, ClientLevel level,
                                       double x, double y, double z,
                                       double vx, double vy, double vz) {
            if (options.caster() != 0) {
                var particles = scheduled.computeIfAbsent(level, ignored -> new HashMap<>());
                particles.values().removeIf(reference -> {
                    var particle = reference.get();
                    return particle == null || !particle.isAlive();
                });
                Vec3 point = new Vec3(x, y, z);
                boolean storm = options.impactTick() >= 0;
                if (options.stage() >= DarkMeteorOptions.IMPACT) {
                    for (int stage = DarkMeteorOptions.WARNING; stage <= DarkMeteorOptions.FALLING; stage++) {
                        var reference = particles.remove(new Stage(options.caster(), options.cast(), options.slot(), storm, stage));
                        var particle = reference == null ? null : reference.get();
                        if (particle != null) particle.remove();
                    }
                    if (options.stage() == DarkMeteorOptions.CANCEL) return null;
                }
                {
                    Stage key = new Stage(options.caster(), options.cast(), options.slot(), storm, options.stage());
                    var reference = particles.get(key);
                    var particle = reference == null ? null : reference.get();
                    if (particle != null) {
                        if (options.stage() != DarkMeteorOptions.IMPACT) particle.updateClock(options);
                        return null;
                    }
                    particle = new ShenronDarkMeteorParticle(level, x, y, z, sprites, options);
                    var tracked = new WeakReference<>(particle);
                    particles.put(key, tracked);
                    particle.onRemove = () -> particles.remove(key, tracked);
                    if (options.stage() == DarkMeteorOptions.IMPACT && options.impactTick() < 0)
                        PhotonCombatVfx.play(PhotonCombatVfx.Cue.METEOR,
                                net.minecraft.core.BlockPos.containing(x, y, z), level.getGameTime(), point, null);
                    return particle;
                }
            } else if (options.stage() == DarkMeteorOptions.IMPACT) {
                PhotonCombatVfx.play(PhotonCombatVfx.Cue.METEOR,
                        net.minecraft.core.BlockPos.containing(x, y, z), level.getGameTime(), new Vec3(x, y, z), null);
            }
            return new ShenronDarkMeteorParticle(level, x, y, z, sprites, options);
        }
    }
}

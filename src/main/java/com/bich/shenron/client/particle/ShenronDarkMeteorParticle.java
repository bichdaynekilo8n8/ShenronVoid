package com.bich.shenron.client.particle;

import com.bich.shenron.client.renderer.SkillMeshes;
import com.bich.shenron.client.renderer.CombatVfxReceipts;
import com.bich.shenron.client.renderer.VfxAttachment;
import com.bich.shenron.client.renderer.SkillMeshes.Asset;
import com.bich.shenron.client.renderer.SkillMeshes.Priority;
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

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Three DarkMeteor stages. Meteor Shower supplies a server deadline.
 */
public final class ShenronDarkMeteorParticle extends TextureSheetParticle {
    private static final int LAST_SPRITE = 5;
    private final int stage;
    private final int slot;
    private final float radius;
    private final java.util.UUID visual;
    private long impactTick;
    private long sampledAt;
    private int elapsed, playback;
    private Runnable onRemove;

    private ShenronDarkMeteorParticle(ClientLevel level, double x, double y, double z,
                                      SpriteSet sprites, DarkMeteorOptions options) {
        super(level, x, y, z);
        this.stage = Mth.clamp(options.stage(), DarkMeteorOptions.WARNING,
                DarkMeteorOptions.IMPACT);
        this.slot = Mth.clamp(options.slot(), 0, 2);
        this.radius = Mth.clamp(options.radius(), 0.5F, 6.0F);
        updateClock(options);
        long seed = Double.doubleToLongBits(x) ^ Long.rotateLeft(Double.doubleToLongBits(z), 23);
        this.visual = new java.util.UUID(seed ^ Double.doubleToLongBits(y), sampledAt ^ (long) slot << 36);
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
            if (impactTick >= 0 ? level.getGameTime() > impactTick + 3 : level.getGameTime() - sampledAt > 60) remove();
        } else if (age++ >= lifetime) remove();
        if (!isAlive()) return;
        long now = level.getGameTime();
        if (stage == DarkMeteorOptions.FALLING) {
            float t = Math.clamp(visualTime(0) / lifetime, 0, 1);
            var head = new Vec3(x, y + height(t), z);
            CombatVfxReceipts.sustain(level, CombatVfxReceipts.key("shared/energy_trail", visual, 0, 0),
                    new VfxAttachment.World(head), null, .42, 0xf68aa6, .92, false);
        } else if (stage == DarkMeteorOptions.IMPACT && age == 1) {
            var point = new Vec3(x, y + .05, z);
            CombatVfxReceipts.play(level, "shared/energy_impact", visual, now, 0, now,
                    13, point, null, radius, 0xffb67c, .95);
            CombatVfxReceipts.play(level, "shared/crystal_debris", visual, now, 1, now,
                    18, point, null, radius * .52, 0xd189cc, .81);
        }
    }

    private static float height(float t) {
        return .35f + 12 * (1 - t * t);
    }

    private float visualTime(float partialTick) {
        if (stage == DarkMeteorOptions.IMPACT) return age + partialTick;
        return impactTick >= 0
                ? Mth.clamp(lifetime - (impactTick - level.getGameTime()) + partialTick, 0, lifetime)
                : Mth.clamp(elapsed + (level.getGameTime() == sampledAt ? playback * partialTick : playback),
                0, Math.max(0, lifetime - .01F));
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
        float time = visualTime(partialTick);
        float t = Mth.clamp(time / lifetime, 0.0F, 1.0F);
        if (t >= 1.0F) return;

        Vec3 point = new Vec3(Mth.lerp(partialTick, xo, x), Mth.lerp(partialTick, yo, y),
                Mth.lerp(partialTick, zo, z));
        if (stage == DarkMeteorOptions.FALLING) {
            Vec3 head = point.add(0, height(t), 0);
            SkillMeshes.model(Asset.DARK_METEOR_SHARD, this, head, new Vec3(0, -1, 0),
                    .6, .6, .82, Math.min(1, .58 + 2 * t), time, Priority.BODY);
        } else {
            boolean warning = stage == DarkMeteorOptions.WARNING;
            SkillMeshes.ground(warning ? Asset.DARK_METEOR_SEAL : Asset.DARK_METEOR_FAULT, this,
                    point.add(0, .05, 0), radius, radius, warning ? Math.min(1, time / 4) : 1 - t, time, Priority.CUE);
        }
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
        double top = stage == DarkMeteorOptions.FALLING ? 24.0D : 4.0D;
        double bottom = 0.8;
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
                    return particle;
                }
            }
            return new ShenronDarkMeteorParticle(level, x, y, z, sprites, options);
        }
    }
}

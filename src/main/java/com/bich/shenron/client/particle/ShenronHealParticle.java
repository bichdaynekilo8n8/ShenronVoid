package com.bich.shenron.client.particle;

import com.bich.shenron.client.renderer.SkillMeshes;
import com.bich.shenron.client.renderer.SkillMeshes.Asset;
import com.bich.shenron.client.renderer.SkillMeshes.Priority;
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

/** Staggered healing marks and finishing bloom follow the synchronized restoration. */
public final class ShenronHealParticle extends TextureSheetParticle {
    private static final int RING_LIFETIME = 14;
    private static final int BLOOM_LIFETIME = 10;
    private final int ownerId;
    private final int style;
    private final int delay;
    private final boolean ritualCharge;

    private ShenronHealParticle(ClientLevel level, double x, double y, double z,
                                SpriteSet sprites, ShenronHealOptions options) {
        super(level, x, y, z);
        this.ownerId = options.ownerId();
        this.ritualCharge = options.style() == 2;
        this.style = ritualCharge ? 0 : Mth.clamp(options.style(), 0, 1);
        this.delay = Mth.clamp(options.delay(), 0, 8);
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
        Vec3 point = new Vec3(Mth.lerp(partialTick, xo, x), Mth.lerp(partialTick, yo, y),
                Mth.lerp(partialTick, zo, z));
        float time = age + partialTick;
        if (style == 0) {
            double rise = .14 + height * .78 * progress;
            double scale = Math.clamp(width * .84, .72, 1.30) * (.78 + .28 * progress);
            SkillMeshes.ground(Asset.SILVER_MARK, this, point.add(0, rise, 0), scale, scale,
                    Math.pow(Math.sin(Math.PI * progress), .7), time, Priority.BODY);
        } else {
            double scale = width * (1 + progress);
            SkillMeshes.model(Asset.SUMMON_MOTES, this, point.add(0, height * .5, 0), SkillMeshes.FORWARD,
                    scale, height, scale, .85 * (1 - progress), time, Priority.BODY);
        }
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

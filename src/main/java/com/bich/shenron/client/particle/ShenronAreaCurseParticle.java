package com.bich.shenron.client.particle;

import com.bich.shenron.client.renderer.SkillMeshes;
import com.bich.shenron.client.renderer.SkillMeshes.Asset;
import com.bich.shenron.client.renderer.SkillMeshes.Priority;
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

/** The server applies AREA_CURSE using the cast bounds at remainingTicks=16. */
public final class ShenronAreaCurseParticle extends TextureSheetParticle {
    private final int ownerId;
    private final int style;
    private final float maxRadius;

    private ShenronAreaCurseParticle(ClientLevel level, double x, double y, double z,
                                     SpriteSet sprites, AreaCurseOptions options) {
        super(level, x, y, z);
        this.ownerId = options.ownerId();
        this.style = Mth.clamp(options.style(), 0, 1);
        this.maxRadius = Mth.clamp(options.radius(), 1.0F, 30.0F);
        this.lifetime = this.style == 0 ? 36 : 14;
        this.gravity = 0.0F;
        this.hasPhysics = false;
        this.friction = 1.0F;
        this.xd = 0.0D;
        this.yd = 0.0D;
        this.zd = 0.0D;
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
        Vec3 point = new Vec3(Mth.lerp(partialTick, xo, x), Mth.lerp(partialTick, yo, y),
                Mth.lerp(partialTick, zo, z));
        double opening = Math.min(1, time / 12);
        double radius = maxRadius * (style == 0 ? 1 - Math.pow(1 - opening, 3) : 1 - Math.pow(1 - progress, 2));
        double opacity = style == 0 ? .7 * Math.min(1, time / 3) * Math.min(1, (lifetime - time) / 12) : 1 - progress;
        SkillMeshes.ground(Asset.CURSE_SEAL, this, point.add(0, .05, 0), radius, radius, opacity, time, Priority.CUE);
        SkillMeshes.model(Asset.CURSE_EDGE, this, point, SkillMeshes.FORWARD,
                radius, 1.1, radius, opacity * .5, time, Priority.BODY);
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

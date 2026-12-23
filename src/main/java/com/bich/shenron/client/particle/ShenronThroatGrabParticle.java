package com.bich.shenron.client.particle;

import com.bich.shenron.client.event.ShenronDeathCameraShake;
import com.bich.shenron.combat.ThroatGrabPose;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.particle.ThroatGrabOptions;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

/**
 * Client-only frost-violet and Void energy around the hand and released target.
 * Just one mesh per stage: no auxiliary entity, GPU shader or external mod.
 * Every damaging pulse comes from the server's actual damage tick.
 */
@net.neoforged.fml.common.EventBusSubscriber(modid = "shenronvoid", value = net.neoforged.api.distmarker.Dist.CLIENT)
public final class ShenronThroatGrabParticle extends TextureSheetParticle {
    private static final int LAST_SPRITE = 3;
    private static final Map<Integer, Integer> HOLDS = new HashMap<>();
    private static ClientLevel holdLevel;
    private final SpriteSet sprites;
    private final int ownerId;
    private final int victimId;
    private final int stage;
    private final float phase;
    private final Vec3 origin;
    private final Deque<Vec3> throwTrail = new ArrayDeque<>(8);

    private ShenronThroatGrabParticle(ClientLevel level, double x, double y, double z,
                                     SpriteSet sprites, ThroatGrabOptions option) {
        super(level, x, y, z);
        this.sprites = sprites;
        this.ownerId = option.ownerId();
        this.victimId = option.victimId();
        this.stage = Mth.clamp(option.stage(), ThroatGrabOptions.REACH,
                ThroatGrabOptions.GROUND_IMPACT);
        this.phase = random.nextFloat() * (float) (Math.PI * 2.0D);
        this.origin = new Vec3(x, y, z);
        this.lifetime = switch (stage) {
            case ThroatGrabOptions.HOLD -> ThroatGrabPose.DURATION;
            case ThroatGrabOptions.SIPHON, ThroatGrabOptions.SIPHON_CLONE -> 10;
            case ThroatGrabOptions.THROW -> 18;
            case ThroatGrabOptions.IMPACT, ThroatGrabOptions.GROUND_IMPACT -> 16;
            default -> 10;
        };
        this.gravity = 0.0F;
        this.friction = 1.0F;
        this.hasPhysics = false;
        this.xd = this.yd = this.zd = 0.0D;
        setSprite(sprites.get(0, LAST_SPRITE));
        if (stage == ThroatGrabOptions.GROUND_IMPACT)
            ShenronDeathCameraShake.register(level, origin, 11, 0, 4, .32F, () -> true);
    }

    @net.neoforged.bus.api.SubscribeEvent
    public static void trackHolds(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (holdLevel != level) {
            HOLDS.clear();
            holdLevel = level;
        }
        if (level == null || mc.player == null || mc.isPaused()) return;
        HOLDS.entrySet().removeIf(entry -> !(level.getEntity(entry.getKey()) instanceof ShenronBossEntity boss)
                || boss.getFirstPassenger() == null || boss.getFirstPassenger().getId() != entry.getValue());
        for (var boss : level.getEntitiesOfClass(ShenronBossEntity.class, mc.player.getBoundingBox().inflate(32),
                b -> b.getFirstPassenger() instanceof LivingEntity && !b.isCombatSuppressed())) {
            var victim = boss.getFirstPassenger();
            if (HOLDS.putIfAbsent(boss.getId(), victim.getId()) == null)
                level.addParticle(new ThroatGrabOptions(boss.getId(), victim.getId(), ThroatGrabOptions.HOLD),
                        victim.getX(), victim.getY(), victim.getZ(), 0, 0, 0);
        }
    }

    @Override
    public void tick() {
        xo = x;
        yo = y;
        zo = z;
        if (age++ >= lifetime) {
            remove();
            return;
        }
        if (stage == ThroatGrabOptions.REACH || stage == ThroatGrabOptions.IMPACT || stage == ThroatGrabOptions.GROUND_IMPACT) return;

        Entity victim = level.getEntity(victimId);
        if (victim == null || !victim.isAlive()) {
            remove();
            return;
        }
        if (stage != ThroatGrabOptions.THROW) {
            Entity owner = level.getEntity(ownerId);
            if (owner == null || !owner.isAlive() || owner.distanceToSqr(victim) > 32.0D) {
                remove();
                return;
            }
            if (stage == ThroatGrabOptions.HOLD && victim.getVehicle() != owner) {
                remove();
                return;
            }
        }
        setPos(victim.getX(), victim.getY(), victim.getZ());
        if (stage == ThroatGrabOptions.THROW) {
            throwTrail.addFirst(victim.position().add(0.0D,
                    victim.getBbHeight() * 0.55D, 0.0D));
            while (throwTrail.size() > 8) throwTrail.removeLast();
        }
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partialTick) {
        float time = age + partialTick;
        float t = Mth.clamp(time / lifetime, 0.0F, 1.0F);
        if (t >= 1.0F) return;
        Vec3 cameraPos = camera.getPosition();
        float alpha = (1.0F - t) * (1.0F - t);
        float spin = phase + time * 0.12F;

        if (stage == ThroatGrabOptions.REACH) {
            Vec3 center = new Vec3(x, y + 1.05D, z);
            float flare = Mth.sin((float) Math.PI * t);
            ring(buffer, cameraPos, center, 0.65F + 1.00F * t, spin,
                    0.48F, 0.14F, 0.90F, flare * 0.72F);
            ring(buffer, cameraPos, center.add(0, 0.22D, 0), 1.05F - 0.45F * t,
                    -spin, 0.71F, 0.07F, 0.21F, flare * 0.66F);
            glow(buffer, cameraPos, center, 0.80F + 0.35F * t,
                    0.56F, 0.12F, 0.67F, flare * 0.45F);
            return;
        }

        if (stage == ThroatGrabOptions.IMPACT || stage == ThroatGrabOptions.GROUND_IMPACT) {
            Vec3 center = new Vec3(x, y + 0.05D, z);
            float burst = 1.0F - (1.0F - t) * (1.0F - t) * (1.0F - t);
            ring(buffer, cameraPos, center, 0.20F + burst * 2.45F, spin * 0.32F,
                    0.62F, 0.26F, 0.96F, alpha * 0.83F);
            ring(buffer, cameraPos, center.add(0, 0.08D, 0), 0.30F + burst * 1.35F,
                    -spin * 0.50F, 0.54F, 0.20F, 0.97F, alpha * 0.72F);
            glow(buffer, cameraPos, center.add(0, 0.26D, 0), 0.55F + burst * 0.85F,
                    0.98F, 0.72F, 0.85F, alpha * 0.58F);
            if (stage == ThroatGrabOptions.GROUND_IMPACT) for (int i = 0; i < 6; i++) {
                double angle = phase + i * Math.PI / 3;
                Vec3 inner = center.add(Math.cos(angle) * .16, .007, Math.sin(angle) * .16);
                Vec3 outer = center.add(Math.cos(angle) * (1 + 2.5 * burst), .012, Math.sin(angle) * (1 + 2.5 * burst));
                beam(buffer, cameraPos, inner, outer, time, .043F, .7F, .25F, 1, alpha * .92F, false);
            }
            return;
        }

        if (stage == ThroatGrabOptions.THROW) {
            Vec3 release = origin;
            ring(buffer, cameraPos, release, 0.36F + 1.65F * t, -spin,
                    0.70F, 0.10F, 0.34F, alpha * 0.77F);
            glow(buffer, cameraPos, release, 0.55F + 0.65F * t,
                    0.50F, 0.20F, 0.96F, alpha * 0.45F);
            int index = 0;
            Vec3 last = null;
            for (Vec3 point : throwTrail) {
                float fade = (1.0F - index / 8.0F) * (1.0F - t * 0.85F);
                glow(buffer, cameraPos, point, 0.30F + 0.16F * fade,
                        0.67F, 0.11F, 0.35F, fade * 0.36F);
                if (last != null) beam(buffer, cameraPos, last, point, time, .14F,
                        .58F, .18F, .92F, fade * .65F, false);
                last = point;
                index++;
            }
            return;
        }

        Entity owner = level.getEntity(ownerId);
        Entity victim = level.getEntity(victimId);
        if (!(owner instanceof ShenronBossEntity boss) || !(victim instanceof LivingEntity living)) return;

        Vec3 victimPos = interpolated(victim, partialTick);
        Vec3 throat = victimPos.add(0, ThroatGrabPose.throatHeight(living), 0);
        var palmFrame = com.bich.shenron.combat.CastingSockets.interpolated(boss,
                com.bich.shenron.combat.CastingSockets.Socket.PALM_R, partialTick);
        var chestFrame = com.bich.shenron.combat.CastingSockets.interpolated(boss,
                com.bich.shenron.combat.CastingSockets.Socket.CHEST, partialTick);
        if (boss.throatGrabAge(0) < 0 || palmFrame == null || chestFrame == null) return;
        Vec3 palm = palmFrame.point();
        Vec3 heart = chestFrame.point();

        if (stage == ThroatGrabOptions.HOLD) {
            float appear = Mth.clamp(time / 6.0F, 0.0F, 1.0F);
            float breath = 0.92F + Mth.sin(time * 0.22F) * 0.07F;
            ring(buffer, cameraPos, throat, 0.30F * breath, spin,
                    0.52F, 0.18F, 0.95F, appear * 0.85F);
            ring(buffer, cameraPos, throat.add(0, 0.035D, 0), 0.38F * breath,
                    -spin * 0.80F, 0.48F, 0.20F, 0.95F, appear * 0.45F);
            glow(buffer, cameraPos, palm, 0.43F,
                    0.61F, 0.17F, 0.86F, appear * 0.43F);
            beam(buffer, cameraPos, throat, palm, time, 0.065F,
                    0.30F, 0.02F, 0.16F, appear * 0.32F, false);
            for (int i = 0; i < 7; i++) {
                double angle = spin * 2 - i * .79;
                Vec3 curl = throat.add(Math.cos(angle) * (.28 + i * .028), -.22 + i * .085,
                        Math.sin(angle) * (.28 + i * .028));
                glow(buffer, cameraPos, curl, .08F + i * .014F, .20F, .045F, .34F, appear * .47F);
                if (i % 3 == 0) beam(buffer, cameraPos, curl, throat.add(0, .18, 0), time + i, .029F,
                        .72F, .4F, 1, appear * (.35F + .31F * Mth.sin(time * 1.4F + i)), false);
            }
            return;
        }

        // One fast, directional life-steal flash for each successful hit.
        float pulse = Mth.sin((float) Math.PI * t);
        beam(buffer, cameraPos, throat, palm, time, 0.16F,
                0.75F, 0.07F, 0.24F, pulse * 0.83F, true);
        if (stage == ThroatGrabOptions.SIPHON) {
            beam(buffer, cameraPos, throat, heart, time, 0.067F,
                    0.97F, 0.68F, 0.85F, pulse * 0.89F, true);
        }
        glow(buffer, cameraPos, throat, 0.30F + pulse * 0.20F,
                0.76F, 0.07F, 0.28F, pulse * 0.63F);
        if (stage == ThroatGrabOptions.SIPHON) {
            glow(buffer, cameraPos, heart, 0.36F + pulse * 0.18F,
                    0.51F, 0.18F, 0.95F, pulse * 0.47F);
        }
    }

    private static Vec3 interpolated(Entity entity, float partialTick) {
        return new Vec3(
                Mth.lerp(partialTick, entity.xOld, entity.getX()),
                Mth.lerp(partialTick, entity.yOld, entity.getY()),
                Mth.lerp(partialTick, entity.zOld, entity.getZ()));
    }

    private void beam(VertexConsumer buffer, Vec3 view, Vec3 from, Vec3 to,
                      float time, float width, float r, float g, float b,
                      float opacity, boolean movingLight) {
        Vec3 delta = to.subtract(from);
        if (delta.lengthSqr() < 0.025D) return;
        Vec3 mid = from.add(to).scale(0.5D);
        Vec3 side = delta.normalize().cross(view.subtract(mid));
        if (side.lengthSqr() < 1.0E-5D) side = new Vec3(0.0D, 0.0D, 1.0D);
        side = side.normalize();
        setSprite(sprites.get(3, LAST_SPRITE));
        final int segments = 7;
        for (int i = 0; i < segments; i++) {
            float a = i / (float) segments;
            float z = (i + 1) / (float) segments;
            float middle = (a + z) * 0.5F;
            float travelling = (time * 0.18F) % 1.0F;
            float brightness = movingLight
                    ? Math.max(0.08F, 1.0F - Math.abs(middle - travelling) * 2.5F)
                    : 1.0F;
            Vec3 start = from.add(delta.scale(a))
                    .add(side.scale(Math.sin(a * Math.PI) * 0.08D)).subtract(view);
            Vec3 end = from.add(delta.scale(z))
                    .add(side.scale(Math.sin(z * Math.PI) * 0.08D)).subtract(view);
            Vec3 spread = side.scale(width * (0.8F + brightness * 0.2F));
            quad(buffer, start.subtract(spread), end.subtract(spread),
                    end.add(spread), start.add(spread), a, z,
                    r, g, b, opacity * brightness);
        }
    }

    private void ring(VertexConsumer buffer, Vec3 view, Vec3 world,
                      float size, float angle, float r, float g, float b, float alpha) {
        setSprite(sprites.get(0, LAST_SPRITE));
        float c = Mth.cos(angle), s = Mth.sin(angle);
        plane(buffer, world.subtract(view), size,
                new Vec3(c, 0.0D, s), new Vec3(-s, 0.0D, c),
                r, g, b, alpha);
    }

    private void glow(VertexConsumer buffer, Vec3 view, Vec3 world,
                      float size, float r, float g, float b, float alpha) {
        setSprite(sprites.get(2, LAST_SPRITE));
        Vec3 center = world.subtract(view);
        float facing = (float) Math.atan2(-center.z, -center.x);
        plane(buffer, center, size,
                new Vec3(-Mth.sin(facing), 0.0D, Mth.cos(facing)),
                new Vec3(0.0D, 1.0D, 0.0D), r, g, b, alpha);
    }

    private void plane(VertexConsumer buffer, Vec3 center, float scale,
                       Vec3 uAxis, Vec3 vAxis, float r, float g, float b, float alpha) {
        Vec3 u = uAxis.scale(scale);
        Vec3 v = vAxis.scale(scale);
        quad(buffer, center.subtract(u).subtract(v), center.subtract(u).add(v),
                center.add(u).add(v), center.add(u).subtract(v),
                0.0F, 1.0F, r, g, b, alpha);
    }

    private void quad(VertexConsumer buffer, Vec3 a, Vec3 b, Vec3 c, Vec3 d,
                      float startU, float endU,
                      float red, float green, float blue, float opacity) {
        vertex(buffer, a, startU, 0.0F, red, green, blue, opacity);
        vertex(buffer, b, endU, 0.0F, red, green, blue, opacity);
        vertex(buffer, c, endU, 1.0F, red, green, blue, opacity);
        vertex(buffer, d, startU, 1.0F, red, green, blue, opacity);
        // Visible from both sides, including when the boss is above the camera.
        vertex(buffer, d, startU, 1.0F, red, green, blue, opacity * 0.75F);
        vertex(buffer, c, endU, 1.0F, red, green, blue, opacity * 0.75F);
        vertex(buffer, b, endU, 0.0F, red, green, blue, opacity * 0.75F);
        vertex(buffer, a, startU, 0.0F, red, green, blue, opacity * 0.75F);
    }

    private void vertex(VertexConsumer buffer, Vec3 point, float u, float v,
                        float r, float g, float b, float alpha) {
        buffer.addVertex((float) point.x, (float) point.y, (float) point.z)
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
        if (stage == ThroatGrabOptions.HOLD || stage == ThroatGrabOptions.SIPHON
                || stage == ThroatGrabOptions.SIPHON_CLONE
                || stage == ThroatGrabOptions.THROW) {
            Entity victim = level.getEntity(victimId);
            Entity owner = level.getEntity(ownerId);
            if (victim != null) {
                AABB bounds = victim.getBoundingBox().inflate(1.7D);
                if (owner != null && stage != ThroatGrabOptions.THROW) {
                    bounds = bounds.minmax(owner.getBoundingBox().inflate(1.7D));
                }
                if (stage == ThroatGrabOptions.THROW) {
                    for (Vec3 point : throwTrail) {
                        bounds = bounds.minmax(new AABB(point, point).inflate(1.0D));
                    }
                    bounds = bounds.minmax(new AABB(origin.x - 2.0D, origin.y - 2.0D,
                            origin.z - 2.0D, origin.x + 2.0D, origin.y + 2.0D,
                            origin.z + 2.0D));
                }
                return bounds;
            }
        }
        return new AABB(x - 3.0D, y - 2.0D, z - 3.0D,
                x + 3.0D, y + 4.0D, z + 3.0D);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    public static final class Factory implements ParticleProvider<ThroatGrabOptions> {
        private final SpriteSet sprites;

        public Factory(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(ThroatGrabOptions option, ClientLevel level,
                                       double x, double y, double z,
                                       double vx, double vy, double vz) {
            return new ShenronThroatGrabParticle(level, x, y, z, sprites, option);
        }
    }
}

package com.bich.shenron.client.particle;

import com.bich.shenron.client.renderer.SkillMeshes;
import com.bich.shenron.client.renderer.SkillMeshes.Asset;
import com.bich.shenron.client.renderer.SkillMeshes.Priority;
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
    private final int ownerId;
    private final int victimId;
    private final int stage;
    private final Vec3 origin;
    private final Deque<Vec3> throwTrail = new ArrayDeque<>(8);

    private ShenronThroatGrabParticle(ClientLevel level, double x, double y, double z,
                                     SpriteSet sprites, ThroatGrabOptions option) {
        super(level, x, y, z);
        this.ownerId = option.ownerId();
        this.victimId = option.victimId();
        this.stage = Mth.clamp(option.stage(), ThroatGrabOptions.REACH,
                ThroatGrabOptions.GROUND_IMPACT);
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

    public static void clearHolds() {
        HOLDS.clear();
        holdLevel = null;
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
                b -> b.getFirstPassenger() instanceof LivingEntity && b.throatGrabAge(0) >= 0 && !b.isCombatSuppressed())) {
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
        Vec3 point = new Vec3(Mth.lerp(partialTick, xo, x), Mth.lerp(partialTick, yo, y),
                Mth.lerp(partialTick, zo, z));
        if (stage == ThroatGrabOptions.REACH || stage == ThroatGrabOptions.IMPACT || stage == ThroatGrabOptions.GROUND_IMPACT) {
            double size = stage == ThroatGrabOptions.GROUND_IMPACT ? 1 + 2.5 * t : 1 + t;
            SkillMeshes.ground(Asset.GRASP_CONTACT, this, point.add(0, .05, 0), size, size, 1 - t, time, Priority.CUE);
            return;
        }
        if (stage == ThroatGrabOptions.THROW) {
            if (throwTrail.size() > 1)
                SkillMeshes.beam(Asset.GRASP_LINK, this, throwTrail.getLast(), throwTrail.getFirst(), .16, 1 - t, time, Priority.BODY);
            return;
        }
        if (!(level.getEntity(ownerId) instanceof ShenronBossEntity boss)
                || !(level.getEntity(victimId) instanceof LivingEntity living)) return;
        Vec3 bossPos = boss.getPosition(partialTick);
        Vec3 throat = living.getPosition(partialTick).add(0, ThroatGrabPose.throatHeight(living), 0);
        float yaw = Mth.rotLerp(partialTick, boss.yRotO, boss.getYRot());
        boolean holding = stage == ThroatGrabOptions.HOLD;
        Vec3 target = holding ? boss.throatGrabPalm(bossPos, yaw, boss.throatGrabAge(boss.temporalRenderPartial(partialTick) - 1))
                : bossPos.add(0, boss.getBbHeight() * .57, 0);
        SkillMeshes.beam(holding ? Asset.GRASP_LINK : Asset.ABSORPTION_FLOW, this,
                throat, target, .09, Math.min(1, time / 6), time, Priority.CUE);
        SkillMeshes.ground(Asset.GRASP_CONTACT, this, throat, .38, .38, .85, time, Priority.BODY);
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

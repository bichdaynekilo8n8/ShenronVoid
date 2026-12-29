package com.bich.shenron.client.event;

import com.bich.shenron.client.renderer.CinematicRenderPipeline;
import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.client.renderer.CinematicMaterials;
import com.bich.shenron.client.renderer.ShenronVfxGeometry;
import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.UnknownRealm;
import com.mojang.blaze3d.shaders.FogShape;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.joml.Vector3f;

/** Local presentation only. Boss phases come from existing synchronized entity data. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class UnknownRealmAtmosphere {
    private static final RandomSource RANDOM = RandomSource.create();
    private static final int ALTAR_RANGE = 56;
    private static final AABB ALTAR_SEARCH = new AABB(-72, -40, -72, 72, 64, 72);
    private static final DustParticleOptions[] ALTAR_TINT = {
            dust(.39F, .34F, .65F), dust(.48F, .55F, .75F), dust(.35F, .53F, .83F),
            dust(.45F, .72F, .88F), dust(.70F, .29F, .59F), dust(.65F, .43F, .97F)
    };
    private static ClientLevel activeLevel;
    private static SoundInstance cue;
    private static int nextSound, sampleTicks, particleTicks, phase, pulse;
    private static boolean altarPresent;
    private static final Vec3[] HAZE = new Vec3[8];
    private static final int[] HAZE_LIGHT = new int[HAZE.length];

    private UnknownRealmAtmosphere() { }

    private static DustParticleOptions dust(float red, float green, float blue) {
        return new DustParticleOptions(new Vector3f(red, green, blue), .78F);
    }

    private static boolean inRealm(ClientLevel level) {
        return level != null && level.dimension().equals(UnknownRealm.KEY);
    }

    static boolean clearView(Camera camera) {
        if (!camera.isInitialized() || camera.getFluidInCamera() != FogType.NONE) return false;
        return !(camera.getEntity() instanceof LivingEntity living)
                || (!living.hasEffect(MobEffects.BLINDNESS) && !living.hasEffect(MobEffects.DARKNESS));
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void color(ViewportEvent.ComputeFogColor event) {
        if (!inRealm(Minecraft.getInstance().level) || !clearView(event.getCamera())
                || !UnknownRealmAtmosphereConfig.enabled()) return;
        float city = MosslornAtmosphere.weight(event.getCamera());
        float strength = CovenantClientConfig.ATMOSPHERE_INTENSITY.get().floatValue() * .80F;
        event.setRed(Mth.lerp(strength, event.getRed(), Mth.lerp(city, .135F, .144F)));
        event.setGreen(Mth.lerp(strength, event.getGreen(), Mth.lerp(city, .121F, .163F)));
        event.setBlue(Mth.lerp(strength, event.getBlue(), Mth.lerp(city, .236F, .244F)));
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void fog(ViewportEvent.RenderFog event) {
        if (event.isCanceled() || event.getMode() != FogRenderer.FogMode.FOG_TERRAIN
                || !inRealm(Minecraft.getInstance().level) || !clearView(event.getCamera())
                || !UnknownRealmAtmosphereConfig.enabled()) return;
        float city = MosslornAtmosphere.weight(event.getCamera());
        float strength = CovenantClientConfig.ATMOSPHERE_INTENSITY.get().floatValue();
        float end = Mth.lerp(strength, event.getFarPlaneDistance(), Math.min(event.getFarPlaneDistance(), Mth.lerp(city, 352, 304)));
        event.setNearPlaneDistance(Mth.lerp(strength, event.getNearPlaneDistance(), end * .70F));
        event.setFarPlaneDistance(end);
        event.setFogShape(FogShape.SPHERE);
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var client = Minecraft.getInstance();
        var level = inRealm(client.level) ? client.level : null;
        var quality = UnknownRealmAtmosphereConfig.quality();
        if (level != activeLevel) {
            stopCue(client);
            if (activeLevel != null && activeLevel.effects() instanceof UnknownRealmEffects effects) effects.releaseSky();
            activeLevel = level;
            nextSound = 100 + RANDOM.nextInt(80);
            phase = pulse = sampleTicks = particleTicks = 0;
            altarPresent = false;
            java.util.Arrays.fill(HAZE, null);
        }
        if (quality == UnknownRealmAtmosphereConfig.Quality.OFF) {
            stopCue(client);
            return;
        }
        if (level == null || client.player == null || client.isPaused()) return;
        var camera = client.gameRenderer.getMainCamera();
        var eye = camera.getPosition();
        if (sampleTicks-- <= 0) {
            sampleTicks = 9;
            sampleAltar(level, eye);
            sampleHaze(level, eye);
        }
        if (pulse > 0) pulse--;
        if (UnknownRealmAtmosphereConfig.ambientSound() && !CovenantAudio.quiet(level, eye)) {
            if (--nextSound <= 0 && clearView(camera)) playCue(client, eye);
        } else stopCue(client);

        if (particleTicks-- > 0) return;
        particleTicks = quality.particleInterval - 1;
        var settings = client.options.particles().get();
        if (settings == ParticleStatus.MINIMAL || !clearView(camera)) return;
        int ambient = settings == ParticleStatus.ALL ? quality.ambientParticles : Math.min(1, quality.ambientParticles);
        ambient = CinematicMaterials.reserveParticles(level, ambient);
        for (int i = 0; i < ambient; i++) emitAmbient(level, camera, eye);
        if (altarPresent && eye.distanceToSqr(0, 1, 0) < ALTAR_RANGE * ALTAR_RANGE) {
            int altar = settings == ParticleStatus.ALL ? quality.altarParticles : Math.min(1, quality.altarParticles);
            altar = CinematicMaterials.reserveParticles(level, altar);
            for (int i = 0; i < altar; i++) emitAltar(level, camera, eye);
        }
    }

    private static void sampleHaze(ClientLevel level, Vec3 eye) {
        int cellX = Math.floorDiv(Mth.floor(eye.x), 64) * 64 + 32;
        int cellZ = Math.floorDiv(Mth.floor(eye.z), 64) * 64 + 32;
        int layers = CinematicMaterials.cinematic() ? 8 : CinematicMaterials.layered() ? 6
                : CinematicMaterials.reduced() ? 2 : 4;
        for (int i = 0; i < HAZE.length; i++) {
            HAZE[i] = null;
            if (i >= layers) continue;
            double a = i * 2.399963 + .8;
            int x = cellX + Mth.floor((39 + i * 7) * Math.cos(a));
            int z = cellZ + Mth.floor((39 + i * 7) * Math.sin(a));
            if (!level.hasChunk(x >> 4, z >> 4)) continue;
            int height = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            if (height < level.getMinBuildHeight() + 4 || eye.distanceToSqr(x, height, z) < 28 * 28) continue;
            HAZE[i] = new Vec3(x + .5, height + 1.8 + i % 3, z + .5);
            HAZE_LIGHT[i] = LevelRenderer.getLightColor(level, new BlockPos(x, height + 2, z));
        }
    }

    @SubscribeEvent
    public static void haze(RenderLevelStageEvent event) {
        if (!CinematicRenderPipeline.translucent(event)
                || activeLevel == null || activeLevel != Minecraft.getInstance().level
                || !UnknownRealmAtmosphereConfig.enabled() || !clearView(event.getCamera())) return;
        double opacity = CinematicMaterials.atmosphere();
        if (opacity <= .005) return;
        var camera = event.getCamera();
        var eye = camera.getPosition();
        var pose = event.getPoseStack();
        double time = activeLevel.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double city = MosslornAtmosphere.weight(camera);
        for (int i = 0; i < HAZE.length; i++) {
            var center = HAZE[i];
            if (center == null) continue;
            double distance = center.distanceTo(eye);
            if (distance > 140 || distance < 26
                    || !event.getFrustum().isVisible(new AABB(center, center).inflate(15, 5, 15))) continue;
            var point = center.subtract(eye).add(2.8 * Math.sin(time * .007 + i),
                    .72 * Math.sin(time * .013 + i), 0);
            double fade = opacity * Math.clamp((distance - 26) / 32, 0, 1)
                    * Math.clamp((140 - distance) / 26, 0, 1);
            CinematicMaterials.mist(pose, point, Vec3.ZERO, 11 + i % 3 * 2, 2.4 + i % 4 * .55,
                    com.bich.shenron.client.renderer.ShenronVfxGeometry.color(fade * (.31 - .14 * city),
                            city > .5 ? 0x6c7888 : 0x7b6e89), HAZE_LIGHT[i]);
        }
        CinematicMaterials.flushMist();
    }

    private static void sampleAltar(ClientLevel level, Vec3 eye) {
        altarPresent = eye.distanceToSqr(0, 1, 0) < ALTAR_RANGE * ALTAR_RANGE && level.hasChunk(0, 0)
                && level.getBlockState(BlockPos.ZERO).is(Blocks.BEDROCK);
        int observed = 0;
        double best = Double.POSITIVE_INFINITY;
        if (altarPresent) for (var boss : level.getEntitiesOfClass(ShenronBossEntity.class, ALTAR_SEARCH,
                b -> b.isAlive() && !b.isShadowClone())) {
            double distance = boss.distanceToSqr(0, 1, 0);
            if (distance >= best) continue;
            best = distance;
            observed = Math.max(1, Math.min(5, boss.getCombatPhase()));
        }
        if (observed != phase) {
            phase = observed;
            pulse = observed > 0 ? 26 : 0;
        }
    }

    private static void emitAmbient(ClientLevel level, Camera camera, Vec3 eye) {
        Vec3 pos = eye.add((RANDOM.nextDouble() - .5) * 34, (RANDOM.nextDouble() - .5) * 13,
                (RANDOM.nextDouble() - .5) * 34);
        if (!visible(camera, eye, pos) || !empty(level, pos)) return;
        int kind = RANDOM.nextInt(12);
        if (kind == 0) level.addParticle(ParticleTypes.REVERSE_PORTAL, pos.x, pos.y, pos.z, -.02, .015, .012);
        else level.addParticle(kind < 4 ? ParticleTypes.WHITE_ASH : ParticleTypes.ASH,
                pos.x, pos.y, pos.z, .027, .001, .012);
    }

    private static void emitAltar(ClientLevel level, Camera camera, Vec3 eye) {
        double angle = RANDOM.nextDouble() * Mth.TWO_PI;
        double radius = pulse > 0 ? 1.4 + (26 - pulse) * .28 : 1.4 + RANDOM.nextDouble() * 2;
        Vec3 pos = new Vec3(Math.cos(angle) * radius, .15 + RANDOM.nextDouble() * .38, Math.sin(angle) * radius);
        // The floor top is at Y=1 and the sparks rise from the ritual marks just above it.
        pos = pos.add(0, 1, 0);
        if (!visible(camera, eye, pos) || !empty(level, pos)) return;
        level.addParticle(ALTAR_TINT[phase], pos.x, pos.y, pos.z, Math.cos(angle) * .02, .025, Math.sin(angle) * .02);
    }

    private static boolean visible(Camera camera, Vec3 eye, Vec3 pos) {
        Vec3 delta = pos.subtract(eye);
        var view = camera.getLookVector();
        return delta.lengthSqr() < 16 || delta.x * view.x() + delta.y * view.y() + delta.z * view.z() > 1;
    }

    private static boolean empty(ClientLevel level, Vec3 point) {
        BlockPos pos = BlockPos.containing(point);
        return !level.isOutsideBuildHeight(pos) && level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)
                && level.getBlockState(pos).isAir();
    }

    private static void playCue(Minecraft client, Vec3 eye) {
        nextSound = 360 + RANDOM.nextInt(401);
        if (cue != null && client.getSoundManager().isActive(cue)) return;
        int kind = RANDOM.nextInt(3);
        var sound = switch (kind) {
            case 0 -> SoundEvents.AMBIENT_SOUL_SAND_VALLEY_ADDITIONS.value();
            case 1 -> SoundEvents.AMBIENT_WARPED_FOREST_MOOD.value();
            default -> SoundEvents.DEEPSLATE_BRICKS_BREAK;
        };
        double angle = RANDOM.nextDouble() * Mth.TWO_PI;
        float gain = phase > 0 ? .45F : 1;
        cue = new SimpleSoundInstance(sound, SoundSource.AMBIENT, gain * (kind == 2 ? .23F : .30F),
                kind == 2 ? .63F : .84F + RANDOM.nextFloat() * .12F, RANDOM,
                eye.x + Math.cos(angle) * 6, eye.y - 1, eye.z + Math.sin(angle) * 6);
        client.getSoundManager().play(cue);
    }

    private static void stopCue(Minecraft client) {
        if (cue != null) client.getSoundManager().stop(cue);
        cue = null;
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        stopCue(Minecraft.getInstance());
        if (activeLevel != null && activeLevel.effects() instanceof UnknownRealmEffects effects) effects.releaseSky();
        activeLevel = null;
    }
}

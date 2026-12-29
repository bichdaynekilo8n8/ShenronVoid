package com.bich.shenron.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;
import java.util.ArrayDeque;
import java.util.WeakHashMap;

/** Shared art sampled at an existing boss timeline. Points and eye use the caller's pose space. */
@net.neoforged.fml.common.EventBusSubscriber(modid = com.bich.shenron.ShenronMod.MODID,
        value = net.neoforged.api.distmarker.Dist.CLIENT)
public final class BossCombatVfx {
    private static final ResourceLocation BEAM = SharedVfx.id("beam");
    private static final ResourceLocation ORB = SharedVfx.id("orb");
    private static final ResourceLocation STREAM = SharedVfx.id("stream");
    private static final ResourceLocation WAVE = SharedVfx.id("shockwave");
    private static final ResourceLocation AURA = SharedVfx.id("aura");
    private static final ResourceLocation RIFT = SharedVfx.id("space_rift");
    private static final ResourceLocation LIGHTNING = SharedVfx.id("lightning");
    private static final Vec3 FORWARD = new Vec3(0, 0, 1);
    private record Trace(long tick, Vec3 at) {}
    private static final WeakHashMap<Entity, ArrayDeque<Trace>> PROJECTILES = new WeakHashMap<>();

    @net.neoforged.bus.api.SubscribeEvent
    public static void sampleProjectiles(net.neoforged.neoforge.event.tick.EntityTickEvent.Post event) {
        var entity = event.getEntity();
        if (!(entity.level() instanceof ClientLevel) || entity.isRemoved()) return;
        if (!(entity instanceof com.bich.shenron.reborn.entity.PlasmaBolt
                || entity instanceof com.bich.shenron.reborn.entity.VoidOrb
                || entity instanceof com.bich.shenron.entity.LindverMagicSwordEntity sword && sword.isLaunched()
                || entity instanceof net.minecraft.world.entity.projectile.WitherSkull skull
                && com.bich.shenron.world.fracture.GuardianAppearance.marked(skull))) return;
        var path = PROJECTILES.computeIfAbsent(entity, key -> new ArrayDeque<>(9));
        long tick = entity.level().getGameTime();
        var at = entity.position();
        var last = path.peekLast();
        if (last != null && (tick < last.tick || at.distanceToSqr(last.at) > 16 * 16)) path.clear();
        while (!path.isEmpty() && path.getFirst().tick < tick - 7) path.removeFirst();
        if (!path.isEmpty() && path.getLast().tick == tick) path.removeLast();
        path.addLast(new Trace(tick, at));
    }

    @net.neoforged.bus.api.SubscribeEvent
    public static void logout(net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut event) {
        PROJECTILES.clear();
    }

    public static Vec3 eye(Entity entity, float partial) {
        return Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().subtract(entity.getPosition(partial));
    }

    public static void beam(PoseStack pose, MultiBufferSource batch, Vec3 eye, Vec3 source, Vec3 target,
                            SharedVfx.Profile profile, double age, double size, double alpha, long seed) {
        draw(BEAM, pose, batch, eye, source, target, profile, age, .55, size, alpha, seed);
    }

    public static void orb(PoseStack pose, MultiBufferSource batch, Vec3 eye, Vec3 source,
                           SharedVfx.Profile profile, double age, double size, double alpha, long seed) {
        draw(ORB, pose, batch, eye, source, source, profile, age, .43, size, alpha, seed);
    }

    public static void stream(PoseStack pose, MultiBufferSource batch, Vec3 eye, Vec3 source, Vec3 target,
                              SharedVfx.Profile profile, double age, double size, double alpha, long seed) {
        draw(STREAM, pose, batch, eye, source, target, profile, age, .52, size, alpha, seed);
    }

    public static void pressure(PoseStack pose, MultiBufferSource batch, Vec3 eye, Vec3 source,
                                SharedVfx.Profile profile, double age, double progress, double size, double alpha, long seed) {
        draw(WAVE, pose, batch, eye, source, source, profile, age, progress, size, alpha, seed);
    }

    public static void aura(PoseStack pose, MultiBufferSource batch, Vec3 eye, Vec3 source,
                            SharedVfx.Profile profile, double age, double size, double alpha, long seed) {
        draw(AURA, pose, batch, eye, source, source, profile, age, .5, size, alpha, seed);
    }

    static void rift(PoseStack pose, MultiBufferSource batch, Vec3 eye, Vec3 source, Vec3 target,
                     SharedVfx.Profile profile, double age, double progress, double size, double alpha, long seed) {
        draw(RIFT, pose, batch, eye, source, target, profile, age, progress, size, alpha, seed);
    }

    static void slash(ResourceLocation id, PoseStack pose, MultiBufferSource batch, Vec3 eye, Vec3 source, Vec3 target,
                      SharedVfx.Profile profile, double age, double progress, double size, double alpha, long seed) {
        draw(id, pose, batch, eye, source, target, profile, age, progress, size, alpha, seed);
    }

    static void lightning(PoseStack pose, MultiBufferSource batch, Vec3 eye, Vec3 source, Vec3 target,
                          SharedVfx.Profile profile, double age, double size, double alpha, long seed) {
        draw(LIGHTNING, pose, batch, eye, source, target, profile, age, .35, size, alpha, seed);
    }

    public static void flash(PoseStack pose, MultiBufferSource batch, Vec3 eye, Vec3 at, SharedVfx.Profile profile,
                             double size, double alpha) {
        if (ShaderPackState.shadowPass() || size <= 0 || alpha <= .005) return;
        var type = VfxMaterialRegistry.EMISSIVE_MASK.type(SharedVfxArt.texture(SharedVfxArt.MOTION), VertexFormat.Mode.QUADS);
        CinematicMaterials.mistCard(batch.getBuffer(type), pose, at, eye, size, size, 0,
                SharedVfxArt.color(profile.core, alpha), CinematicMaterials.emissiveLight(), SharedVfxArt.Uv.motion(14));
    }

    public static void trail(PoseStack pose, MultiBufferSource batch, Vec3 eye, Vec3 from, Vec3 to,
                             SharedVfx.Profile profile, double size, double alpha) {
        if (ShaderPackState.shadowPass() || from.distanceToSqr(to) > 32 * 32) return;
        var type = profile.material.type(SharedVfxArt.texture(profile.texture("trail")), VertexFormat.Mode.QUADS);
        CinematicMaterials.ribbon(batch.getBuffer(type), pose, from, to, eye, size * .09, size,
                0, 1, SharedVfxArt.color(profile.edge, 0), SharedVfxArt.color(profile.core, alpha),
                profile.material.light(CinematicMaterials.emissiveLight()));
    }

    public static void projectileTrail(PoseStack pose, MultiBufferSource batch, Entity entity, float partial,
                                       Vec3 eye, Vec3 center, SharedVfx.Profile profile, double size) {
        var path = PROJECTILES.get(entity);
        if (ShaderPackState.shadowPass() || path == null || path.size() < 2) return;
        long tick = entity.level().getGameTime();
        double now = tick - 1 + partial;
        var world = entity.getPosition(partial);
        var type = profile.material.type(SharedVfxArt.texture(profile.texture("trail")), VertexFormat.Mode.QUADS);
        var out = batch.getBuffer(type);
        int light = profile.material.light(CinematicMaterials.emissiveLight());
        Vec3 previous = null;
        double taper = 0;
        for (var sample : path) {
            if (sample.tick > now) break;
            var point = sample.at.subtract(world).add(center);
            double next = Math.clamp(1 - (now - sample.tick) / 7, 0, 1);
            if (previous != null && point.distanceToSqr(previous) <= 256)
                CinematicMaterials.ribbon(out, pose, previous, point, eye, size * taper, size * next,
                        (float) taper, (float) next, SharedVfxArt.color(profile.edge, taper * .62),
                        SharedVfxArt.color(profile.core, next * .71), light);
            previous = point;
            taper = next;
        }
        if (previous != null && previous.distanceToSqr(center) <= 256)
            CinematicMaterials.ribbon(out, pose, previous, center, eye, size * taper, size, (float) taper, 1,
                    SharedVfxArt.color(profile.edge, taper * .62), SharedVfxArt.color(profile.core, .71), light);
    }

    static boolean cue(ClientLevel level, String effect, UUID owner, long serial, long start, Vec3 at,
                       int duration, double size, SharedVfx.Contact hit, boolean terrain) {
        return cue(level, effect, owner, serial, start, at, duration, size, hit, terrain, null);
    }

    public static boolean cue(ClientLevel level, String effect, UUID owner, long serial, long start, Vec3 at,
                              int duration, double size, SharedVfx.Contact hit, boolean terrain, SharedVfx.Profile profile) {
        var id = SharedVfx.id(effect);
        var definition = VfxRegistry.get(id);
        if (definition == null) return false;
        var options = new SharedVfx.Options(null, hit, SharedVfx.Playback.ONCE, duration,
                Math.clamp(size / definition.shared().size(), .005, 16), 0, null, SharedVfx.Envelope.DEFAULT,
                SharedVfx.Lod.AUTO, null, false, terrain, false, profile);
        return SharedVfx.update(level, new VfxDirector.Key(id, owner, serial), 0, start,
                serial ^ owner.getLeastSignificantBits(), new VfxAttachment.World(at), options);
    }

    static void transfer(ClientLevel level, Entity target, long tick, Vec3 source) {
        var options = new SharedVfx.Options(new VfxAttachment.Actor(target, new Vec3(0, target.getBbHeight() * .53, 0)),
                null, SharedVfx.Playback.ONCE, 20, .68, 48, null,
                SharedVfx.Envelope.DEFAULT, SharedVfx.Lod.AUTO, null, false, false, false, SharedVfx.Profile.DESTRUCTION);
        var owner = target.getUUID();
        SharedVfx.update(level, new VfxDirector.Key(STREAM, owner, tick), 0, tick,
                tick ^ owner.getLeastSignificantBits(), new VfxAttachment.World(source), options);
    }

    static UUID owner(ClientLevel level, int entityId) {
        var entity = level.getEntity(entityId);
        return entity == null ? new UUID(0x434f4d4241545646L, Integer.toUnsignedLong(entityId)) : entity.getUUID();
    }

    static void impact(ClientLevel level, UUID owner, long serial, long tick, Vec3 at, Vec3 normal,
                       boolean block, double size, double force, SharedVfx.Profile profile) {
        if (!SharedVfx.finite(at) || !SharedVfx.finite(normal) || normal.lengthSqr() < .0001) return;
        var outward = normal.normalize();
        var surface = block ? level.getBlockState(net.minecraft.core.BlockPos.containing(at.subtract(outward.scale(.045)))) : null;
        cue(level, "impact", owner, serial, tick, at, 13, size,
                new SharedVfx.Contact(at, outward, surface, force), false, profile);
    }

    private static void draw(ResourceLocation id, PoseStack pose, MultiBufferSource batch, Vec3 eye, Vec3 source, Vec3 target,
                             SharedVfx.Profile profile, double age, double phase, double size, double alpha, long seed) {
        if (ShaderPackState.shadowPass() || alpha <= .005 || size <= .001) return;
        var definition = VfxRegistry.get(id);
        if (definition == null || definition.shared() == null) return;
        SharedVfxRender.posed(batch, pose, eye, CinematicMaterials.emissiveLight(), definition, profile,
                source, target, FORWARD, Math.max(0, age), Math.clamp(phase, 0, 1), size, alpha, seed);
    }

    private BossCombatVfx() {}
}

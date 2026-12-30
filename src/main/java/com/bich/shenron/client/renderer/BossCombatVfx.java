package com.bich.shenron.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** Shared art sampled at an existing boss timeline. Points and eye use the caller's pose space. */
public final class BossCombatVfx {
    private static final ResourceLocation BEAM = SharedVfx.id("beam");
    private static final ResourceLocation ORB = SharedVfx.id("orb");
    private static final ResourceLocation STREAM = SharedVfx.id("stream");
    private static final ResourceLocation WAVE = SharedVfx.id("shockwave");
    private static final ResourceLocation AURA = SharedVfx.id("aura");
    private static final ResourceLocation RIFT = SharedVfx.id("space_rift");
    private static final ResourceLocation LIGHTNING = SharedVfx.id("lightning");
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
        SharedVfxRender.pose(SharedVfx.Kind.IMPACT, profile, eye, at, at, 0, size, alpha, at.hashCode());
    }

    public static void trail(PoseStack pose, MultiBufferSource batch, Vec3 eye, Vec3 from, Vec3 to,
                             SharedVfx.Profile profile, double size, double alpha) {
        SharedVfxRender.pose(SharedVfx.Kind.STREAM, profile, eye, from, to, 0, size, alpha, from.hashCode());
    }

    public static void projectileTrail(PoseStack pose, MultiBufferSource batch, Entity entity, float partial,
                                       Vec3 eye, Vec3 center, SharedVfx.Profile profile, double size) {
        if (entity.level() instanceof ClientLevel level && entity.isAlive() && CinematicRenderPipeline.mainView())
            PhotonSkillVfx.trail(level, entity.getUUID(), entity.getPosition(partial).add(center), 7,
                    (float) size, SharedVfxArt.texture(profile.texture("trail")).getPath());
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
        SharedVfxRender.pose(definition.shared().kind(), profile, eye, source, target,
                Math.clamp(phase, 0, 1), size, alpha, seed);
    }

    private BossCombatVfx() {}
}

package com.bich.shenron.client.renderer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;

import static com.bich.shenron.client.renderer.PhotonSkillRuntime.Mode;
import static com.bich.shenron.client.renderer.SharedVfxArt.texture;

/** Adapts existing pose callbacks to bounded, tick-owned Photon submissions. */
final class SharedVfxRender {
    private record Socket(SharedVfx.Kind kind, SharedVfx.Profile profile, long seed) {}
    private record Sample(Vec3 from, Vec3 to, double progress, double size, double alpha, long tick) {}
    private static final LinkedHashMap<Socket, Sample> samples = new LinkedHashMap<>();

    static void pose(SharedVfx.Kind kind, SharedVfx.Profile profile, Vec3 eye, Vec3 source, Vec3 target,
                     double progress, double size, double alpha, long seed) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || !CinematicRenderPipeline.mainView() || ShaderPackState.shadowPass()) return;
        var offset = mc.gameRenderer.getMainCamera().getPosition().subtract(eye);
        var key = new Socket(kind, profile, seed);
        if (samples.size() >= 192 && !samples.containsKey(key)) return;
        samples.put(key, new Sample(source.add(offset), target.add(offset), progress, size, alpha, mc.level.getGameTime()));
    }

    static void clear() { samples.clear(); }

    static void flush(ClientLevel level) {
        samples.entrySet().removeIf(entry -> {
            var s = entry.getValue();
            if (level.getGameTime() - s.tick > 2) return true;
            var k = entry.getKey();
            submit(k, k.kind, k.profile, null, k.profile.core, s.from, s.to, s.progress, s.size, s.alpha, k.seed, true);
            return false;
        });
    }

    static void submit(ClientLevel level, VfxDirector.Instance i, VfxDefinition d, long age) {
        if (GuardianReferenceVfx.look(i.key.effect().getPath()) != null) return;
        var state = i.shared;
        if (!state.ready) return;
        var preset = d.shared();
        var profile = state.profile(preset);
        double progress = state.progress(d, age);
        double power = state.intensity(d, age) * i.release(level.getGameTime());
        double size = state.size(preset);
        var source = i.current.position();
        var end = state.end;
        if (preset.library() != null) {
            library(level, i, preset.library(), source, end, size, progress, power);
            return;
        }
        if (preset.kind() == SharedVfx.Kind.ORB) {
            source = SharedVfxState.orbPosition(source, end, progress);
            if (source.distanceToSqr(i.current.position()) > .001 && VfxRenderBackend.detail(source)
                    && state.options.lod() != SharedVfx.Lod.LOW && power > .04)
                PhotonSkillVfx.trail(level, i.key, source, 9, (float) size * .45f,
                        texture(profile.texture("trail")).getPath());
        }
        submit(i.key, preset.kind(), profile, state.options.material(), SharedVfxArt.rgb(state.options.rgb(), profile.core),
                source, end, progress, size, power, i.seed, state.options.lod() != SharedVfx.Lod.LOW);
    }

    private static void submit(Object key, SharedVfx.Kind kind, SharedVfx.Profile profile, VfxMaterialRegistry material,
                               int rgb, Vec3 at, Vec3 end, double progress, double size, double alpha, long seed,
                               boolean detail) {
        Mode mode = switch (kind) {
            case BEAM, LIGHTNING, STREAM -> Mode.BEAM;
            case SHOCKWAVE, RADIAL_SLASH -> Mode.GROUND;
            default -> Mode.SPRITE;
        };
        ResourceLocation map = material != null ? material.texture : texture(switch (kind) {
            case BEAM -> SharedVfxArt.BEAM;
            case LIGHTNING -> SharedVfxArt.BOLT;
            case STREAM -> profile.texture("trail");
            case ORB -> profile.texture("core");
            case AURA -> profile.texture("flow");
            case SHOCKWAVE -> "particle/area_curse_shockwave";
            case SLASH -> "particle/abyss_slash_glow";
            case AERIAL_SLASH -> "particle/abyss_slash_ribbon";
            case CROSS_SLASH -> "vfx/skills/barrage_impact";
            case RADIAL_SLASH -> "vfx/skills/awakening_shock";
            case PORTAL_RIM -> SharedVfxArt.VEIL;
            case PORTAL_SURFACE -> SharedVfxArt.SURFACE;
            case RIFT -> "vfx/skills/boss_rift";
            case IMPACT -> "particle/sky_laser_impact";
            case DEBRIS, SMOKE -> "particle/abyss_mist_1";
            case LIBRARY -> throw new IllegalArgumentException("Library effects use their authored layers");
        });
        if (kind == SharedVfx.Kind.SHOCKWAVE || kind == SharedVfx.Kind.RADIAL_SLASH)
            size *= .06 + .94 * SharedVfx.Easing.EASE_OUT.apply(progress);
        if (mode != Mode.BEAM) end = at;
        VfxRenderBackend.show(key, 0, mode, map, at, end, size, rgb, alpha, seed, mode != Mode.SPRITE);
        if (detail && (kind == SharedVfx.Kind.AURA || kind == SharedVfx.Kind.ORB) && VfxRenderBackend.detail(at))
            VfxRenderBackend.show(key, 1, Mode.SPRITE, VfxMaterialRegistry.ENERGY_GLOW.texture, at, at,
                    size * 1.38, profile.edge, alpha * .37, seed, false);
    }

    private static void library(ClientLevel level, VfxDirector.Instance instance, VfxLibrary.Effect effect,
                                Vec3 source, Vec3 end, double radius, double progress, double power) {
        var options = instance.shared.options;
        var palette = options.profile() == null ? effect.palette()
                : new VfxLibrary.Palette(options.profile().coreColor(), options.profile().edgeColor());
        boolean detail = options.lod() != SharedVfx.Lod.LOW && VfxRenderBackend.detail(source);
        int index = 0;
        for (var layer : effect.layers()) {
            int slot = ++index;
            boolean persistentLastLayer = instance.shared.continuous() && layer.until() == 1;
            if (progress < layer.from() || progress >= layer.until() && !persistentLastLayer
                    || layer.detail() && !detail) continue;
            double time = Math.clamp((progress - layer.from()) / (layer.until() - layer.from()), 0, 1);
            var delta = layer.offset().add(layer.travel().scale(time)).scale(radius);
            var at = instance.current.transform(delta);
            int rgb = SharedVfxArt.rgb(options.rgb(), layer.accent() ? palette.edge() : palette.core());
            double alpha = power * layer.opacity();
            if (layer.detail() && options.lod() == SharedVfx.Lod.MEDIUM) alpha *= .7;
            double size = radius * net.minecraft.util.Mth.lerp(time, layer.startSize(), layer.endSize());
            var material = options.material() == null || layer.accent() ? layer.material()
                    : layer.material().withMap(options.material().texture);
            var key = new PhotonSkillRuntime.Slot(instance.key, slot);
            Vec3 axis = end.subtract(source);
            if (axis.lengthSqr() < 1e-8)
                axis = Vec3.directionFromRotation(0, instance.current.yaw());
            if (layer.shape() == VfxLibrary.Shape.TRAIL) {
                VfxRenderBackend.libraryTrail(level, key, material, at, size, rgb, alpha, instance.seed ^ slot);
            } else {
                VfxRenderBackend.library(key, layer, material, at, end, axis, instance.current.up(), size, rgb, alpha, time,
                        instance.seed ^ slot, options.distortion());
            }
        }
    }

    private SharedVfxRender() {}
}

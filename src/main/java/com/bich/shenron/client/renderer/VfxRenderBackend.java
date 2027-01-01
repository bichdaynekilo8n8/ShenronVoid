package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.HashSet;
import java.util.Set;

import static com.bich.shenron.client.renderer.PhotonSkillRuntime.Mode;

/** One submission per client tick. Photon owns rendering, interpolation and shader passes. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
final class VfxRenderBackend {
    private static final Set<ResourceLocation> failed = new HashSet<>();
    private static Frustum frustum;
    private static ClientLevel world;
    private static Vec3 eye;
    private static int submitted;
    private static long animationAge;

    @SubscribeEvent
    public static void view(RenderLevelStageEvent event) {
        if (CinematicRenderPipeline.translucent(event)) GuardianReferenceVfx.render(event);
        if (CinematicRenderPipeline.opaque(event) && !ShaderPackState.shadowPass()) {
            frustum = event.getFrustum();
            for (var i : VfxDirector.instances(Minecraft.getInstance().level)) {
                if (i.channel == null || i.frame == null || i.phase == VfxTimeline.Phase.PREPARATION) continue;
                var f = i.frame;
                var axis = f.end().subtract(f.origin());
                if (axis.lengthSqr() < 1e-8) continue;
                // column_box.obj is authored on +Z. Match the server square, including roll.
                var forward = axis.normalize();
                var side = forward.cross(Math.abs(forward.y) > .99 ? new Vec3(1, 0, 0) : SkillMeshes.UP).normalize();
                var up = side.cross(forward).normalize();
                var rotation = new org.joml.Quaternionf().lookAlong(forward.reverse().toVector3f(), up.toVector3f()).conjugate();
                double opacity = f.firing() ? .34 : f.locked() ? .42 : .19;
                if (i.phase == VfxTimeline.Phase.AFTERMATH) {
                    var d = VfxRegistry.get(i.key.effect());
                    if (d == null) continue;
                    opacity *= ShenronVisualBudget.envelope(f.age(), d.duration(), d.fadeIn(), d.fadeOut());
                }
                SovereignAssetRenderer.submitRotated(i.volume, i.key, f.origin(), rotation,
                        f.radius(), f.radius(), axis.length(), opacity, SkillMeshes.Priority.CUE,
                        f.origin().distanceTo(event.getCamera().getPosition()));
            }
        }
    }

    static boolean visible(Vec3 a, Vec3 b, double radius) {
        if (world == null || !SharedVfx.finite(a) || !SharedVfx.finite(b) || !Double.isFinite(radius)) return false;
        var bounds = new AABB(a, b).inflate(radius);
        return bounds.distanceToSqr(eye) <= 128 * 128 && (frustum == null || frustum.isVisible(bounds));
    }

    static boolean detail(Vec3 point) {
        double range = ShenronVisualBudget.detailRange();
        return point.distanceToSqr(eye) < range * range && Minecraft.getInstance().options.particles().get().getId() < 2;
    }

    static void tick(ClientLevel level, Iterable<VfxDirector.Instance> instances) {
        long start = System.nanoTime();
        world = level;
        eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        submitted = 0;
        int visible = 0;
        for (var i : instances) {
            if (i.current == null) continue;
            var definition = VfxRegistry.get(i.key.effect());
            if (definition == null) continue;
            int before = submitted;
            animationAge = i.channel != null ? i.frame.age() : level.getGameTime() - i.start;
            if (i.channel != null) channel(i, definition);
            else {
                long age = level.getGameTime() - i.start;
                if (age < 0) continue;
                if (i.shared != null) SharedVfxRender.submit(level, i, definition, age);
                else layers(i, definition, age);
            }
            if (submitted > before) visible++;
        }
        animationAge = level.getGameTime();
        SharedVfxRender.flush(level);
        CinematicLights.submit(level);
        PhotonSkillRuntime.finish(level);
        long elapsed = System.nanoTime() - start;
        if (VfxBenchmark.measuring()) VfxBenchmark.sample(elapsed, submitted);
        if (SharedVfxPreview.measuring()) SharedVfxPreview.stats(visible, submitted, elapsed);
    }

    private static void channel(VfxDirector.Instance i, VfxDefinition d) {
        var c = d.channel();
        var f = i.frame;
        double radius = f.radius();
        if (!visible(f.origin(), f.end(), radius * 2)) return;
        double power = Math.clamp(f.age() / (double) Math.max(1, c.timeline().release()), 0, 1);
        double fade = ShenronVisualBudget.envelope(f.age(), d.duration(), d.fadeIn(), d.fadeOut());
        boolean fire = f.firing();
        // Server origin and clipped end are immutable. Bone motion affects only the charge.
        if (i.phase != VfxTimeline.Phase.PREPARATION && f.origin().distanceToSqr(f.end()) > .0001) {
            show(i.key, 0, Mode.BEAM, fire ? c.beam() : c.warning(), f.origin(), f.end(), radius,
                    fire ? 0xd5e2fa : f.locked() ? 0xe8f0ff : 0x899bbb,
                    fire ? fade : f.locked() ? .83 : .42, i.seed, true);
            double strike = fire ? 1 - Math.floorMod(f.age() - c.timeline().release(), c.timeline().interval())
                    / (double) c.timeline().interval() : .36;
            show(i.key, 1, Mode.SPRITE, c.contact(), f.end(), f.end(), radius * (1 + strike * .28),
                    fire ? 0xedf7ff : 0xa9bddb, fade * (.36 + .51 * strike), i.seed, true);
        }
        var at = i.current.position();
        double pulse = .8 + .2 * Math.sin(f.age() * (.31 + power * .07));
        if (!fire) {
            double shell = .26 + 1.2 * Math.sin(Math.PI * power);
            show(i.key, 2, Mode.SPRITE, c.charge(), at, at, shell, 0xa2b3d1, fade * pulse, i.seed, false);
            show(i.key, 4, Mode.SPRITE, SharedVfxArt.texture("vfx/skills/beam_core"), at, at,
                    .24 + .56 * power, 0xf7fcff, fade * (.58 + power * .34), i.seed, true);
            if (detail(at)) {
                Vec3 axis = f.end().subtract(f.origin()).normalize();
                Vec3 side = axis.cross(SkillMeshes.UP).normalize();
                for (int j = -1; j <= 1; j += 2) {
                    Vec3 intake = at.add(side.scale(j * shell)).subtract(axis.scale(shell * .8));
                    show(i.key, 6 + j, Mode.BEAM, c.beam(), intake, at, .095 + power * .1,
                            0xa5bbdf, fade * pulse * .66, i.seed, false);
                }
            }
        } else {
            show(i.key, 2, Mode.SPRITE, c.contact(), at, at, radius * 1.2, 0xeef7ff, fade * .84, i.seed, false);
            show(i.key, 3, Mode.BEAM, SharedVfxArt.texture(SharedVfxArt.BEAM), f.origin(), f.end(),
                    radius * .33, 0xffffff, fade * .9, i.seed, true);
            if (detail(at))
                show(i.key, 4, Mode.BEAM, c.beam(), f.origin(), f.end(),
                        radius * .62, 0xaac1e8, fade * pulse * .52, i.seed, false);
        }
    }

    private static void layers(VfxDirector.Instance i, VfxDefinition d, long age) {
        int index = 0;
        for (var layer : d.layers()) {
            index++;
            double opacity = d.opacity(layer, age) * i.release(world.getGameTime()) * (layer.tint() >>> 24) / 255.;
            if (opacity <= .004) continue;
            Vec3 from = i.current.transform(layer.offset());
            Vec3 to = i.current.transform(layer.offset().add(layer.span()));
            if (layer.priority() == SkillMeshes.Priority.DECORATION && !detail(from)) continue;
            var mode = switch (layer.shape()) {
                case RIBBON, LASER -> Mode.BEAM;
                default -> Mode.SPRITE;
            };
            show(i.key, index, mode, layer.material().texture, from, to, layer.size(), layer.tint(),
                    opacity, i.seed, layer.priority() == SkillMeshes.Priority.CUE);
        }
    }

    static void show(Object owner, int slot, Mode mode, ResourceLocation texture, Vec3 from, Vec3 to,
                     double size, int tint, double opacity, long seed, boolean cue) {
        if (!(size > 0 && size <= 256 && opacity > .004) || !visible(from, to, size * 1.5)
                || failed.contains(texture) || mode == Mode.BEAM && from.distanceToSqr(to) < .000001) return;
        if (ShenronVisualBudget.reducedFlash()) opacity = Math.min(cue ? .64 : .36, opacity);
        try {
            if (PhotonSkillRuntime.show(world, new PhotonSkillRuntime.Slot(owner, slot), mode, texture, from, to,
                    (float) size, SharedVfxArt.color(tint, opacity), seed ^ slot, cue, animationAge)) submitted++;
        } catch (LinkageError | RuntimeException failure) {
            if (failed.add(texture)) ShenronMod.LOGGER.warn("Disabled Photon material {} until reload", texture, failure);
        }
    }

    static void library(PhotonSkillRuntime.Slot key, VfxLibrary.Layer layer, VfxLibrary.Material material,
                        Vec3 at, Vec3 end, Vec3 axis, Vec3 up, double size, int tint, double opacity, double progress,
                        long seed, boolean distortion) {
        boolean segment = layer.shape() == VfxLibrary.Shape.BEAM || layer.shape() == VfxLibrary.Shape.LINK;
        if (!segment) end = at;
        if (segment && at.distanceToSqr(end) < 1e-8 || failed.contains(material.map())
                || !(size > 0 && size <= 256 && opacity > .004) || !visible(at, end, size * 2)) return;
        int color = libraryColor(tint, opacity);
        try {
            if (PhotonSkillRuntime.showLibrary(world, key, layer, material, at, end, axis, up, (float) size,
                    color, seed, animationAge, progress, distortion)) submitted++;
        } catch (RuntimeException | LinkageError failure) {
            if (failed.add(material.map())) ShenronMod.LOGGER.warn("Disabled library material {} until reload", material.map(), failure);
        }
    }

    static void libraryTrail(ClientLevel level, PhotonSkillRuntime.Slot key, VfxLibrary.Material material,
                             Vec3 at, double width, int tint, double opacity, long seed) {
        if (failed.contains(material.map()) || !(width > 0 && width <= 32 && opacity > .004)
                || !visible(at, at, width * 2)) return;
        try {
            if (PhotonSkillRuntime.trail(level, key, at, 9, (float) width, material.map(), material,
                    libraryColor(tint, opacity), seed)) submitted++;
        } catch (RuntimeException | LinkageError failure) {
            if (failed.add(material.map())) ShenronMod.LOGGER.warn("Disabled library trail {} until reload", material.map(), failure);
        }
    }

    private static int libraryColor(int tint, double opacity) {
        return SharedVfxArt.color(tint, Math.min(ShenronVisualBudget.reducedFlash() ? .48 : 1, opacity));
    }

    static void stop(Object owner) {
        PhotonSkillRuntime.retire(owner);
        SharedVfxArt.stop(owner);
    }

    static void release() {
        failed.clear();
        frustum = null;
        world = null;
        SharedVfxRender.clear();
        SharedVfxArt.clear();
        PhotonSkillRuntime.clear();
        PhotonRenderPolicy.clear();
    }

    private VfxRenderBackend() {}
}

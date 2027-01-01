package com.bich.shenron.client.renderer;

import com.lowdragmc.lowdraglib2.math.GradientColor;
import com.lowdragmc.photon.client.fx.FXData;
import com.lowdragmc.photon.client.gameobject.emitter.Emitter;
import com.lowdragmc.photon.client.gameobject.emitter.beam.BeamConfig;
import com.lowdragmc.photon.client.gameobject.emitter.beam.BeamEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleRendererSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.Sphere;
import org.joml.Vector3f;
import org.joml.Vector4f;
import com.lowdragmc.photon.client.fx.FXRuntime;
import com.lowdragmc.photon.client.gameobject.emitter.trail.TrailConfig;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.IMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import org.joml.Quaternionf;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.Constant;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.Gradient;
import com.lowdragmc.photon.client.gameobject.emitter.trail.TrailEmitter;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Client-thread leases. Only stationary local-space sprites and beams can be reused. */
final class PhotonSkillRuntime {
    private static final class Trail {
        final FXRuntime runtime;
        final TrailEmitter emitter;
        final Constant frame, width;
        final VfxLibrary.Material recipe;
        final ResourceLocation texture;
        final Vector4f tint = new Vector4f();
        final Vector3f position = new Vector3f();
        Vec3 point;
        long seen;

        Trail(FXRuntime runtime, TrailEmitter emitter, Constant frame, Constant width, VfxLibrary.Material recipe,
              ResourceLocation texture) {
            this.runtime = runtime;
            this.emitter = emitter;
            this.frame = frame;
            this.width = width;
            this.recipe = recipe;
            this.texture = texture;
        }
    }

    private static final Map<Object, Trail> trails = new HashMap<>();
    private static ClientLevel world;

    enum Mode { BEAM, SPRITE, GROUND, MODEL }
    private record Material(Mode mode, ResourceLocation texture, VfxLibrary.Material recipe,
                            ResourceLocation model, boolean sceneDepth, boolean sceneColor) {}
    record Slot(Object owner, int layer) {}
    private static final Map<Slot, Lease> active = new HashMap<>();
    private static final ArrayDeque<Lease> pool = new ArrayDeque<>();
    private static final Map<ResourceLocation, MeshData> models = new HashMap<>();

    private static final class Lease {
        final Material material;
        final FXRuntime runtime;
        final Emitter emitter;
        final BeamConfig beam;
        final IMaterial shader;
        final Constant width = new Constant(1);
        final Constant frame = new Constant(0);
        final Vector3f position = new Vector3f(), scale = new Vector3f(), direction = new Vector3f(), normal = new Vector3f();
        final Vector4f tint = new Vector4f();
        final Quaternionf rotation = new Quaternionf();
        long seen;
        boolean critical;

        Lease(Material material) {
            this.material = material;
            if (material.recipe == null) {
                var texture = new TextureMaterial(material.texture);
                texture.setDiscardThreshold(.004f);
                shader = texture;
            } else shader = PhotonLibraryMaterial.create(material.recipe, material.sceneDepth, material.sceneColor);
            if (material.mode == Mode.BEAM) {
                beam = new BeamConfig();
                beam.setLooping(true);
                beam.setWidth(width);
                PhotonRenderPolicy.install(beam.renderer, shader, false, false, BlendMode.Preset.ALPHA);
                emitter = new BeamEmitter(beam);
            } else {
                beam = null;
                var particle = new ParticleEmitter();
                var config = particle.config;
                config.setLooping(true);
                config.setParallelUpdate(false);
                config.setMaxParticles(1);
                config.setStartLifetime(new Constant(200));
                config.setStartSpeed(new Constant(0));
                config.setStartSize(new NumberFunction3(1, 1, 1));
                config.emission.setEmissionRate(new Constant(1));
                config.emission.setDistanceRate(new Constant(0));
                var point = new Sphere();
                point.setRadius(0);
                config.shape.setShape(point);
                config.physics.setHasCollision(false);
                if (material.mode == Mode.GROUND)
                    config.renderer.setRenderMode(ParticleRendererSetting.Mode.Horizontal);
                if (material.mode == Mode.MODEL) {
                    config.renderer.setRenderMode(ParticleRendererSetting.Mode.Model);
                    config.renderer.setModel(models.computeIfAbsent(material.model, id -> new MeshData(new ObjModelSource(id))));
                    config.renderer.setShade(false);
                }
                PhotonRenderPolicy.install(config.renderer, shader, false, false, BlendMode.Preset.ALPHA);
                emitter = particle;
            }
            var animation = beam != null ? beam.uvAnimation : ((ParticleEmitter) emitter).config.uvAnimation;
            if (material.recipe == null ? VfxRegistry.flipbook(material.texture) : material.recipe.has(VfxLibrary.Feature.FLIPBOOK)) {
                animation.setEnable(true);
                animation.setTiles(new org.joml.Vector2i(4, 1));
                animation.setFrameOverTime(frame);
            }
            runtime = new FXRuntime(new FXData(List.of(emitter)));
        }

        void place(Vec3 from, Vec3 to, Vec3 axis, Vec3 up, float size, int argb, long age, double progress, double roll) {
            if (shader instanceof KilaMaterial kila && kila.dissolve.isEnable())
                kila.dissolve.progress.value = (float) progress;
            frame.setNumber(SkillMeshes.atlasFrame(age));
            emitter.transform().position(position.set((float)from.x, (float)from.y, (float)from.z));
            if (beam != null) {
                beam.getEnd().set((float)(to.x - from.x), (float)(to.y - from.y), (float)(to.z - from.z));
                width.setNumber(size);
            } else {
                float length = to.distanceToSqr(from) > 1e-8 ? (float) from.distanceTo(to) : size;
                emitter.transform().localScale(scale.set(size, size, material.model != null ? length : size));
                if (material.mode == Mode.MODEL) {
                    direction.set((float)axis.x, (float)axis.y, (float)axis.z).normalize();
                    normal.set((float)up.x, (float)up.y, (float)up.z);
                    rotation.identity();
                    if (normal.lengthSquared() > 1e-8f && Math.abs(direction.dot(normal)) < .999999)
                        rotation.lookAlong(direction.negate(), normal).conjugate();
                    else rotation.rotationTo(0, 0, 1, direction.x, direction.y, direction.z);
                    emitter.transform().rotation(rotation.rotateZ((float) roll));
                }
            }
            emitter.setRGBAColor(tint.set((argb >> 16 & 255) / 255f, (argb >> 8 & 255) / 255f,
                    (argb & 255) / 255f, (argb >>> 24) / 255f));
            emitter.setSelfVisible(true);
            seen = world.getGameTime();
        }
    }

    private PhotonSkillRuntime() {}

    static boolean show(ClientLevel level, Slot key, Mode mode, ResourceLocation texture, Vec3 from, Vec3 to,
                     float size, int argb, long seed, boolean cue, long age) {
        return show(level, key, new Material(mode, texture, null, null, false, false),
                from, to, Vec3.ZERO, Vec3.ZERO, size, argb, seed, cue, false, age, 0, 0);
    }

    static boolean showLibrary(ClientLevel level, Slot key, VfxLibrary.Layer layer, VfxLibrary.Material recipe,
                               Vec3 from, Vec3 to, Vec3 axis, Vec3 up, float size, int argb, long seed, long age,
                               double progress, boolean distortion) {
        Mode mode = layer.shape() == VfxLibrary.Shape.LINK ? Mode.MODEL : Mode.valueOf(layer.shape().name());
        boolean scene = PhotonLibraryMaterial.canSampleScene();
        boolean depth = scene && recipe.has(VfxLibrary.Feature.SOFT);
        boolean color = scene && recipe.has(VfxLibrary.Feature.DISTORTION)
                && distortion && !ShenronVisualBudget.reducedFlash();
        var material = new Material(mode, recipe.map(), recipe, layer.model(), depth, color);
        double roll = ((seed >>> 40) / 16777216.0 + progress * layer.spin()) * Math.TAU;
        if (layer.spin() == 0) roll = 0;
        long frameAge = age + (seed & 7);
        return show(level, key, material, from, to, axis, up, size, argb, seed, !layer.detail(), layer.critical(), frameAge, progress, roll);
    }

    private static boolean show(ClientLevel level, Slot key, Material material, Vec3 from, Vec3 to, Vec3 axis, Vec3 up,
                                float size, int argb, long seed, boolean cue, boolean critical, long age, double progress, double roll) {
        bind(level);
        Lease lease = active.get(key);
        if (lease != null && (!lease.material.equals(material) || !lease.runtime.isValid() || lease.runtime.isFinished())) {
            PhotonRenderPolicy.destroy(lease.runtime);
            active.remove(key);
            lease = null;
        }
        if (lease != null) {
            lease.critical = critical;
            lease.place(from, to, axis, up, size, argb, age, progress, roll);
            return true;
        }
        for (var it = pool.iterator(); it.hasNext();) {
            Lease idle = it.next();
            if (idle.material.equals(material) && idle.runtime.isValid() && !idle.runtime.isFinished()) {
                it.remove();
                lease = idle;
                break;
            }
        }
        if (lease == null) {
            while (!pool.isEmpty() && !PhotonRenderPolicy.room(1, cue))
                PhotonRenderPolicy.destroy(pool.removeFirst().runtime);
            if (critical && !PhotonRenderPolicy.room(1, true)) {
                var entries = active.values().iterator();
                while (entries.hasNext()) {
                    var victim = entries.next();
                    if (victim.critical) continue;
                    entries.remove();
                    PhotonRenderPolicy.destroy(victim.runtime);
                    break;
                }
            }
            if (!PhotonRenderPolicy.room(1, cue)) return false;
            lease = new Lease(material);
            lease.place(from, to, axis, up, size, argb, age, progress, roll);
            PhotonRenderPolicy.emit(lease.runtime, level, seed, 1);
        } else lease.place(from, to, axis, up, size, argb, age, progress, roll);
        lease.critical = critical;
        active.put(key, lease);
        return true;
    }

    static void finish(ClientLevel level) {
        bind(level);
        long now = level.getGameTime();
        active.values().removeIf(lease -> {
            if (lease.seen == now) return false;
            lease.emitter.setSelfVisible(false);
            pool.addLast(lease);
            return true;
        });
        while (!pool.isEmpty() && (pool.size() > 8 || now - pool.getFirst().seen > 8
                || !PhotonRenderPolicy.room(1, false))) PhotonRenderPolicy.destroy(pool.removeFirst().runtime);
    }

    static void retire(Object owner) {
        stop(owner);
        trails.keySet().stream().filter(key -> key instanceof Slot slot && slot.owner.equals(owner))
                .toList().forEach(PhotonSkillRuntime::stop);
        active.entrySet().removeIf(entry -> {
            if (!entry.getKey().owner.equals(owner)) return false;
            PhotonRenderPolicy.destroy(entry.getValue().runtime);
            return true;
        });
    }

    static boolean trail(ClientLevel level, Object key, Vec3 at, int life, float width, String path) {
        var texture = ResourceLocation.fromNamespaceAndPath("shenronvoid", path);
        long seed = key instanceof VfxDirector.Key cast ? SharedVfx.seed(cast) : level.getGameTime() ^ at.hashCode();
        return trail(level, key, at, life, width, texture, null, 0xffffffff, seed);
    }

    static boolean trail(ClientLevel level, Object key, Vec3 at, int life, float width, ResourceLocation texture,
                         VfxLibrary.Material recipe, int argb, long seed) {
        bind(level);
        Trail trail = trails.get(key);
        if (trail != null && (!trail.texture.equals(texture) || !java.util.Objects.equals(trail.recipe, recipe)
                || !trail.runtime.isValid() || trail.runtime.isFinished()
                || trail.point.distanceToSqr(at) > 16 * 16)) {
            stop(key);
            trail = null;
        }
        if (trail == null) {
            if (!PhotonRenderPolicy.room(1, false)) return false;
            if (recipe == null && net.minecraft.client.Minecraft.getInstance().getResourceManager().getResource(texture).isEmpty())
                return false;
            var config = new TrailConfig();
            config.setLooping(true);
            config.setTime(life);
            var frame = new Constant(0);
            if (VfxRegistry.flipbook(texture)) {
                config.uvAnimation.setEnable(true);
                config.uvAnimation.setTiles(new org.joml.Vector2i(4, 1));
                config.uvAnimation.setFrameOverTime(frame);
            }
            config.setMinVertexDistance(.035F);
            var size = new Constant(width);
            config.setWidthOverTrail(size);
            config.setColorOverTrail(new Gradient(new GradientColor(0x00ffffff, 0xaaffffff)));
            config.renderer.setUseGPUInstance(false);
            var material = recipe == null ? new TextureMaterial(texture)
                    : PhotonLibraryMaterial.create(recipe, false, false);
            PhotonRenderPolicy.install(config.renderer, material, false, false,
                    BlendMode.Preset.ALPHA);
            var emitter = new TrailEmitter(config);
            var runtime = new FXRuntime(new FXData(List.of(emitter)));
            emitter.transform().position(at.toVector3f());
            PhotonRenderPolicy.emit(runtime, level, seed, 1);
            trail = new Trail(runtime, emitter, frame, size, recipe, texture);
            trails.put(key, trail);
        }
        trail.width.setNumber(width);
        trail.emitter.setRGBAColor(trail.tint.set((argb >> 16 & 255) / 255f, (argb >> 8 & 255) / 255f,
                (argb & 255) / 255f, (argb >>> 24) / 255f));
        trail.frame.setNumber(SkillMeshes.atlasFrame(level.getGameTime()));
        trail.emitter.transform().position(trail.position.set((float)at.x, (float)at.y, (float)at.z));
        trail.point = at;
        trail.seen = level.getGameTime();
        return true;
    }

    static void stop(Object key) {
        Trail stopped = trails.remove(key);
        if (stopped != null) PhotonRenderPolicy.destroy(stopped.runtime);
    }

    static void tick(ClientLevel level) {
        bind(level);
        if (level == null) return;
        long now = level.getGameTime();
        trails.values().removeIf(trail -> {
            if (now - trail.seen <= 1 && trail.runtime.isValid() && !trail.runtime.isFinished()) return false;
            PhotonRenderPolicy.destroy(trail.runtime);
            return true;
        });
    }

    private static void bind(ClientLevel level) {
        if (world == level) return;
        clear();
        world = level;
    }

    static void clear() {
        trails.values().forEach(trail -> PhotonRenderPolicy.destroy(trail.runtime));
        trails.clear();
        active.values().forEach(lease -> PhotonRenderPolicy.destroy(lease.runtime));
        pool.forEach(lease -> PhotonRenderPolicy.destroy(lease.runtime));
        active.clear();
        pool.clear();
        models.clear();
        world = null;
    }
}

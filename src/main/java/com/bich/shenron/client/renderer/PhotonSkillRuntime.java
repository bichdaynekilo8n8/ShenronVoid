package com.bich.shenron.client.renderer;

import com.lowdragmc.lowdraglib2.math.GradientColor;
import com.lowdragmc.photon.client.fx.FXData;
import com.lowdragmc.photon.client.fx.FXRuntime;
import com.lowdragmc.photon.client.gameobject.emitter.trail.TrailConfig;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.Constant;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.Gradient;
import com.lowdragmc.photon.client.gameobject.emitter.trail.TrailEmitter;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** One short-lived emitter per existing trail key, retained only while its mesh is submitted. */
final class PhotonSkillRuntime {
    private record Trail(FXRuntime runtime, TrailEmitter emitter, long seen) {}

    private static final Map<Object, Trail> trails = new HashMap<>();
    private static ClientLevel world;

    private PhotonSkillRuntime() {}

    static boolean trail(ClientLevel level, Object key, Vec3 at, int life, float width, String path) {
        bind(level);
        Trail trail = trails.get(key);
        if (trail == null) {
            if (trails.size() >= ShenronVisualBudget.skillLimit(SkillMeshes.Priority.BODY)) return false;
            var texture = ResourceLocation.fromNamespaceAndPath("shenronvoid", path);
            if (net.minecraft.client.Minecraft.getInstance().getResourceManager().getResource(texture).isEmpty())
                return false;
            var config = new TrailConfig();
            config.setLooping(true);
            config.setTime(life);
            config.setMinVertexDistance(.035F);
            config.setWidthOverTrail(new Constant(width));
            config.setColorOverTrail(new Gradient(new GradientColor(0x00ffffff, 0xaaffffff)));
            config.renderer.setUseGPUInstance(false);
            PhotonRenderPolicy.install(config.renderer, new TextureMaterial(texture), false, false,
                    BlendMode.Preset.ALPHA);
            var emitter = new TrailEmitter(config);
            var runtime = new FXRuntime(new FXData(List.of(emitter)));
            emitter.transform().position(at.toVector3f());
            try {
                runtime.emit(() -> level);
                PhotonRenderPolicy.attach(runtime);
            } catch (RuntimeException | LinkageError failure) {
                PhotonRenderPolicy.destroy(runtime);
                throw failure;
            }
            trail = new Trail(runtime, emitter, level.getGameTime());
        }
        trail.emitter.transform().position(at.toVector3f());
        trails.put(key, new Trail(trail.runtime, trail.emitter, level.getGameTime()));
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
        world = null;
    }
}

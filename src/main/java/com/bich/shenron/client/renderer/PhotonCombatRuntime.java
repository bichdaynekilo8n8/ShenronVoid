package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.renderer.CombatBursts.Cue;
import com.bich.shenron.client.renderer.BurstEmitter.Style;
import com.bich.shenron.client.renderer.BurstEmitter.Preset;
import com.lowdragmc.lowdraglib2.math.GradientColor;
import com.lowdragmc.photon.client.fx.FXData;
import com.lowdragmc.photon.client.fx.FXRuntime;
import com.lowdragmc.photon.client.gameobject.emitter.data.EmissionSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.Constant;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.RandomConstant;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.Gradient;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.Curve;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.ECBCurves;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.Circle;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.Cone;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.Sphere;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class PhotonCombatRuntime {
    private record Definition(String name, int count) {}

    private static final Map<Definition, FXData> definitions = new HashMap<>();

    private PhotonCombatRuntime() {}

    static Runnable play(ClientLevel level, Cue cue, Style style, Preset preset, int count,
                         Vec3 position, Vec3 axis) {
        return play(level, cue.name(), style, preset, count, position, axis);
    }

    static Runnable play(ClientLevel level, String name, Style style, Preset preset, int count,
                         Vec3 position, Vec3 axis) {
        FXData data = definitions.computeIfAbsent(new Definition(name, count), key -> create(name, style, count, preset));
        FXRuntime runtime = new FXRuntime(data.copy(false));
        runtime.root.transform().position(position.toVector3f());
        if (axis != null && Double.isFinite(axis.lengthSqr()) && axis.lengthSqr() > 1e-6) {
            var normal = axis.normalize().toVector3f();
            runtime.root.transform().rotation(new Quaternionf().rotationTo(0, 1, 0, normal.x, normal.y, normal.z));
        }
        try {
            runtime.emit(() -> level);
            PhotonRenderPolicy.attach(runtime);
        } catch (RuntimeException | LinkageError failure) {
            PhotonRenderPolicy.destroy(runtime);
            throw failure;
        }
        return () -> PhotonRenderPolicy.destroy(runtime);
    }

    static void reload() {
        definitions.clear();
    }

    private static FXData create(String name, Style style, int count, Preset preset) {
        var emitter = new ParticleEmitter();
        if (name.startsWith("GATEWAY_")) emitter.setName("Shenron Gateway " + name);
        var config = emitter.config;
        config.setDuration(1);
        config.setLooping(false);
        config.setParallelUpdate(false);
        config.setMaxParticles(count);
        config.setStartLifetime(new RandomConstant(style.ttl() * .6F, style.ttl()));
        config.setStartSpeed(new RandomConstant(style.speed() * .55F, style.speed()));
        var size = new RandomConstant(style.size() * .65F, style.size());
        config.setStartSize(new NumberFunction3(size, size, size));
        config.emission.setEmissionRate(new Constant(0));
        config.emission.setDistanceRate(new Constant(0));
        var burst = new EmissionSetting.Burst();
        burst.time = 0;
        burst.cycles = 1;
        burst.probability = 1;
        burst.setCount(new Constant(count));
        config.emission.setBursts(List.of(burst));
        switch (style.shape()) {
            case RING -> {
                var circle = new Circle();
                circle.setRadius(style.radius());
                circle.setRadiusThickness(.3F);
                config.shape.setShape(circle);
            }
            case CONE -> {
                var cone = new Cone();
                cone.setAngle(preset == null ? 26 : Math.round(preset.angle()));
                cone.setRadius(style.radius());
                config.shape.setShape(cone);
            }
            case SPHERE -> {
                var sphere = new Sphere();
                sphere.setRadius(style.radius());
                config.shape.setShape(sphere);
            }
        }
        config.physics.setHasCollision(style.texture().startsWith("fracture_") || preset != null && preset.collision());
        if (preset != null && preset.drag() >= 0) {
            config.physics.setFriction(new Constant(preset.drag()));
            config.physics.setCollidedFriction(new Constant(.38F));
            config.physics.setBounceChance(new Constant(preset.collision() ? .63F : 0));
            config.physics.setBounceRate(new Constant(.29F));
            var profile = preset.alpha()
                    ? new ECBCurves(0,.22F,.25F,.46F,.72F,.82F,1,1)
                    : new ECBCurves(0,.86F,.18F,1,.75F,.59F,1,.05F);
            var scaling = new Curve(.3F,1.57F,0,4,"age","scale",profile);
            config.sizeOverLifetime.setEnable(true);
            config.sizeOverLifetime.setSize(new NumberFunction3(scaling,scaling,scaling));
        }
        config.physics.setGravity(new Constant(style.gravity()));
        config.colorOverLifetime.setEnable(true);
        boolean smoke = preset == null
                ? style.texture().startsWith("abyss_mist_") || style.texture().startsWith("fracture_") && style.ttl() >= 20
                : preset.alpha();
        var gradient = new GradientColor(style.color(), style.fadeColor());
        if (smoke) {
            gradient.getAP().clear();
            gradient.addAlpha(0, 0);
            gradient.addAlpha(.19F, (style.color() >>> 24) / 255F);
            gradient.addAlpha(.52F, (style.color() >>> 24) / 330F);
            gradient.addAlpha(1, 0);
        }
        if (preset == null ? smoke : preset.noise() > 0) {
            config.noise.setEnable(true);
            config.noise.setFrequency(.27F);
            var sway = new Constant(preset == null ? .19F : preset.noise());
            config.noise.setPosition(new NumberFunction3(sway, new Constant(.078F), sway));
        }
        config.colorOverLifetime.setColor(new Gradient(gradient));

        if (style.texture().equals("odm/vapor")) {
            config.uvAnimation.setEnable(true);
            config.uvAnimation.setTiles(new org.joml.Vector2i(4, 1));
            config.uvAnimation.setFrameOverTime(new Curve(0, 3.99F, 0, 4, "age", "frame",
                    new ECBCurves(0, 0, 1, 1)));
        }
        if (name.equals("ODM_AIR") || name.equals("ODM_SPARK")) {
            config.renderer.setRenderMode(com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleRendererSetting.Mode.StretchedBillboard);
            config.renderer.setLengthScale(name.equals("ODM_AIR") ? 5 : 2.4F);
            config.renderer.setVelocityScale(3);
        }

        var texture = ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "textures/particle/" + style.texture() + ".png");
        var material = new TextureMaterial(texture);
        material.setDiscardThreshold(.008F);
        if (smoke) {
            material.getSoftParticles().setEnable(true);
            material.getSoftParticles().distance = .85F;
        }
        PhotonRenderPolicy.install(config.renderer, material, false, false,
                smoke ? BlendMode.Preset.ALPHA : BlendMode.Preset.ADDITIVE);
        config.renderer.getCull().setEnable(true);
        double extent = style.radius() + Math.abs(style.speed()) * style.ttl() + 2 + style.size();
        config.renderer.getCull().setCullBox(new AABB(-extent, -extent, -extent, extent, extent, extent));
        return new FXData(List.of(emitter));
    }
}

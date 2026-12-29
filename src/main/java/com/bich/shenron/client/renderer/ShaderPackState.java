package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import net.neoforged.fml.ModList;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Map;
import java.util.Optional;

/** Optional Iris API and the scoped sky phase exposed by the 1.21.1 pipeline. */
public final class ShaderPackState {
    public enum Backend { VANILLA, IRIS }

    private static final boolean IRIS_INSTALLED = ModList.get().isLoaded("iris");
    private static final MethodHandle ACTIVE = bindFlag("isShaderPackInUse");
    private static final MethodHandle SHADOW = bindFlag("isRenderingShadowPass");
    private static final SkyPhase SKY = SkyPhase.load();
    private static final MethodHandle SUN_PATH = bindSunPath();
    private static boolean faultReported;
    private static Backend lastBackend;
    private static Boolean lastNativeSky;

    private ShaderPackState() { }

    public static Backend backend() {
        return active() ? Backend.IRIS : Backend.VANILLA;
    }

    public static boolean active() { return query(ACTIVE); }
    public static boolean shadowPass() { return query(SHADOW); }

    private static boolean exposes(String owner, String method, Class<?>... args) {
        try {
            Class.forName(owner, false, ShaderPackState.class.getClassLoader()).getMethod(method, args);
            return true;
        } catch (ReflectiveOperationException | LinkageError ignored) {
            return false;
        }
    }

    static RenderContext.Capabilities capabilities(boolean pack) {
        return new RenderContext.Capabilities(ACTIVE != null, pack, SHADOW != null,
                exposes("net.caffeinemc.mods.sodium.client.SodiumClientMod", "getVersion"),
                com.bich.shenron.world.fracture.UnknownGateway.immersiveAvailable());
    }

    // Pipeline identity changes on an in-place pack reload even when the Iris API flag stays true.
    static Object pipelineIdentity() {
        if (SKY == null || !active()) return null;
        try {
            return (Object) SKY.pipeline.invokeExact();
        } catch (Throwable failure) {
            reportFailure(failure);
            return null;
        }
    }

    static void reportBackend() {
        Backend current = backend();
        if (lastBackend == current) return;
        lastBackend = current;
        lastNativeSky = null;
        ShenronMod.LOGGER.info("Shenron Void rendering: backend={}, sodium={}, Iris sky phase={}, shadow API={}",
                current, ModList.get().isLoaded("sodium"), SKY != null, SHADOW != null);
    }

    static boolean realmProfile() {
        if (SKY == null || !active()) return false;
        if (lastNativeSky != null) return lastNativeSky;
        try {
            var pack = ((Optional<?>) SKY.pack.invokeExact()).orElse(null);
            if (pack == null) return false;
            var dimensions = (Map<?, ?>) SKY.dimensionMap.invokeExact(pack);
            lastNativeSky = dimensions != null && "shenron_realm".equals(dimensions.get(SKY.realm));
            ShenronMod.LOGGER.info("Shenron Void Unknown Realm sky: {}",
                    lastNativeSky ? "native Iris dimension profile" : "depth-tested sky with buffered view fallback");
            return lastNativeSky;
        } catch (Throwable failure) {
            reportFailure(failure);
            return false;
        }
    }

    static void invalidateProfile() { lastNativeSky = null; }

    /** Returns true only when a dimension-specific native sky program can be selected. */
    static boolean nativeSky(Runnable draw) {
        if (SKY == null) return false;
        Object pipeline;
        Object previous;
        try {
            if (!realmProfile()) return false;
            pipeline = (Object) SKY.pipeline.invokeExact();
            if (pipeline == null) return false;
            previous = (Object) SKY.get.invokeExact(pipeline);
            SKY.set.invokeExact(pipeline, SKY.custom);
        } catch (Throwable failure) {
            reportFailure(failure);
            return false;
        }
        try {
            draw.run();
        } finally {
            try {
                SKY.set.invokeExact(pipeline, previous);
            } catch (Throwable failure) {
                reportFailure(failure);
            }
        }
        return true;
    }

    // Read only for the False Victory eclipse. An older Iris API keeps the vanilla path.
    private static MethodHandle bindSunPath() {
        if (SKY == null) return null;
        try {
            var pipeline = Class.forName("net.irisshaders.iris.pipeline.WorldRenderingPipeline");
            return MethodHandles.publicLookup().unreflect(pipeline.getMethod("getSunPathRotation"))
                    .asType(MethodType.methodType(float.class, Object.class));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            return null;
        }
    }

    static float eclipseTilt() {
        if (SUN_PATH == null || !active()) return 0;
        try {
            Object pipeline = SKY.pipeline.invokeExact();
            if (pipeline != null) return (float) Math.toRadians((float) SUN_PATH.invokeExact(pipeline));
        } catch (Throwable failure) {
            reportFailure(failure);
        }
        return 0;
    }

    private static MethodHandle bindFlag(String name) {
        if (!IRIS_INSTALLED) return null;
        try {
            var api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            var instance = api.getMethod("getInstance").invoke(null);
            return MethodHandles.publicLookup().unreflect(api.getMethod(name)).bindTo(instance);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            ShenronMod.LOGGER.warn("Unable to bind Iris API flag {}", name, failure);
            return null;
        }
    }

    private static boolean query(MethodHandle flag) {
        if (flag == null) return false;
        try {
            return (boolean) flag.invokeExact();
        } catch (Throwable failure) {
            reportFailure(failure);
            return false;
        }
    }

    private static void reportFailure(Throwable failure) {
        if (failure instanceof Error error && !(error instanceof LinkageError)) throw error;
        if (!faultReported) {
            faultReported = true;
            ShenronMod.LOGGER.warn("Iris compatibility bridge failed", failure);
        }
    }

    private record SkyPhase(MethodHandle pack, MethodHandle dimensionMap, MethodHandle pipeline,
                            MethodHandle get, MethodHandle set, Object realm, Object custom) {
        private static MethodHandle bindDimensionMap(Class<?> shaderPack) throws ReflectiveOperationException {
            MethodHandle getter;
            try {
                getter = MethodHandles.publicLookup().unreflect(shaderPack.getMethod("getDimensionMap"));
            } catch (NoSuchMethodException legacy) {
                // Iris 1.8.12 keeps the same parsed map but has no public accessor.
                getter = MethodHandles.privateLookupIn(shaderPack, MethodHandles.lookup())
                        .findGetter(shaderPack, "dimensionMap", Map.class);
            }
            return getter.asType(MethodType.methodType(Map.class, Object.class));
        }

        static SkyPhase load() {
            if (!IRIS_INSTALLED) return null;
            try {
                var lookup = MethodHandles.publicLookup();
                var iris = Class.forName("net.irisshaders.iris.Iris");
                var shaderPack = Class.forName("net.irisshaders.iris.shaderpack.ShaderPack");
                var dimension = Class.forName("net.irisshaders.iris.shaderpack.materialmap.NamespacedId");
                var manager = Class.forName("net.irisshaders.iris.pipeline.PipelineManager");
                var pipeline = Class.forName("net.irisshaders.iris.pipeline.WorldRenderingPipeline");
                var phase = Class.forName("net.irisshaders.iris.pipeline.WorldRenderingPhase");
                var managerGetter = lookup.unreflect(iris.getMethod("getPipelineManager"));
                var pipelineGetter = lookup.unreflect(manager.getMethod("getPipelineNullable"));
                return new SkyPhase(lookup.unreflect(iris.getMethod("getCurrentPack")),
                        bindDimensionMap(shaderPack),
                        MethodHandles.filterReturnValue(managerGetter, pipelineGetter)
                                .asType(MethodType.methodType(Object.class)),
                        lookup.unreflect(pipeline.getMethod("getPhase"))
                                .asType(MethodType.methodType(Object.class, Object.class)),
                        lookup.unreflect(pipeline.getMethod("setPhase", phase))
                                .asType(MethodType.methodType(void.class, Object.class, Object.class)),
                        dimension.getConstructor(String.class, String.class).newInstance("shenronvoid", "the_unknown_realm"),
                        phase.getField("CUSTOM_SKY").get(null));
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                ShenronMod.LOGGER.warn("Iris native sky phase unavailable; using buffered entity materials", failure);
                return null;
            }
        }
    }
}

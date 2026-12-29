package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/** Pass selection and state for meshes with no physical counterpart in the shadow map. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class CinematicRenderPipeline extends RenderType {
    public static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    private static final ShaderStateShard SKY_TEXTURE_SHADER = new ShaderStateShard(GameRenderer::getPositionTexColorShader);
    private static ShaderInstance cosmicShader;
    // Static mesh layers can survive pack switches. Resolve the program when the batch is actually drawn.
    private static final ShaderStateShard ENERGY_SHADER = new ShaderStateShard(() -> ShaderPackState.active()
            ? GameRenderer.getRendertypeEntityTranslucentShader() : GameRenderer.getRendertypeEntityTranslucentEmissiveShader());
    private static final ShaderStateShard COSMIC_SHADER = new ShaderStateShard(() ->
            cosmicShader == null ? GameRenderer.getPositionTexColorShader() : cosmicShader);

    public static final RenderType COVENANT_SILVER = covenantMesh("shenron_covenant_silver", WHITE,
            VertexFormat.Mode.TRIANGLES);
    static final RenderType COVENANT_WAVE = covenantMesh("shenron_covenant_wave",
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "textures/particle/area_curse_shockwave.png"),
            VertexFormat.Mode.QUADS);

    @SubscribeEvent
    public static void registerShaders(RegisterShadersEvent event) {
        cosmicShader = null;
        try {
            var id = ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "cosmic_sky");
            event.registerShader(new ShaderInstance(event.getResourceProvider(), id, DefaultVertexFormat.POSITION_TEX_COLOR),
                    shader -> cosmicShader = shader);
        } catch (java.io.IOException | RuntimeException failure) {
            ShenronMod.LOGGER.warn("Cosmic sky shader unavailable, using textured sky", failure);
        }
    }

    private static final Map<SkyMaterial, RenderType> SKY_MATERIALS = new HashMap<>();

    private static ByteBufferBuilder skyStorage;
    private static final RenderContext MAIN = new RenderContext();
    private static final Map<Integer, RenderContext> PORTALS = new HashMap<>();
    private static RenderContext.Capabilities capabilities;
    private static ClientLevel skyLevel;
    private static Object pipeline;
    private static long frame, nextView;
    private static int generation, handDepth;
    private static boolean gui, activeFrame;
    private static boolean reload;
    private static boolean previousResolved, deferSky, resolved;
    private static long resolvedFrame = -1;
    private static final CinematicPost.State SKY_STATE = new CinematicPost.State();
    private static int width, height;
    private static Object quality, enhancements;

    public static RenderContext.Pass pass() {
        return RenderContext.classify(ShaderPackState.shadowPass(), UnknownGatewayRenderer.portalPass(), handDepth > 0, gui);
    }

    public static boolean primaryCamera() {
        return !ShaderPackState.shadowPass() && !UnknownGatewayRenderer.portalPass();
    }

    public static boolean mainView() { return pass() == RenderContext.Pass.MAIN; }
    public static RenderContext context() {
        int depth = UnknownGatewayRenderer.portalDepth();
        return depth == 0 ? MAIN : PORTALS.computeIfAbsent(depth, ignored -> new RenderContext());
    }
    public static int generation() { return generation; }
    public static long frameId() { return frame; }
    public static long viewId() { return context().viewId(); }
    public static float partialTick(float fallback) { return activeFrame ? MAIN.partialTick() : fallback; }
    public static void beginHand() { handDepth++; }
    public static void endHand() { handDepth--; }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void stage(RenderLevelStageEvent event) {
        var stage = event.getStage();
        if (ShaderPackState.shadowPass() || (stage != RenderLevelStageEvent.Stage.AFTER_SKY
                && stage != RenderLevelStageEvent.Stage.AFTER_ENTITIES
                && stage != RenderLevelStageEvent.Stage.AFTER_PARTICLES
                && stage != RenderLevelStageEvent.Stage.AFTER_LEVEL)) return;
        var context = context();
        if (context != MAIN && (stage == RenderLevelStageEvent.Stage.AFTER_SKY || context.frameId() != frame
                || context.level() != Minecraft.getInstance().level)) {
            context.begin(Minecraft.getInstance().level, frame, ++nextView,
                    event.getPartialTick().getGameTimeDeltaPartialTick(false), generation, capabilities);
        }
        context.capture(event);
        if (context == MAIN && stage == RenderLevelStageEvent.Stage.AFTER_LEVEL && ShaderPackState.active()) {
            var target = MAIN.target();
            previousResolved = resolved = target.main() && target.depth();
            resolvedFrame = frame;
        }
        if (context == MAIN && stage == RenderLevelStageEvent.Stage.AFTER_SKY) RelicHand.prepare(event);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public static void gui(RenderGuiEvent.Pre event) { gui = true; }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void finish(RenderFrameEvent.Post event) {
        gui = activeFrame = false;
        PORTALS.clear();
    }
    private static ShaderPackState.Backend skyBackend;

    private CinematicRenderPipeline() {
        super("shenron_pipeline", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS,
                1536, false, false, () -> {}, () -> {});
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void frame(RenderFrameEvent.Pre event) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        var target = mc.getMainRenderTarget();
        var backend = ShaderPackState.backend();
        var token = ShaderPackState.pipelineIdentity();
        var q = com.bich.shenron.world.altar.CovenantClientConfig.VISUAL_QUALITY.get();
        var safe = com.bich.shenron.world.altar.CovenantClientConfig.SHADER_ENHANCEMENTS.get();
        if (reload || level != skyLevel || backend != skyBackend || token != pipeline
                || width != target.width || height != target.height || q != quality || safe != enhancements) {
            releaseSky();
            SKY_MATERIALS.clear();
            ShaderPackState.invalidateProfile();
            previousResolved = false;
            RelicHand.clear();
            CinematicMaterials.clearBudget();
            CinematicLights.clear();
            if (level != skyLevel) GatewayVfx.clear();
            skyLevel = level;
            skyBackend = backend;
            pipeline = token;
            width = target.width;
            height = target.height;
            quality = q;
            enhancements = safe;
            reload = false;
            generation++;
            if (capabilities == null || capabilities.pack() != (backend == ShaderPackState.Backend.IRIS))
                capabilities = ShaderPackState.capabilities(backend == ShaderPackState.Backend.IRIS);
        }
        gui = false;
        activeFrame = true;
        deferSky = previousResolved && cosmicShader != null && backend == ShaderPackState.Backend.IRIS
                && CinematicMaterials.enhancements();
        MAIN.begin(level, ++frame, ++nextView, event.getPartialTick().getGameTimeDeltaPartialTick(false), generation, capabilities);
        if (level != null) ShaderPackState.reportBackend();
    }

    public static boolean sky(RenderLevelStageEvent event) {
        return event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY && !ShaderPackState.shadowPass();
    }

    public static boolean opaque(RenderLevelStageEvent event) {
        return event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES && mainView();
    }

    public static boolean translucent(RenderLevelStageEvent event) {
        // NeoForge dispatches inside the particle target on Fabulous and before Iris composite.
        return event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES && mainView();
    }

    public static void drawSky(boolean realm, Consumer<SkyPass> scene) {
        if (ShaderPackState.shadowPass()) return;
        if (realm && lateRealmSky() && resolvedFrame == frame) {
            if (resolved) drawSkyPass(scene, false, true);
        } else if (!ShaderPackState.active()) {
            drawSkyPass(scene, false, false);
        } else if (!realm || !ShaderPackState.nativeSky(() -> drawSkyPass(scene, false, false))) {
            // Pack sky programs can replace vertex colors or discard custom textures.
            drawSkyPass(scene, true, false);
        }
    }

    static boolean lateCosmicSky() {
        // IP can restore the main FBO with depth belonging to a nested camera.
        // Draw before terrain in linked views even if the binding itself looks valid.
        var level = MAIN.level();
        return deferSky && mainView() && !(capabilities.portals() && level != null
                && com.bich.shenron.world.fracture.UnknownGatewayPacket.client(level) != null);
    }

    public static boolean lateRealmSky() {
        return lateCosmicSky() && !ShaderPackState.realmProfile();
    }

    static void drawCosmicSky(Consumer<SkyPass> scene) {
        if (ShaderPackState.shadowPass()) return;
        boolean late = lateCosmicSky();
        // Never change a pack's active draw target. Late sky only runs on the resolved world depth.
        if (late && !resolvedSkyTarget()) return;
        drawSkyPass(scene, !late && ShaderPackState.active(), late);
    }

    static boolean resolvedSkyTarget() {
        return resolvedFrame == frame && resolved;
    }

    private static void drawSkyPass(Consumer<SkyPass> scene, boolean entityFormat, boolean terrainDepth) {
        if (skyStorage == null) skyStorage = new ByteBufferBuilder(65536);
        var batch = MultiBufferSource.immediate(skyStorage);
        if (terrainDepth) SKY_STATE.capture();
        try {
            scene.accept(new SkyPass(batch, entityFormat, terrainDepth));
            batch.endBatch();
        } catch (RuntimeException | Error failure) {
            releaseSky();
            throw failure;
        } finally {
            if (terrainDepth) SKY_STATE.restore();
        }
    }

    public static void registerReload(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) resources -> reload = true);
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        skyLevel = null;
        pipeline = null;
        reload = true;
        MAIN.begin(null, frame, 0, 0, generation, capabilities);
        PORTALS.clear();
        CinematicLights.clear();
        releaseSky();
        VfxRenderBackend.release();
        CinematicMaterials.clearBudget();
    }

    private static void releaseSky() {
        if (skyStorage != null) {
            skyStorage.close();
            skyStorage = null;
        }
    }

    public record SkyPass(MultiBufferSource.BufferSource batch, boolean entityFormat, boolean terrainDepth) {
        public SkyPass(MultiBufferSource.BufferSource batch, boolean entityFormat) {
            this(batch, entityFormat, false);
        }

        public void draw(ResourceLocation texture, VertexFormat.Mode mode, boolean opaque, boolean additive,
                         Consumer<VertexConsumer> mesh) {
            var key = new SkyMaterial(texture, mode, opaque, additive, entityFormat, terrainDepth);
            var material = SKY_MATERIALS.computeIfAbsent(key, CinematicRenderPipeline::skyMaterial);
            mesh.accept(batch.getBuffer(material));
            // Sky layers are composited in scene order, including repeated uses of one material.
            batch.endBatch(material);
        }

        public void vertex(VertexConsumer out, Matrix4f pose, float x, float y, float z,
                           float u, float v, int tint, boolean textured) {
            var vertex = out.addVertex(pose, x, y, z).setColor(tint);
            if (textured || entityFormat || terrainDepth) vertex.setUv(u, v);
            if (entityFormat) {
                vertex.setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.pack(7, 7))
                        .setNormal(0, 1, 0);
            }
        }
    }

    private record SkyMaterial(ResourceLocation texture, VertexFormat.Mode mode, boolean opaque, boolean additive,
                               boolean entityFormat, boolean terrainDepth) { }

    private static RenderType skyMaterial(SkyMaterial key) {
        boolean textured = key.texture != null;
        boolean cosmic = textured && key.texture.getNamespace().equals(ShenronMod.MODID)
                && key.texture.getPath().startsWith("textures/fracture/cosmic/");
        var format = key.entityFormat ? DefaultVertexFormat.NEW_ENTITY
                : textured || key.terrainDepth ? DefaultVertexFormat.POSITION_TEX_COLOR : DefaultVertexFormat.POSITION_COLOR;
        return create("shenron_sky", format, key.mode, 65536, false, false,
                CompositeState.builder()
                        .setLightmapState(key.entityFormat ? LIGHTMAP : NO_LIGHTMAP)
                        .setShaderState(key.entityFormat ? RENDERTYPE_ENTITY_TRANSLUCENT_SHADER
                                : cosmic || key.terrainDepth ? COSMIC_SHADER : textured ? SKY_TEXTURE_SHADER : POSITION_COLOR_SHADER)
                        .setTextureState(textured || key.entityFormat || key.terrainDepth
                                ? new TextureStateShard(textured ? key.texture : WHITE, true, false) : NO_TEXTURE)
                        .setOverlayState(key.entityFormat ? OVERLAY : NO_OVERLAY)
                        .setTransparencyState(key.opaque ? NO_TRANSPARENCY
                                : key.additive && !key.entityFormat ? LIGHTNING_TRANSPARENCY : TRANSLUCENT_TRANSPARENCY)
                        .setDepthTestState(key.terrainDepth ? LEQUAL_DEPTH_TEST : NO_DEPTH_TEST)
                        .setWriteMaskState(COLOR_WRITE)
                        .setCullState(NO_CULL)
                        .createCompositeState(false));
    }

    private static RenderType covenantMesh(String name, ResourceLocation map, VertexFormat.Mode mode) {
        return create(name, DefaultVertexFormat.NEW_ENTITY, mode, 1536, false, true,
                CompositeState.builder()
                        .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_EMISSIVE_SHADER)
                        .setTextureState(new TextureStateShard(map, true, false))
                        .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                        .setDepthTestState(LEQUAL_DEPTH_TEST)
                        .setCullState(NO_CULL)
                        .setLightmapState(NO_LIGHTMAP)
                        .setOverlayState(OVERLAY)
                        .setWriteMaskState(COLOR_WRITE)
                        .createCompositeState(false));
    }

    static RenderType mesh(String name, ResourceLocation map, VertexFormat.Mode mode, boolean emissive, boolean opaque) {
        return create(name, DefaultVertexFormat.NEW_ENTITY, mode, 1536, false, !opaque && mode == VertexFormat.Mode.QUADS,
                CompositeState.builder()
                        .setShaderState(opaque ? RENDERTYPE_ENTITY_CUTOUT_NO_CULL_SHADER
                                : emissive ? ENERGY_SHADER : RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
                        .setTextureState(new TextureStateShard(map, true, false))
                        .setTransparencyState(opaque ? NO_TRANSPARENCY : TRANSLUCENT_TRANSPARENCY)
                        .setDepthTestState(LEQUAL_DEPTH_TEST)
                        .setCullState(NO_CULL)
                        .setLightmapState(LIGHTMAP)
                        .setOverlayState(OVERLAY)
                        .setWriteMaskState(opaque ? COLOR_DEPTH_WRITE : COLOR_WRITE)
                        .createCompositeState(false));
    }
}

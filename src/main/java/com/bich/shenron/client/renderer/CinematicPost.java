package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.altar.CovenantClientConfig.ShaderEnhancements;
import com.bich.shenron.client.event.HeavenlyPunishmentEffects;
import com.bich.shenron.reborn.client.ScreenFx;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.vertex.BufferUploader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.EffectInstance;
import net.minecraft.client.renderer.PostPass;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryStack;

import java.io.IOException;
import java.util.function.Consumer;

import static org.lwjgl.opengl.GL30.*;

/** One main-view composite. PostPass clears its output, so it only ever receives our scratch as output. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class CinematicPost {
    private CinematicPost() {}

    enum Film {
        ECLIPSE("shenronvoid:eclipse_field", true),
        ECLIPSE_COLOR("shenronvoid:eclipse_color", false),
        FRACTURE("shenronvoid:fracture_lens", true),
        GUARDIAN("shenronvoid:guardian_wake", true),
        PUNISHMENT("shenronvoid:eternal_void", false),
        TRANSITION("shenronvoid:phase_atmosphere", false),
        DRAGON("betterenderdragon:anaglyph", false);

        final String shader;
        final boolean depth;
        PostPass pass;
        boolean failed;

        Film(String shader, boolean depth) {
            this.shader = shader;
            this.depth = depth;
        }

        boolean eclipse() { return this == ECLIPSE || this == ECLIPSE_COLOR; }

        boolean enabled(ShaderEnhancements mode) {
            return this == ECLIPSE_COLOR || mode == ShaderEnhancements.AUTO || mode == ShaderEnhancements.SAFE && !depth;
        }
    }

    private static final Film[] FILMS = Film.values();
    private static final State STATE = new State();
    private static RenderTarget input, scratch;
    private static int generation;
    private static long frame = Long.MIN_VALUE;
    private static boolean composing, captured, skipped;
    private static int films;

    @SubscribeEvent public static void reload(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) manager -> release());
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        release();
        FractureLens.close();
        ScreenFx.reset();
    }

    @SubscribeEvent public static void fog(ViewportEvent.ComputeFogColor event) {
        if (CinematicRenderPipeline.mainView()) {
            GuardianAtmosphere.fog(event);
            GuardianAwakeningVfx.heartFog(event);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void afterLevel(RenderLevelStageEvent event) {
        // On 1.21.1 GameRenderer dispatches this after LevelRenderer returns (including Iris 1.8.12
        // finalizeLevelRendering), before it clears depth for the vanilla hand. Check actual binding too.
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || !CinematicRenderPipeline.mainView()
                || composing || frame == CinematicRenderPipeline.frameId()) return;
        frame = CinematicRenderPipeline.frameId();
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        compose(() -> {
            GatewayEnvironment.composite(event.getCamera());
            var phase = ShenronCinematicVfx.atmosphere(event.getCamera().getPosition(),
                    CinematicRenderPipeline.context().partialTick());
            if (phase.weight() > .005 || phase.shock() > .005) {
                boolean soften = CinematicMaterials.reduced() || CovenantClientConfig.REALITY_REDUCED_FLASH.get();
                float pulse = (float)(phase.shock() * (soften ? .24 : 1));
                float distortion = !soften && CovenantClientConfig.REALITY_DISTORTION.get() ? 1 : 0;
                apply(Film.TRANSITION, uniforms -> {
                    uniforms.safeGetUniform("Exposure").set((float)phase.weight());
                    uniforms.safeGetUniform("Pulse").set(pulse);
                    uniforms.safeGetUniform("Tone").set(phase.red(), phase.green(), phase.blue());
                    uniforms.safeGetUniform("Distortion").set(distortion);
                });
            }
            GuardianAtmosphere.project(event);
            FractureLens.afterLevel(event);
            float partial = CinematicRenderPipeline.context().partialTick();
            float exposure = (float)(HeavenlyPunishmentRenderer.exposure(event.getCamera().getPosition(), partial)
                    * (1 - .68 * phase.weight()));
            float suppression = HeavenlyPunishmentEffects.suppression(partial);
            if (exposure > .005f || suppression > .005f) {
                float impact = HeavenlyPunishmentEffects.impulse(partial);
                float distortion = CovenantClientConfig.REALITY_DISTORTION.get() && !CinematicMaterials.reduced() ? 1 : 0;
                apply(Film.PUNISHMENT, uniforms -> {
                    uniforms.safeGetUniform("Exposure").set(exposure);
                    uniforms.safeGetUniform("Suppression").set(suppression);
                    uniforms.safeGetUniform("Impact").set(impact);
                    uniforms.safeGetUniform("Distortion").set(distortion);
                    uniforms.safeGetUniform("Phase").set((float)(mc.level.getGameTime() % 4096 + partial));
                });
            }
            GuardianAtmosphere.render();
            ScreenFx.render();
        });
        UnknownGatewayRenderer.drawAfterAtmosphere(event);
    }

    static void compose(Runnable submit) {
        if (composing || !CinematicRenderPipeline.mainView()) return;
        var target = Minecraft.getInstance().getMainRenderTarget();
        if (input != null && (generation != CinematicRenderPipeline.generation() || input != target
                || scratch == null || target.width != scratch.width || target.height != scratch.height)) release();
        composing = true;
        films = 0;
        try {
            submit.run();
        } finally {
            composing = false;
            if (captured) STATE.restore();
            captured = skipped = false;
        }
    }

    public static void dragon(float strength, float glitch, float seed) {
        apply(Film.DRAGON, uniforms -> {
            uniforms.safeGetUniform("Strength").set(strength);
            uniforms.safeGetUniform("Glitch").set(glitch);
            uniforms.safeGetUniform("Seed").set(seed);
        });
    }

    static boolean apply(Film film, Consumer<EffectInstance> uniforms) {
        if (!composing || skipped || (!film.eclipse() && films >= ShenronVisualBudget.filmLimit()) || film.failed
                || !film.enabled(CovenantClientConfig.SHADER_ENHANCEMENTS.get())) return false;
        var mc = Minecraft.getInstance();
        var target = mc.getMainRenderTarget();
        if (film.depth && (!target.useDepth || target.getDepthTextureId() <= 0)) return false;
        if (film == Film.ECLIPSE && !sampleableDepth(target)) return false;
        if (!captured) {
            var binding = CinematicRenderPipeline.context().target();
            if (!binding.main() || target.getColorTextureId() <= 0 || target.width <= 0 || target.height <= 0
                    || glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) {
                skipped = true;
                return false;
            }
            STATE.capture();
            captured = true;
        }
        int width = target.width, height = target.height;
        try {
            if (scratch == null) {
                generation = CinematicRenderPipeline.generation();
                input = target;
                scratch = new TextureTarget(width, height, false, Minecraft.ON_OSX);
            }
            if (film.pass == null) {
                film.pass = new PostPass(mc.getResourceManager(), film.shader, target, scratch, false);
                film.pass.setOrthoMatrix(new Matrix4f().setOrtho(0, width, 0, height, .1f, 1000));
                if (film.depth) film.pass.addAuxAsset("DepthSampler", target::getDepthTextureId, width, height);
            }
            uniforms.accept(film.pass.getEffect());
            film.pass.process(0);
            GlStateManager._glBindFramebuffer(GL_READ_FRAMEBUFFER, scratch.frameBufferId);
            GlStateManager._glBindFramebuffer(GL_DRAW_FRAMEBUFFER, target.frameBufferId);
            GlStateManager._glBlitFrameBuffer(0, 0, width, height, 0, 0, width, height, GL_COLOR_BUFFER_BIT, GL_NEAREST);
            if (!film.eclipse()) films++;
            return true;
        } catch (IOException | RuntimeException ex) {
            if (film.pass != null) {
                film.pass.getEffect().clear();
                film.pass.close();
                film.pass = null;
            }
            film.failed = true;
            ShenronMod.LOGGER.warn("Cannot composite {} this generation, retaining world effects", film.shader, ex);
            return false;
        }
    }


    private static boolean sampleableDepth(RenderTarget target) {
        return glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING) == target.frameBufferId
                && glGetInteger(GL_SAMPLES) == 0
                && glGetFramebufferAttachmentParameteri(GL_DRAW_FRAMEBUFFER, GL_DEPTH_ATTACHMENT,
                GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE) == GL_TEXTURE
                && glGetFramebufferAttachmentParameteri(GL_DRAW_FRAMEBUFFER, GL_DEPTH_ATTACHMENT,
                GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME) == target.getDepthTextureId();
    }

    private static void release() {
        for (var film : FILMS) {
            if (film.pass != null) film.pass.close();
            film.pass = null;
            film.failed = false;
        }
        // RenderTarget.destroyBuffers unbinds both framebuffers and the active texture.
        if (scratch != null) {
            STATE.capture();
            try {
                scratch.destroyBuffers();
            } finally {
                STATE.restore();
            }
        }
        input = scratch = null;
    }

    /** Capture once, only on frames with post work. Every film has at most two texture units. */
    static final class State {
        private final int[] viewport = new int[4];
        private final float[] clear = new float[4];
        private int draw, read, unit, texture0, texture1, program, vao, buffer, depthFunc, src, dst, srcA, dstA, eq, eqA;
        private boolean blend, depth, cull, mask, red, green, blue, alpha, scissor;

        void capture() {
            draw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
            read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
            glGetIntegerv(GL_VIEWPORT, viewport);
            glGetFloatv(GL_COLOR_CLEAR_VALUE, clear);
            unit = GlStateManager._getActiveTexture();
            GlStateManager._activeTexture(GL_TEXTURE1);
            texture1 = glGetInteger(GL_TEXTURE_BINDING_2D);
            GlStateManager._activeTexture(GL_TEXTURE0);
            texture0 = glGetInteger(GL_TEXTURE_BINDING_2D);
            program = glGetInteger(GL_CURRENT_PROGRAM);
            vao = glGetInteger(GL_VERTEX_ARRAY_BINDING);
            buffer = glGetInteger(GL_ARRAY_BUFFER_BINDING);
            depth = glIsEnabled(GL_DEPTH_TEST);
            mask = glGetBoolean(GL_DEPTH_WRITEMASK);
            depthFunc = glGetInteger(GL_DEPTH_FUNC);
            cull = glIsEnabled(GL_CULL_FACE);
            blend = glIsEnabled(GL_BLEND);
            scissor = glIsEnabled(GL_SCISSOR_TEST);
            src = glGetInteger(GL_BLEND_SRC_RGB);
            dst = glGetInteger(GL_BLEND_DST_RGB);
            srcA = glGetInteger(GL_BLEND_SRC_ALPHA);
            dstA = glGetInteger(GL_BLEND_DST_ALPHA);
            eq = glGetInteger(GL_BLEND_EQUATION_RGB);
            eqA = glGetInteger(GL_BLEND_EQUATION_ALPHA);
            try (var stack = MemoryStack.stackPush()) {
                var colors = stack.malloc(4);
                glGetBooleanv(GL_COLOR_WRITEMASK, colors);
                red = colors.get(0) != 0;
                green = colors.get(1) != 0;
                blue = colors.get(2) != 0;
                alpha = colors.get(3) != 0;
            }
            GlStateManager._disableScissorTest();
            GlStateManager._disableCull();
            GlStateManager._disableBlend();
            GlStateManager._colorMask(true, true, true, true);
            GlStateManager._depthMask(false);
        }

        void restore() {
            GlStateManager._glBindFramebuffer(GL_DRAW_FRAMEBUFFER, draw);
            GlStateManager._glBindFramebuffer(GL_READ_FRAMEBUFFER, read);
            GlStateManager._viewport(viewport[0], viewport[1], viewport[2], viewport[3]);
            GlStateManager._clearColor(clear[0], clear[1], clear[2], clear[3]);
            GlStateManager._colorMask(red, green, blue, alpha);
            GlStateManager._depthMask(mask);
            GlStateManager._depthFunc(depthFunc);
            if (depth) GlStateManager._enableDepthTest(); else GlStateManager._disableDepthTest();
            if (cull) GlStateManager._enableCull(); else GlStateManager._disableCull();
            if (blend) GlStateManager._enableBlend(); else GlStateManager._disableBlend();
            if (scissor) GlStateManager._enableScissorTest(); else GlStateManager._disableScissorTest();
            GlStateManager._blendFuncSeparate(src, dst, srcA, dstA);
            glBlendEquationSeparate(eq, eqA);
            GlStateManager._activeTexture(GL_TEXTURE1);
            GlStateManager._bindTexture(texture1);
            GlStateManager._activeTexture(GL_TEXTURE0);
            GlStateManager._bindTexture(texture0);
            GlStateManager._activeTexture(unit);
            GlStateManager._glUseProgram(program);
            BufferUploader.invalidate();
            GlStateManager._glBindVertexArray(vao);
            GlStateManager._glBindBuffer(GL_ARRAY_BUFFER, buffer);
        }
    }
}

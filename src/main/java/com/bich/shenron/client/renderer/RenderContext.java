package com.bich.shenron.client.renderer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/** Borrowed render-thread state. Matrices are copied before another view can change them. */
public final class RenderContext {
    public enum Pass { MAIN, SHADOW, PORTAL, HAND, GUI }
    public record Capabilities(boolean iris, boolean pack, boolean shadowQuery, boolean sodium,
                               boolean portals) {}
    public record Target(int drawFramebuffer, boolean main, boolean depth) {}

    private final Matrix4f view = new Matrix4f(), projection = new Matrix4f();
    private ClientLevel level;
    private Vec3 eye = Vec3.ZERO;
    private long tick, frame, id;
    private float partial;
    private int generation;
    private Capabilities capabilities;

    static Pass classify(boolean shadow, boolean portal, boolean hand, boolean gui) {
        if (shadow) return Pass.SHADOW;
        if (portal) return Pass.PORTAL;
        if (hand) return Pass.HAND;
        return gui ? Pass.GUI : Pass.MAIN;
    }

    void begin(ClientLevel world, long frame, long id, float partial, int generation, Capabilities capabilities) {
        this.level = world;
        this.frame = frame;
        this.id = id;
        this.tick = world == null ? 0 : world.getGameTime();
        this.partial = partial;
        this.generation = generation;
        this.capabilities = capabilities;
        eye = Vec3.ZERO;
        view.identity();
        projection.identity();
    }

    void capture(RenderLevelStageEvent event) {
        view.set(event.getModelViewMatrix());
        projection.set(event.getProjectionMatrix());
        eye = event.getCamera().getPosition();
    }

    // Query only at the point of use. Iris can switch attachments within one stage.
    public Target target() {
        var main = Minecraft.getInstance().getMainRenderTarget();
        int draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        boolean bound = draw == main.frameBufferId && draw > 0;
        boolean depth = bound ? main.useDepth && main.getDepthTextureId() > 0
                : draw > 0 && GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER,
                GL30.GL_DEPTH_ATTACHMENT, GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE) != GL11.GL_NONE;
        return new Target(draw, bound, depth);
    }

    public ClientLevel level() { return level; }
    public ResourceKey<Level> dimension() { return level == null ? null : level.dimension(); }
    public Capabilities capabilities() { return capabilities; }
    public Pass pass() { return CinematicRenderPipeline.pass(); }
    public long frameId() { return frame; }
    public long viewId() { return id; }
    public long tick() { return tick; }
    public float partialTick() { return partial; }
    public double time() { return tick + (double)partial; }
    public int generation() { return generation; }
    public Vec3 eye() { return eye; }
    public Matrix4fc view() { return view; }
    public Matrix4fc projection() { return projection; }
}

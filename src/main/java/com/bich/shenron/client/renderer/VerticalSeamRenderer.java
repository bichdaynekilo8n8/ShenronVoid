package com.bich.shenron.client.renderer;

import com.bich.shenron.mixin.client.VerticalSeamViewAreaAccess;
import com.bich.shenron.world.UnknownRealm;
import com.bich.shenron.world.VerticalSpaceLoop;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher.RenderSection;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;
import java.util.WeakHashMap;

/** Draws the neighboring period using the renderer's existing section buffers. */
public final class VerticalSeamRenderer {
    private static final int TOP = (int) VerticalSpaceLoop.TOP;
    private static final int BOTTOM = (int) VerticalSpaceLoop.BOTTOM;
    private static final int PERIOD = (int) VerticalSpaceLoop.SPAN;
    private static final int SECTION_SIZE = 16;
    private static final int ACTIVE_HEIGHT = 24;
    private static final int MAX_PENDING_REBUILDS = 32;
    private static final int OBJECT_RANGE_LIMIT = 48;
    private static final Comparator<Candidate> DRAW_ORDER =
            Comparator.comparing(Candidate::visible).reversed().thenComparingDouble(Candidate::distance);
    private final List<Candidate> candidates = new ArrayList<>();
    private final BitSet vanillaSections = new BitSet();
    private final WeakHashMap<ShaderInstance, Integer> clipUniforms = new WeakHashMap<>();
    private VerticalSeamConfig.Quality quality = VerticalSeamConfig.Quality.OFF;
    private int drawsLeft;
    private int projectedShift;
    private int objectRange;
    private double frameAverageMs;
    private boolean reducedBudget;
    private boolean active;
    private int layerClip = -1;

    private record Candidate(RenderSection section, int shift, double distance, boolean visible) { }

    public void resetWorld() {
        candidates.clear();
        vanillaSections.clear();
        active = false;
        frameAverageMs = 0;
        reducedBudget = false;
    }

    public void collect(ClientLevel level, LevelRenderer renderer, ViewArea viewArea, Camera camera, List<RenderSection> visible) {
        candidates.clear();
        active = false;
        if (level == null || viewArea == null || !level.dimension().equals(UnknownRealm.KEY)
                || !VerticalSeamConfig.ENABLE_VERTICAL_RENDERING.get()) return;
        quality = frameQuality();
        if (quality == VerticalSeamConfig.Quality.OFF) return;
        var eye = camera.getPosition();
        boolean atBottom = Math.abs(eye.y - BOTTOM) <= ACTIVE_HEIGHT;
        if (!atBottom && Math.abs(eye.y - TOP) > ACTIVE_HEIGHT) return;
        var frustum = renderer.getFrustum();
        var solidShader = GameRenderer.getRendertypeSolidShader();
        if (frustum == null || solidShader == null || clipUniform(solidShader) < 0) return;
        active = true;
        projectedShift = atBottom ? -PERIOD : PERIOD;
        vanillaSections.clear();
        for (var section : visible) vanillaSections.set(section.index);
        var access = (VerticalSeamViewAreaAccess) viewArea;
        int renderRange = Minecraft.getInstance().options.getEffectiveRenderDistance() * SECTION_SIZE;
        int configuredRange = VerticalSeamConfig.PORTAL_RENDER_DISTANCE.get() * SECTION_SIZE;
        int range = Math.min(quality.horizontalRange, Math.min(renderRange, configuredRange));
        objectRange = Math.min(OBJECT_RANGE_LIMIT, range);
        int minX = SectionPos.posToSectionCoord(eye.x - range);
        int maxX = SectionPos.posToSectionCoord(eye.x + range);
        int minZ = SectionPos.posToSectionCoord(eye.z - range);
        int maxZ = SectionPos.posToSectionCoord(eye.z + range);
        int depth = quality.depthSections * SECTION_SIZE;
        int bottomY = BOTTOM;
        int topY = SectionPos.sectionToBlockCoord(SectionPos.blockToSectionCoord(TOP - 1)) - depth + SECTION_SIZE;
        var pos = new BlockPos.MutableBlockPos();
        for (int x = minX; x <= maxX; x++) {
            double dx = distanceToSection(eye.x, x);
            for (int z = minZ; z <= maxZ; z++) {
                double dz = distanceToSection(eye.z, z);
                if (dx * dx + dz * dz > range * range) continue;
                var chunk = level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false);
                if (chunk == null) continue;
                for (int dy = 0; dy < depth; dy += SECTION_SIZE) {
                    collectSection(level, chunk, access, pos.set(x * SECTION_SIZE, (atBottom ? topY : bottomY) + dy, z * SECTION_SIZE),
                            projectedShift, eye, frustum);
                    // After a wrap, the culling graph updates asynchronously. Until it catches up,
                    // draw the now-local section at its real origin using the same compiled buffer.
                    collectSection(level, chunk, access, pos.set(x * SECTION_SIZE, (atBottom ? bottomY : topY) + dy, z * SECTION_SIZE),
                            0, eye, frustum);
                }
            }
        }
        candidates.sort(DRAW_ORDER);
        drawsLeft = quality.drawsPerFrame;
    }

    private VerticalSeamConfig.Quality frameQuality() {
        var configured = VerticalSeamConfig.QUALITY.get();
        if (!VerticalSeamConfig.PERFORMANCE_MODE.get() || configured.ordinal() <= VerticalSeamConfig.Quality.LOW.ordinal()) {
            frameAverageMs = 0;
            reducedBudget = false;
            return configured;
        }
        double millis = Math.min(80, Minecraft.getInstance().getFrameTimeNs() * 1e-6);
        frameAverageMs += (millis - frameAverageMs) / 32;
        if (frameAverageMs > 27) reducedBudget = true;
        if (frameAverageMs < 19) reducedBudget = false;
        return reducedBudget ? VerticalSeamConfig.Quality.values()[configured.ordinal() - 1] : configured;
    }

    private void collectSection(ClientLevel level, LevelChunk chunk, VerticalSeamViewAreaAccess access, BlockPos pos,
                                int shift, Vec3 eye, Frustum frustum) {
        int y = pos.getY();
        if (chunk.getSection(level.getSectionIndex(y)).hasOnlyAir()) return;
        var section = access.shenron$getSection(pos);
        if (section == null || !section.getOrigin().equals(pos) || (shift == 0 && vanillaSections.get(section.index))) return;
        var source = section.getBoundingBox();
        var bounds = source.setMinY(Math.max(source.minY, BOTTOM)).setMaxY(Math.min(source.maxY, TOP)).move(0, shift, 0);
        boolean inFrustum = frustum.isVisible(bounds);
        double distance = eye.distanceToSqr(pos.getX() + 8, y + shift + 8, pos.getZ() + 8);
        // Warm nearby sections even when just outside the frustum, to cover quick turns.
        if (inFrustum || distance < 32 * 32) candidates.add(new Candidate(section, shift, distance, inFrustum));
    }

    private static double distanceToSection(double coordinate, int section) {
        int min = section * SECTION_SIZE;
        return Math.max(0, Math.max(min - coordinate, coordinate - min - SECTION_SIZE));
    }

    /** Add bounded work to the native compilation queue for wrapped-only sections. */
    public void enqueue(List<RenderSection> visible, SectionRenderDispatcher dispatcher) {
        if (candidates.isEmpty() || dispatcher.getToBatchCount() >= MAX_PENDING_REBUILDS) return;
        int count = 0;
        for (var candidate : candidates) {
            var section = candidate.section;
            if (section.isDirty() && section.hasAllNeighbors() && !visible.contains(section)) {
                visible.add(section);
                if (++count == quality.rebuildsPerFrame) break;
            }
        }
    }

    public void startLayer(RenderType type, double x, double y, double z) {
        if (!active) return;
        var shader = RenderSystem.getShader();
        if (shader == null || shader.CHUNK_OFFSET == null) return;
        int clip = clipUniform(shader);
        if (clip < 0 || GL11.glIsEnabled(GL30.GL_CLIP_DISTANCE0)) return;
        GL11.glEnable(GL30.GL_CLIP_DISTANCE0);
        layerClip = clip;
        GL20.glUniform2f(layerClip, -1, (float) (TOP - y));
        if (type == RenderType.translucent() && quality.translucent) draw(type, shader.CHUNK_OFFSET, x, y, z);
    }

    public void endLayer(RenderType type, double x, double y, double z) {
        if (layerClip < 0) return;
        try {
            // Native opaque depth already exists. Let it reject hidden wrapped fragments.
            if (type != RenderType.translucent()) draw(type, RenderSystem.getShader().CHUNK_OFFSET, x, y, z);
        } finally {
            finishLayer();
        }
    }

    private void draw(RenderType type, Uniform origin, double x, double y, double z) {
        if (candidates.isEmpty() || drawsLeft == 0) return;
        boolean translucent = type == RenderType.translucent();
        try {
            // Prioritize near opaque sections. Blend wrapped translucent sections back to front.
            for (int i = translucent ? candidates.size() - 1 : 0; i >= 0 && i < candidates.size();
                    i += translucent ? -1 : 1) {
                var candidate = candidates.get(i);
                if (!candidate.visible) continue;
                var section = candidate.section;
                if (section.getCompiled().isEmpty(type)) continue;
                var buffer = section.getBuffer(type);
                if (buffer.isInvalid()) continue;
                var block = section.getOrigin();
                if (candidate.shift > 0) GL20.glUniform2f(layerClip, 1, (float) (TOP - y));
                else GL20.glUniform2f(layerClip, -1, (float) (TOP + candidate.shift - y));
                origin.set((float) (block.getX() - x), (float) (block.getY() + candidate.shift - y), (float) (block.getZ() - z));
                origin.upload();
                buffer.bind();
                buffer.draw();
                if (--drawsLeft == 0) break;
            }
        } finally {
            origin.set(0.0F, 0.0F, 0.0F);
            origin.upload();
            GL20.glUniform2f(layerClip, -1, (float) (TOP - y));
        }
    }

    private int clipUniform(ShaderInstance shader) {
        return clipUniforms.computeIfAbsent(shader, s -> GL20.glGetUniformLocation(s.getId(), "ShenronVerticalClip"));
    }

    /** Render live objects against the same depth buffer, reusing their original world lighting and animation. */
    public void drawObjects(ClientLevel level, Camera camera, DeltaTracker delta, Frustum frustum,
                            MultiBufferSource.BufferSource buffers) {
        if (!active || frustum == null || !VerticalSeamConfig.ENABLE_ENTITY_RENDERING.get()) return;
        var mc = Minecraft.getInstance();
        var eye = camera.getPosition().add(0, -projectedShift, 0);
        double minY = Math.max(BOTTOM, eye.y - objectRange);
        double maxY = Math.min(TOP, eye.y + objectRange);
        var search = new AABB(eye.x - objectRange, minY, eye.z - objectRange,
                eye.x + objectRange, maxY, eye.z + objectRange);
        var entities = level.getEntities(camera.getEntity(), search, entity -> !entity.isRemoved() && !entity.isSpectator()
                && entity.shouldRender(eye.x, eye.y, eye.z) && objectVisible(entity.getBoundingBoxForCulling(), frustum));
        entities.sort(Comparator.comparingDouble(entity -> entity.distanceToSqr(eye)));
        var poses = new PoseStack();
        var dispatcher = mc.getEntityRenderDispatcher();
        var tickRates = level.tickRateManager();
        int entityLimit = Math.min(entities.size(), quality.objectsPerFrame);
        for (int i = 0; i < entityLimit; i++) {
            Entity entity = entities.get(i);
            float partial = entity.tickCount == 0 ? 1 : delta.getGameTimeDeltaPartialTick(!tickRates.isEntityFrozen(entity));
            dispatcher.render(entity, Mth.lerp(partial, entity.xOld, entity.getX()) - eye.x,
                    Mth.lerp(partial, entity.yOld, entity.getY()) - eye.y, Mth.lerp(partial, entity.zOld, entity.getZ()) - eye.z,
                    Mth.lerp(partial, entity.yRotO, entity.getYRot()), partial, poses, buffers,
                    dispatcher.getPackedLightCoords(entity, partial));
        }
        int blockObjectsLeft = quality.objectsPerFrame;
        float partial = delta.getGameTimeDeltaPartialTick(false);
        for (var candidate : candidates) {
            if (candidate.shift == 0 || !candidate.visible || candidate.distance > objectRange * objectRange) continue;
            for (var object : candidate.section.getCompiled().getRenderableBlockEntities()) {
                if (drawBlockObject(mc, level, object, eye, frustum, partial, poses, buffers) && --blockObjectsLeft == 0) {
                    return;
                }
            }
        }
    }

    private boolean objectVisible(AABB source, Frustum frustum) {
        // Arbitrary object renderers can use custom shaders. Admit whole objects inside the source period.
        return source.minY >= BOTTOM && source.maxY <= TOP && frustum.isVisible(source.move(0, projectedShift, 0));
    }

    private boolean drawBlockObject(Minecraft mc, ClientLevel level, BlockEntity object, Vec3 eye, Frustum frustum,
                                    float partial, PoseStack poses, MultiBufferSource buffers) {
        var renderer = mc.getBlockEntityRenderDispatcher().getRenderer(object);
        if (renderer == null || object.isRemoved() || object.getLevel() != level || !object.getType().isValid(object.getBlockState())
                || !renderer.shouldRender(object, eye) || !objectVisible(renderer.getRenderBoundingBox(object), frustum)) return false;
        var pos = object.getBlockPos();
        poses.pushPose();
        try {
            poses.translate(pos.getX() - eye.x, pos.getY() - eye.y, pos.getZ() - eye.z);
            renderer.render(object, partial, poses, buffers, LevelRenderer.getLightColor(level, pos), OverlayTexture.NO_OVERLAY);
            return true;
        } finally {
            poses.popPose();
        }
    }

    public void finishLayer() {
        if (layerClip >= 0) {
            GL11.glDisable(GL30.GL_CLIP_DISTANCE0);
            layerClip = -1;
        }
    }
}

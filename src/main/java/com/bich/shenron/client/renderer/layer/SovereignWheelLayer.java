package com.bich.shenron.client.renderer.layer;

import com.bich.shenron.entity.ShenronBossEntity;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

import java.util.WeakHashMap;

/** Client only. Capture one posed torso, then submit after the body and shadow pass checks. */
public final class SovereignWheelLayer extends GeoRenderLayer<ShenronBossEntity> {
    public static final double RANGE_SQUARED = SovereignWheelMesh.RANGE * SovereignWheelMesh.RANGE;
    private static final ResourceLocation WHITE = ResourceLocation.fromNamespaceAndPath("neoforge","textures/white.png");
    // Match vanilla entityTranslucentEmissive, except that this ornament uses the
    // authored stroke order. Sorting coplanar strokes per frame changes their blend
    // order while turning and allocates temporary quad centers and index buffers.
    private static final class Material {
        static final RenderType TYPE = RenderType.create("shenron_sovereign_wheel",
                DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1 << 18, false, false,
                RenderType.CompositeState.builder()
                        .setShaderState(RenderStateShard.RENDERTYPE_ENTITY_TRANSLUCENT_EMISSIVE_SHADER)
                        .setTextureState(new RenderStateShard.TextureStateShard(WHITE, false, false))
                        .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                        .setDepthTestState(RenderStateShard.LEQUAL_DEPTH_TEST)
                        .setCullState(RenderStateShard.NO_CULL)
                        .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                        .setOverlayState(RenderStateShard.OVERLAY)
                        .createCompositeState(false));
    }

    // Entity.equals compares the numeric id, which may be recycled after changing worlds.
    // SynchedEntityData is unique to the loaded instance. Motion does not reference its key.
    private final WeakHashMap<SynchedEntityData,SovereignWheelMesh.Motion> clocks = new WeakHashMap<>();
    private final Matrix4f body = new Matrix4f(), inverse = new Matrix4f();
    private final Vector3f camera = new Vector3f();
    private final SovereignWheelVertices vertices = new SovereignWheelVertices();
    private boolean captured;

    public SovereignWheelLayer(GeoRenderer<ShenronBossEntity> renderer) {
        super(renderer);
    }

    public static boolean visible(ShenronBossEntity boss) {
        return boss.isPhase5() && boss.shouldRenderSovereign() && !boss.isShadowClone()
                && !boss.isPhase5Mirror() && !boss.isInvisible() && !boss.isCovenantSummoning()
                && !boss.isRemoved() && !boss.isDeathCharging() && !boss.isDeathLanding()
                && !boss.isDeathCinematic();
    }

    public void reset() { captured = false; }

    @Override
    public void renderForBone(PoseStack stack, ShenronBossEntity boss, GeoBone bone,
                              RenderType type, MultiBufferSource buffers, VertexConsumer consumer,
                              float partial, int light, int overlay) {
        if (captured || !"body".equals(bone.getName()) || bone.isHidden() || !visible(boss)
                || com.bich.shenron.client.renderer.ShaderPackState.shadowPass()) return;
        // GeckoLib has already applied root > pelvis > waist > body and moved away from
        // the pivot. Reapplying the yaw or the pivot here would displace the wheel.
        body.set(stack.last().pose());
        captured = true;
    }

    public void flush(ShenronBossEntity boss, float partial, MultiBufferSource buffers) {
        if (!captured) return;
        captured = false;
        if (!visible(boss)) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || boss.level() != mc.level) return;
        double scene = boss.isPhaseFiveAwakening() ? boss.getCinematicTicks(partial) : -1;
        if (scene >= 0 && !boss.canRenderRebirth()) return;
        double distance = boss.getPosition(partial).distanceToSqr(mc.gameRenderer.getMainCamera().getPosition());
        int setting = 2 - mc.options.particles().get().getId();
        if (SovereignWheelMesh.quality(distance,setting) < 0) return;

        var clock = clocks.computeIfAbsent(boss.getEntityData(), ignored -> new SovereignWheelMesh.Motion());
        clock.sample((double)mc.level.getGameTime() + partial, scene,
                boss.isAnnihilationCharging() || boss.isUltimateCasting() || boss.isRestoring() || boss.isFinalRage());
        if (clock.cinematic >= 0 && clock.cinematic <= SovereignWheelMesh.OPEN) return;
        inverse.set(body).invert().transformPosition(camera.zero());
        if (!camera.isFinite()) return;

        // Native emissive entity path, including Iris shader replacements. Depth-tested,
        // color-only writes, translucent, double-sided and not part of the outline pass.
        // Never bind a shader, alter GL state or flush the caller's MultiBufferSource here.
        VertexConsumer out = buffers.getBuffer(Material.TYPE);
        vertices.submit(out, body, clock, distance, setting, camera);
    }
}

package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.world.altar.AltarEncounter;
import com.bich.shenron.world.altar.CovenantPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

import static com.bich.shenron.world.altar.CovenantTimeline.*;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class CovenantRenderer {
    private static final Vec3 CENTER = AltarEncounter.anchor();
    private static final AABB BLADE_BOUNDS = new AABB(CENTER, CENTER.add(PORTAL_CENTER)).inflate(10, 3, 10);

    private CovenantRenderer() {}

    @SubscribeEvent
    public static void beginFrame(RenderFrameEvent.Pre event) {
        CovenantSwordRenderer.beginFrame();
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void render(RenderLevelStageEvent event) {
        if (!CinematicRenderPipeline.opaque(event)) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        var scene = CovenantPacket.scene(mc.level);
        if (scene == null) return;
        Vec3 camera = event.getCamera().getPosition();
        if (!visibleFrom(scene.altarLayout(), camera) || !event.getFrustum().isVisible(BLADE_BOUNDS)) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double age = mc.level.getGameTime() - scene.start() + (double) partial;
        var pose = event.getPoseStack();
        pose.pushPose();
        try {
            pose.translate(CENTER.x - camera.x, CENTER.y - camera.y, CENTER.z - camera.z);
            CovenantSwordRenderer.render(pose, mc.renderBuffers().bufferSource(), scene.id(), age, partial,
                    LevelRenderer.getLightColor(mc.level, BlockPos.containing(CENTER.add(0, 2, 0))));
        } finally {
            pose.popPose();
        }
    }

    @SubscribeEvent
    public static void fog(ViewportEvent.ComputeFogColor event) {
        var level = Minecraft.getInstance().level;
        if (level == null || event.getCamera().getFluidInCamera() != net.minecraft.world.level.material.FogType.NONE) return;
        var scene = CovenantPacket.scene(level);
        if (scene == null) return;
        Vec3 camera = event.getCamera().getPosition();
        if (!visibleFrom(scene.altarLayout(), camera)) return;
        double age = level.getGameTime() - scene.start() + event.getPartialTick();
        double falloff = 1 - Math.clamp(CAGE_BOUNDS.distanceToSqr(camera) / (72 * 72), 0, 1);
        float weight = (float) (CovenantVisuals.darkness(age) * falloff * (CinematicMaterials.reduced() ? .37 : .67));
        event.setRed(Mth.lerp(weight, event.getRed(), .031F));
        event.setGreen(Mth.lerp(weight, event.getGreen(), .016F));
        event.setBlue(Mth.lerp(weight, event.getBlue(), .063F));
    }
}

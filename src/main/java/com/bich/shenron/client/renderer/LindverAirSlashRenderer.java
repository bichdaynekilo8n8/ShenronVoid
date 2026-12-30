package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.animation.LindverWeaponPose;
import com.bich.shenron.combat.LindverAirSlashPacket;
import com.bich.shenron.combat.LindverAirSlashSystem;
import com.bich.shenron.combat.LindverEarlySkillRules;
import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.entity.LindverWeaponDefinition;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.GeoBone;

import java.util.HashMap;
import java.util.Map;


@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class LindverAirSlashRenderer {
    private static final int SILVER_CORE = 0xF5F5FF;
    private static final int VOID_EDGE = 0x220B35;
    private static final int[] RAIL_COLORS = {SILVER_CORE, 0xE4DFFF, VOID_EDGE, 0xBB77FF};
    private static final double MESH_HALF_WIDTH = InheritedSlashMesh.coordinate(InheritedSlashMesh.SEGMENTS, 0, 0);
    private static final int IMPACT_TICKS = 7;
    private static final Map<Integer, Segment> SEGMENTS = new HashMap<>();
    private static ClientLevel level;

    private record Segment(LindverAirSlashPacket shot, long received, Vec3 trailStart,
                           Vec3 end, Matrix4f frame, AABB bounds) {}

    private LindverAirSlashRenderer() {}

    @SubscribeEvent
    public static void receive(LindverAirSlashPacket.Received event) {
        ClientLevel current = Minecraft.getInstance().level;
        resetLevel(current);
        var shot = event.packet;
        if (current == null || !current.dimension().location().equals(shot.dimension())) return;
        // Flight may arrive before entity metadata for the same server tick.
        if (current.getEntity(shot.casterId()) instanceof LindverEntity caster)
            caster.onAirSlashReleaseReceived();
        Segment previous = SEGMENTS.get(shot.casterId());
        Vec3 trail = shot.from();
        if (previous != null && previous.shot().age() + 1 == shot.age()
                && previous.end().distanceToSqr(shot.from()) < 0.01D)
            trail = previous.shot().from();

        Vec3 end = shot.to();
        if (shot.impact() && !(previous != null && previous.shot().impact() && previous.shot().equals(shot))) {
            var owner = current.getEntity(shot.casterId());
            var id = owner == null ? new java.util.UUID(0x4c494e445645524cL, shot.casterId()) : owner.getUUID();
            if (LindverRenderer.standalone(current, shot.casterId())) {
                BossCombatVfx.cue(current, "impact", id, current.getGameTime() - shot.age(), current.getGameTime(), end,
                    IMPACT_TICKS, .65, null, false, SharedVfx.Profile.SHADOW);
            }
        }
        Vec3 depth = shot.span().cross(shot.forward());
        Matrix4f frame = new Matrix4f()
                .m00((float) shot.span().x).m01((float) shot.span().y).m02((float) shot.span().z)
                .m10((float) shot.forward().x).m11((float) shot.forward().y).m12((float) shot.forward().z)
                .m20((float) depth.x).m21((float) depth.y).m22((float) depth.z);
        SEGMENTS.put(shot.casterId(), new Segment(shot, current.getGameTime(), trail, end, frame,
                new AABB(trail, end).inflate(shot.impact() ? 3.0D : 1.0D)));
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        resetLevel(Minecraft.getInstance().level);
        if (level != null) {
            long now = level.getGameTime();
            SEGMENTS.values().removeIf(segment -> now - segment.received()
                    >= (segment.shot().impact() ? IMPACT_TICKS + 1 : 2));
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        resetLevel(null);
    }

    private static void resetLevel(ClientLevel current) {
        if (level != current) {
            SEGMENTS.clear();
            level = current;
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (!SkillMeshes.frame(event)
                || SEGMENTS.isEmpty() || level != Minecraft.getInstance().level) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        for (Segment segment : SEGMENTS.values()) {
            if (!event.getFrustum().isVisible(segment.bounds())) continue;
            var shot = segment.shot();
            double distance = segment.end().distanceTo(event.getCamera().getPosition());
            if (distance > 104) continue;
            double age = Math.max(0, level.getGameTime() - segment.received() + partial);
            Vec3 center = shot.from().lerp(segment.end(), Math.min(age, 1));
            double radius = LindverAirSlashSystem.BLADE_RADIUS;
            if (shot.impact() && (age >= 1 || shot.distance() < .001F)) {
                SkillMeshes.surface(SkillMeshes.Asset.INHERITED_IMPACT, shot.casterId(), center, shot.forward(),
                        radius, radius, 1 - (age - 1) / IMPACT_TICKS, age, SkillMeshes.Priority.CUE);
            } else {
                double scale = radius / MESH_HALF_WIDTH;
                SovereignAssetRenderer.submitRotated(SkillMeshes.Asset.INHERITED_EDGE, shot.casterId(), center,
                        segment.frame().getNormalizedRotation(new org.joml.Quaternionf()), scale, scale, scale,
                        Math.clamp(2 - age, 0, 1), SkillMeshes.Priority.CUE, distance);
                PhotonSkillVfx.trail(level, new SkillMeshes.Key(shot.casterId(), 0, 7), center, 5,
                        (float) radius * .35f, "textures/vfx/inherited_slash/trail.png");
            }
        }
    }

    static void charge(LindverEntity caster, float partial, GeoBone blade, Matrix4f modelMatrix,
                       PoseStack stack, MultiBufferSource buffers) {
        if (blade == null || caster.getEarlySkillPose() != LindverEarlySkillRules.POSE_AIR_SLASH
                || !caster.isAlive()) return;
        double elapsed = caster.getAirSlashTime(partial);
        if (elapsed >= LindverAirSlashSystem.RELEASE_TICK) return;
        double power = Mth.clamp(elapsed / LindverAirSlashSystem.RELEASE_TICK, 0, 1);
        double tip = LindverWeaponDefinition.NATIVE_TIP;
        double root = tip * 0.38D;
        double end = Mth.lerp(Math.sqrt(power), root + 0.16D, tip);
        stack.pushPose();
        stack.last().pose().set(modelMatrix);
        Matrix4f local = LindverWeaponPose.modelTransform(blade)
                .translate(blade.getPivotX(), blade.getPivotY(), blade.getPivotZ());
        Vector3f grip = local.getTranslation(new Vector3f()).div(16);
        local.setTranslation(grip);
        stack.mulPose(local);
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        var matrix = stack.last().pose();
        var a = camera.add(new Vec3(matrix.transformPosition(new Vector3f(0, (float) root, 0))));
        var b = camera.add(new Vec3(matrix.transformPosition(new Vector3f(0, (float) end, 0))));
        stack.popPose();
        SkillMeshes.beam(SkillMeshes.Asset.ABSORPTION_FLOW, caster.getUUID(), a, b, .04 + power * .06,
                .16 + power * .82, elapsed, SkillMeshes.Priority.BODY);
    }
}

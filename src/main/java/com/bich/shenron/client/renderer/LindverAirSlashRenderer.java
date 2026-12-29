package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.animation.LindverWeaponPose;
import com.bich.shenron.combat.LindverAirSlashPacket;
import com.bich.shenron.combat.LindverAirSlashSystem;
import com.bich.shenron.combat.LindverEarlySkillRules;
import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.entity.LindverWeaponDefinition;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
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

import static com.bich.shenron.client.renderer.ShenronVfxGeometry.*;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class LindverAirSlashRenderer {
    private static final int SILVER_CORE = 0xF5F5FF;
    private static final int VIOLET = 0xAE62FF;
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
        if (!CinematicRenderPipeline.translucent(event)
                || SEGMENTS.isEmpty() || level != Minecraft.getInstance().level) return;
        var mc = Minecraft.getInstance();
        var buffers = mc.renderBuffers().bufferSource();
        var stack = event.getPoseStack();
        Vec3 camera = event.getCamera().getPosition();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        VertexConsumer out = null;
        for (Segment segment : SEGMENTS.values()) {
            if (!event.getFrustum().isVisible(segment.bounds())) continue;
            var shot = segment.shot();
            double distanceSq = segment.end().distanceToSqr(camera);
            if (distanceSq > 104 * 104) continue;
            int detail = distanceSq < 32 * 32 && mc.options.particles().get().getId() == 0 ? 1 : 2;
            double age = Math.max(0, level.getGameTime() - segment.received() + partial);

            if (out == null) out = buffers.getBuffer(SILVER);
            double fraction = Math.min(age, 1);
            Vec3 center = shot.from().lerp(segment.end(), fraction);
            stack.pushPose();
            stack.translate(center.x - camera.x, center.y - camera.y, center.z - camera.z);
            stack.mulPose(segment.frame());
            if (shot.impact() && (age >= 1 || shot.distance() < 0.001F)) {
                impact(out, stack, Math.min(IMPACT_TICKS, Math.max(0, age - 1)), detail);
            } else {
                double fade = Math.min(1, 2 - age);
                double trail = center.distanceTo(segment.trailStart());
                flight(out, stack, shot.age() + fraction, fade, trail, detail);
            }
            stack.popPose();
        }
        if (out != null) buffers.endBatch(SILVER);
    }

    private static void flight(VertexConsumer out, PoseStack stack, double time,
                               double fade, double trail, int detail) {
        for (int i = detail == 1 ? 3 : 2; i >= 1; i--) {
            double offset = i * 0.48D;
            if (trail >= offset) crescent(out, stack, -offset, 1 - i * 0.11D,
                    fade * 0.43D / i, 2, true);
        }
        crescent(out, stack, 0, 1, fade, detail, false);
        cuttingEdge(out, stack, fade, detail);
        if (detail == 1 && trail > 0.4D) {
            double length = Math.min(1.2D, trail);
            helix(out, stack, 0, -length, 0.28D, time * 1.4D, 0.012,
                    color(fade * 0.60D, VIOLET));
            shortBolt(out, stack, new Vec3(-0.43D, -0.17D, 0.01D),
                    new Vec3(0.36D, -Math.min(0.9D, trail), 0.06D),
                    (long) (time * 2), 0.013D, 0.085D, color(fade * 0.85D, SILVER_CORE));
        }
    }

    private static void cuttingEdge(VertexConsumer out, PoseStack stack, double opacity, int stride) {
        // A silver strip on either bevel keeps the edge visible from above and below.
        int tint = color(opacity * 0.96D, SILVER_CORE);
        for (int bevel = 1; bevel <= 3; bevel += 2) {
            for (int i = 0; i < InheritedSlashMesh.SEGMENTS; i += stride) {
                int next = i + stride;
                edgeVertex(out, stack, i, bevel, 0, tint);
                edgeVertex(out, stack, next, bevel, 0, tint);
                edgeVertex(out, stack, i, bevel, 0.42D, tint);
                edgeVertex(out, stack, next, bevel, 0, tint);
                edgeVertex(out, stack, next, bevel, 0.42D, tint);
                edgeVertex(out, stack, i, bevel, 0.42D, tint);
            }
        }
    }

    private static void edgeVertex(VertexConsumer out, PoseStack stack, int section, int bevel,
                                   double depth, int tint) {
        float x = (float) (InheritedSlashMesh.coordinate(section, 0, 0)
                * LindverAirSlashSystem.BLADE_RADIUS / MESH_HALF_WIDTH);
        double chord = Mth.lerp(depth, InheritedSlashMesh.coordinate(section, 0, 1),
                InheritedSlashMesh.coordinate(section, bevel, 1));
        float y = (float) (0.002D - chord * LindverAirSlashSystem.BLADE_CHORD * 2);
        float z = (float) (InheritedSlashMesh.coordinate(section, bevel, 2) * depth
                * (LindverAirSlashSystem.BLADE_DEPTH / 0.065D));
        ShenronVfxGeometry.surface(out.addVertex(stack.last(), x, y, z).setColor(tint));
    }

    private static void crescent(VertexConsumer out, PoseStack stack, double offset, double scale,
                                 double opacity, int stride, boolean echo) {
        for (int i = 0; i < InheritedSlashMesh.SEGMENTS; i += stride) {
            int next = i + stride;
            for (int rail = 0; rail < 4; rail++) {
                int edge = (rail + 1) % 4;
                rail(out, stack, i, rail, offset, scale, opacity, echo);
                rail(out, stack, next, rail, offset, scale, opacity, echo);
                rail(out, stack, i, edge, offset, scale, opacity, echo);
                rail(out, stack, i, edge, offset, scale, opacity, echo);
                rail(out, stack, next, rail, offset, scale, opacity, echo);
                rail(out, stack, next, edge, offset, scale, opacity, echo);
            }
        }
    }

    private static void rail(VertexConsumer out, PoseStack stack, int section, int edge,
                             double offset, double scale, double opacity, boolean echo) {
        float x = (float) (InheritedSlashMesh.coordinate(section, edge, 0)
                * (LindverAirSlashSystem.BLADE_RADIUS / MESH_HALF_WIDTH) * scale);
        float y = (float) (offset - InheritedSlashMesh.coordinate(section, edge, 1)
                * LindverAirSlashSystem.BLADE_CHORD * 2 * scale);
        float z = (float) (InheritedSlashMesh.coordinate(section, edge, 2)
                * (LindverAirSlashSystem.BLADE_DEPTH / 0.065D) * scale);
        double taper = 0.2D + 0.8D * InheritedSlashMesh.opacity(section);
        int tint = echo && edge != 2 ? VIOLET : RAIL_COLORS[edge];
        ShenronVfxGeometry.surface(out.addVertex(stack.last(), x, y, z).setColor(color(opacity * taper, tint)));
    }

    private static void impact(VertexConsumer out, PoseStack stack, double age, int detail) {
        double fade = 1 - age / IMPACT_TICKS;
        crescent(out, stack, -0.025D, 0.82D + age * 0.07D, fade, detail, false);
        ring(out, stack, 0.24D + age * 0.28D, 0.02D + fade * 0.035D,
                24 / detail, 0, color(fade * 0.80D, VIOLET));
        ring(out, stack, 0.21D + age * 0.27D, 0.012D,
                24 / detail, 0, color(fade * 0.72D, SILVER_CORE));

        int count = detail == 1 ? 11 : 6;
        for (int i = 0; i < count; i++) {
            double angle = i * 2.399963D;
            double speed = 0.09D + (i % 4) * 0.045D;
            Vec3 point = new Vec3(Math.cos(angle) * (0.30D + age * speed),
                    -0.035D - age * (0.04D + 0.022D * (i % 3)), Math.sin(angle) * (0.05D + age * speed));
            Vec3 tip = point.add(Math.cos(angle) * 0.28D, 0.025D, Math.sin(angle) * 0.28D);
            Vec3 bevel = point.add(-Math.sin(angle) * 0.065D, -0.065D, Math.cos(angle) * 0.065D);
            tri(out, stack, point, tip, bevel, color(fade, i % 3 == 0 ? VIOLET : SILVER_CORE));
            tri(out, stack, point, bevel, tip.add(0, -0.12D, 0), color(fade, VOID_EDGE));
        }
    }

    /** Charge geometry uses the same animated weapon transform as the model's steel. */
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
        VertexConsumer out = buffers.getBuffer(SILVER);
        double glow = 0.16D + power * 0.82D;
        for (int side = -1; side <= 1; side += 2) {
            double z = side * 0.08D;
            double width = 0.04D + power * 0.06D;
            Vec3 base = new Vec3(0, root, z);
            Vec3 flare = new Vec3(0, end, z);
            Vec3 left = new Vec3(-width, Mth.lerp(0.34D, root, end), z);
            Vec3 right = new Vec3(width, left.y, z);
            tri(out, stack, base, left, flare, color(glow, VIOLET));
            tri(out, stack, base, flare, right, color(glow, SILVER_CORE));
        }
        helix(out, stack, root, end, 0.205D, -elapsed * 1.28D, 0.022D, color(glow, VIOLET));
        helix(out, stack, root, end, 0.145D, -elapsed * 1.28D + Math.PI, 0.014D,
                color(glow, SILVER_CORE));
        stack.popPose();
    }

    private static void helix(VertexConsumer out, PoseStack stack, double start, double end,
                              double radius, double phase, double width, int tint) {
        Vec3 previous = new Vec3(Math.cos(phase) * radius, start, Math.sin(phase) * radius);
        for (int i = 1; i <= 18; i++) {
            double fraction = i / 18.0D;
            double angle = phase + fraction * Math.PI * 3;
            Vec3 next = new Vec3(Math.cos(angle) * radius, Mth.lerp(fraction, start, end),
                    Math.sin(angle) * radius);
            line(out, stack, previous, next, width, tint);
            previous = next;
        }
    }
}

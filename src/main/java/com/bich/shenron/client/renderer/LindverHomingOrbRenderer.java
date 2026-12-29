package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.LindverHomingBarragePacket;
import com.bich.shenron.combat.LindverHomingBarragePacket.Stage;
import com.bich.shenron.combat.LindverHomingBarrageSystem;
import com.bich.shenron.combat.LindverLateSkillRules;
import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.entity.LindverHomingOrbEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.UUID;

import static com.bich.shenron.client.renderer.ShenronVfxGeometry.*;

/** The tracked entity supplies the live body and curved trail. All orbs share one batch per material. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class LindverHomingOrbRenderer extends EntityRenderer<LindverHomingOrbEntity> {
    private static final int INK = 0x210a3b, PLUM = 0x65369e, VIOLET = 0xb370ff, WHITE = 0xf6dcff;
    private static final int MAX_CUES = 128;
    private static final double GOLDEN_ANGLE = Math.PI * (3 - Math.sqrt(5));
    private static final ArrayList<Orb> FRAME_ORBS = new ArrayList<>();
    private static final LinkedHashMap<UUID, Charge> CHARGES = new LinkedHashMap<>();
    private static final LinkedHashMap<Key, LindverHomingBarragePacket> CUES = new LinkedHashMap<>();
    private static ClientLevel level;

    private record Orb(LindverHomingOrbEntity entity, Vec3 position, Vec3 heading, double time) {}
    private record Charge(Vec3 position, Vec3 heading, long start, long seen, long released) {}
    private record Key(UUID actor, long serial) {}

    public LindverHomingOrbRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0;
    }

    @Override public ResourceLocation getTextureLocation(LindverHomingOrbEntity entity) {
        return VoidOrbMesh.ORB_HALO_TEXTURE;
    }

    @Override
    public boolean shouldRender(LindverHomingOrbEntity orb, Frustum frustum, double x, double y, double z) {
        if (!orb.shouldRender(x, y, z)) return false;
        var bounds = new AABB(orb.getPosition(0), orb.position()).inflate(.75);
        for (int i = 0; i < orb.trailSize(); i++) {
            Vec3 point = orb.trailPoint(i);
            bounds = bounds.minmax(new AABB(point, point).inflate(.20));
        }
        return frustum.isVisible(bounds);
    }

    @Override
    public void render(LindverHomingOrbEntity orb, float yaw, float partial, PoseStack pose,
                       MultiBufferSource buffers, int light) {
        if (!CinematicRenderPipeline.mainView() || orb.isRemoved() || orb.isInvisible() || level != orb.level()
                || CUES.containsKey(new Key(orb.getUUID(), Long.MIN_VALUE))) return;
        FRAME_ORBS.add(new Orb(orb, orb.getPosition(partial), orb.visualDirection(partial),
                orb.tickCount + partial + (orb.getId() & 15)));
    }

    static void observeCharge(LindverEntity caster, float partial) {
        int pose = caster.getLateSkillPose();
        if ((pose != LindverLateSkillRules.BARRAGE_RISE && pose != LindverLateSkillRules.BARRAGE_HOVER)
                || level != caster.level() || !caster.isAlive() || caster.isInvisible() || !CinematicRenderPipeline.mainView()) return;
        var eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        if (caster.distanceToSqr(eye) > 48 * 48) return;
        long now = level.getGameTime();
        UUID actor = caster.getUUID();
        var last = CHARGES.get(actor);
        if (last == null && CHARGES.size() >= 16) CHARGES.pollFirstEntry();
        Vec3 heading = caster.getViewVector(partial);
        Vec3 position = caster.usesShenronCombatVisuals()
                ? caster.getPosition(partial).add(0, caster.getBbHeight() * .72, 0)
                : CastingSocketLayer.point(caster, com.bich.shenron.combat.CastingSockets.Socket.CHEST, partial, null);
        if (position == null) return;
        CHARGES.put(actor, new Charge(position, heading, last == null ? now : last.start, now,
                last == null ? Long.MIN_VALUE : last.released));
    }

    @SubscribeEvent
    public static void receive(LindverHomingBarragePacket.Received event) {
        reset(Minecraft.getInstance().level);
        var cue = event.cue;
        if (level == null || !level.dimension().location().equals(cue.dimension())) return;
        long age = level.getGameTime() - cue.tick();
        if (age < -5 || age >= cue.stage().life()) return;
        var key = new Key(cue.actor(), switch (cue.stage()) {
            case BLOCK, TARGET -> Long.MIN_VALUE;
            case DIVE -> Long.MIN_VALUE + 1;
            default -> cue.tick();
        });
        if (CUES.containsKey(key)) return;
        if (cue.stage() == Stage.VOLLEY) {
            var charge = CHARGES.get(cue.actor());
            if (charge != null)
                CHARGES.put(cue.actor(), new Charge(charge.position, charge.heading, charge.start, charge.seen, cue.tick()));
        }
        if (cue.stage() == Stage.SLAM) CUES.remove(new Key(cue.actor(), Long.MIN_VALUE + 1));
        if (CUES.size() >= MAX_CUES) CUES.pollFirstEntry();
        CUES.put(key, cue);
    }

    @SubscribeEvent
    public static void frame(RenderFrameEvent.Pre event) {
        reset(Minecraft.getInstance().level);
        FRAME_ORBS.clear();
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        reset(Minecraft.getInstance().level);
        if (level == null) return;
        long now = level.getGameTime();
        CHARGES.values().removeIf(charge -> now - charge.seen > 2);
        CUES.values().removeIf(cue -> now - cue.tick() >= cue.stage().life()
                || cue.stage() == Stage.DIVE && now - cue.tick() > 4 && !isDiving(cue));
    }

    private static boolean isDiving(LindverHomingBarragePacket cue) {
        return level.getEntity(cue.entityId()) instanceof LindverEntity caster && caster.getUUID().equals(cue.actor())
                && caster.isAlive() && caster.getLateSkillPose() == LindverLateSkillRules.BARRAGE_DIVE;
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        reset(null);
    }

    private static void reset(ClientLevel current) {
        if (level == current) return;
        level = current;
        FRAME_ORBS.clear();
        CHARGES.clear();
        CUES.clear();
    }

    @SubscribeEvent
    public static void renderWorld(RenderLevelStageEvent event) {
        if (level == null || (FRAME_ORBS.isEmpty() && CUES.isEmpty() && CHARGES.isEmpty())
                || !CinematicRenderPipeline.translucent(event)) return;
        Vec3 eye = event.getCamera().getPosition();
        long tick = level.getGameTime();
        double now = tick + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        boolean reduced = CinematicMaterials.reduced();
        var batches = CinematicMaterials.SHEETS;
        var pose = new PoseStack();

        for (var orb : FRAME_ORBS) {
            if (orb.position.distanceToSqr(eye) < .14) continue;
            if (!orb.entity().usesShenronCombatVisuals()) {
                BossCombatVfx.orb(pose, batches, Vec3.ZERO, orb.position.subtract(eye), SharedVfx.Profile.SHADOW,
                        orb.time, .445, .9, orb.entity.getId());
                continue;
            }
            push(pose, orb.position.subtract(eye));
            VoidOrbMesh.orient(pose, orb.heading);
            pose.mulPose(Axis.ZP.rotation((float) (orb.time * .20)));
            VoidOrbMesh.homingCore(batches.getBuffer(VoidOrbMesh.ORB_CORE), pose, .285 + .024 * Math.sin(orb.time * .55));
            pose.popPose();
        }
        batches.endBatch(VoidOrbMesh.ORB_CORE);

        var ribbon = batches.getBuffer(CinematicMaterials.FLOW);
        for (var orb : FRAME_ORBS) tail(ribbon, pose, orb, eye, reduced, false);
        batches.endBatch(CinematicMaterials.FLOW);

        var halo = batches.getBuffer(VoidOrbMesh.ORB_HALO);
        for (var orb : FRAME_ORBS) {
            if (orb.position.distanceToSqr(eye) < .14) continue;
            if (!orb.entity().usesShenronCombatVisuals()) continue;
            var at = orb.position.subtract(eye);
            CinematicMaterials.mistCard(halo, pose, at, Vec3.ZERO, .61, .61, orb.time * .15,
                    color(.46, INK), LightTexture.FULL_BRIGHT);
            CinematicMaterials.mistCard(halo, pose, at, Vec3.ZERO, .45, .45, -orb.time * .13,
                    color(.42, VIOLET), LightTexture.FULL_BRIGHT);
        }
        batches.endBatch(VoidOrbMesh.ORB_HALO);

        var mesh = batches.getBuffer(SILVER);
        for (var orb : FRAME_ORBS) {
            tail(mesh, pose, orb, eye, reduced, true);
            if (!orb.entity().usesShenronCombatVisuals()) continue;
            if (orb.position.distanceToSqr(eye) < .14) continue;
            push(pose, orb.position.subtract(eye));
            VoidOrbMesh.orient(pose, orb.heading);
            pose.mulPose(Axis.ZP.rotation((float) (orb.time * -.25)));
            VoidOrbMesh.homingShell(mesh, pose, .445, orb.time, .94, !reduced && orb.position.distanceToSqr(eye) < 24 * 24);
            pose.popPose();
        }
        for (var charge : CHARGES.values()) if (charge.seen == tick) drawCharge(mesh, pose, charge, now, eye, reduced);
        int detailedContacts = 0;
        for (var cue : CUES.values()) {
            var at = cue.position();
            double range = LindverHomingBarragePacket.RANGE;
            if (at.distanceToSqr(eye) > range * range) continue;
            double extent = cue.stage() == Stage.DIVE || cue.stage() == Stage.SLAM ? 3 : 2;
            var frustum = event.getFrustum();
            if (frustum != null && !frustum.isVisible(new AABB(at, at).inflate(extent))) continue;
            boolean contact = cue.stage() == Stage.BLOCK || cue.stage() == Stage.TARGET;
            boolean lightContact = contact && (reduced || at.distanceToSqr(eye) > 28 * 28 || detailedContacts++ >= 5);
            drawCue(mesh, pose, cue, at.subtract(eye), Math.max(0, now - cue.tick()), reduced || lightContact);
        }
        batches.endBatch(SILVER);
        FRAME_ORBS.clear();
    }

    private static void push(PoseStack pose, Vec3 at) {
        pose.pushPose();
        pose.translate(at.x, at.y, at.z);
    }

    private static void tail(VertexConsumer out, PoseStack pose, Orb orb, Vec3 eye, boolean reduced, boolean core) {
        Vec3 previous = orb.position.subtract(eye);
        double traveled = 0, limit = reduced ? 5.2 : 8.2;
        for (int i = 0; i < orb.entity.trailSize(); i++) {
            Vec3 next = orb.entity.trailPoint(i).subtract(eye);
            double step = previous.distanceTo(next);
            if (step < .006) continue;
            double distance = Math.min(traveled + step, limit);
            if (distance < traveled + step) next = previous.lerp(next, (distance - traveled) / step);
            float a = (float) (traveled / limit), b = (float) (distance / limit);
            if (core) {
                VoidOrbMesh.trailCore(out, pose, previous, next, .092 * (1 - a), .092 * (1 - b),
                        color(.95 * (1 - a), WHITE), color(.90 * (1 - b), VIOLET));
            } else {
                CinematicMaterials.ribbon(out, pose, previous, next, Vec3.ZERO, .32 * (1 - a), .32 * (1 - b),
                        a, b, color(.68 * (1 - a), PLUM), color(.58 * (1 - b), INK));
            }
            if (distance == limit) break;
            previous = next;
            traveled = distance;
        }
    }

    private static void drawCharge(VertexConsumer out, PoseStack pose, Charge charge, double now, Vec3 eye, boolean reduced) {
        double time = Math.max(0, now - charge.start);
        double release = charge.released == Long.MIN_VALUE ? 1 : Math.clamp((now - charge.released) / 5, 0, 1);
        double power = Math.clamp((time + 1) / 13, .18, 1) * (.45 + release * .55);
        push(pose, charge.position.subtract(eye));
        VoidOrbMesh.orient(pose, charge.heading);
        VoidOrbMesh.homingShell(out, pose, .43 + .48 * power, time * .8, .84 * power, !reduced);
        for (int i = 0; i < (reduced ? 3 : 5); i++) {
            double angle = i * Math.TAU / (reduced ? 3 : 5) + time * .29;
            double spread = .78 + .72 * (1 - power);
            Vec3 outer = new Vec3(Math.cos(angle) * spread, Math.sin(angle) * spread, -.27);
            Vec3 inner = outer.scale(.42).add(0, 0, .35);
            boundedBolt(out, pose, outer, inner, i + (long) time / 3 * 37,
                    3, .048, .12, color(.90 * power, i % 2 == 0 ? VIOLET : WHITE));
        }
        pose.popPose();
    }

    private static void drawCue(VertexConsumer out, PoseStack pose, LindverHomingBarragePacket cue, Vec3 at,
                                double age, boolean reduced) {
        double t = age / cue.stage().life();
        if (t >= 1) return;
        if (cue.stage() == Stage.BLOCK) at = at.add(cue.axis().scale(.032));
        push(pose, at);
        double fade = (1 - t) * (1 - t);
        switch (cue.stage()) {
            case VOLLEY -> {
                VoidOrbMesh.orient(pose, cue.axis());
                pose.mulPose(Axis.XP.rotationDegrees(90));
                ring(out, pose, .56 + t * .66, .070, 24, age * .063, color(fade * .86, VIOLET));
                ring(out, pose, .37 + t * .64, .024, 16, 0, color(fade * .90, WHITE));
            }
            case DIVE -> {
                pose.translate(0, .06, 0);
                double radius = LindverHomingBarrageSystem.SLAM_RADIUS;
                ring(out, pose, radius - .040, .040, 32, 0, color(.60 + .20 * Math.sin(age * .59), WHITE));
                ring(out, pose, radius * .77, .045, 24, age * .1, color(.59, VIOLET));
            }
            case SLAM -> {
                pose.translate(0, .08, 0);
                double radius = (.45 + (LindverHomingBarrageSystem.SLAM_RADIUS - .45) * (1 - fade));
                ring(out, pose, radius, .078, 36, 0, color(fade * .93, WHITE));
                ring(out, pose, radius * .72, .049, 22, age * .07, color(fade, VIOLET));
                fragments(out, pose, t, 1.65, reduced ? 6 : 12, false, cue.actor().hashCode());
            }
            case BLOCK, TARGET -> {
                VoidOrbMesh.orient(pose, cue.axis());
                boolean block = cue.stage() == Stage.BLOCK;
                double radius = (.26 + (1 - fade) * (cue.strength() > 0 ? .70 : .48));
                VoidOrbMesh.homingShell(out, pose, radius, age, fade, !reduced);
                pose.mulPose(Axis.XP.rotationDegrees(90));
                ring(out, pose, radius * 1.23, .041, 16, 0, color(fade, WHITE));
                pose.mulPose(Axis.XP.rotationDegrees(-90));
                fragments(out, pose, t, cue.strength() > 0 ? .98 : .68, reduced ? 4 : 8,
                        block, cue.actor().hashCode());
            }
        }
        pose.popPose();
    }

    private static void fragments(VertexConsumer out, PoseStack pose, double t, double span, int count,
                                  boolean outward, int seed) {
        double phase = (seed & 255) * .17;
        for (int i = 0; i < count; i++) {
            double a = i * GOLDEN_ANGLE + phase;
            double z = (i + .5) / count;
            Vec3 ray = new Vec3(Math.cos(a), Math.sin(a), outward ? z + .22 : 2 * z - 1).normalize();
            Vec3 head = ray.scale(.18 + span * (1 - (1 - t) * (1 - t)) * (.62 + .12 * (i % 4)));
            Vec3 tip = head.add(ray.scale(.32 * (1 - t)));
            Vec3 fin = head.add(-ray.y * .14 * (1 - t), ray.x * .14 * (1 - t), 0);
            tri(out, pose, head, fin, tip, color((1 - t) * .80, i % 3 == 0 ? WHITE : VIOLET));
        }
    }
}

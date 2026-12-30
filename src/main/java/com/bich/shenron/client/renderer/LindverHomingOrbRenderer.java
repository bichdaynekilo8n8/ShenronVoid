package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.LindverHomingBarragePacket;
import com.bich.shenron.combat.LindverHomingBarragePacket.Stage;
import com.bich.shenron.combat.LindverHomingBarrageSystem;
import com.bich.shenron.combat.LindverLateSkillRules;
import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.entity.LindverHomingOrbEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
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


/** The tracked entity supplies the live body and curved trail. All orbs share one batch per material. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class LindverHomingOrbRenderer extends EntityRenderer<LindverHomingOrbEntity> {
    private static final int MAX_CUES = 128;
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
        return SharedVfxArt.texture("particle/void_pulse_core");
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
                || !SkillMeshes.frame(event)) return;
        Vec3 eye = event.getCamera().getPosition();
        long tick = level.getGameTime();
        double now = tick + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        for (var orb : FRAME_ORBS) {
            if (orb.position.distanceToSqr(eye) < .14) continue;
            var id = orb.entity.getUUID();
            SkillMeshes.model(SkillMeshes.Asset.ORB_CORE, id, orb.position, orb.heading,
                    .31, .31, .31, .95, orb.time, SkillMeshes.Priority.CUE);
            if (!CinematicMaterials.reduced())
                SkillMeshes.model(SkillMeshes.Asset.ORB_PLASMA, id, orb.position, orb.heading,
                        .445, .445, .445, .78, orb.time, SkillMeshes.Priority.BODY);
        }
        FRAME_ORBS.clear();
        CHARGES.forEach((owner, charge) -> {
            if (charge.seen != tick) return;
            double time = Math.max(0, now - charge.start);
            double release = charge.released == Long.MIN_VALUE ? 1 : Math.clamp((now - charge.released) / 5, 0, 1);
            double power = Math.clamp((time + 1) / 13, .18, 1) * (.45 + release * .55);
            double size = .43 + .48 * power;
            SkillMeshes.model(SkillMeshes.Asset.BEAM_CHARGE, owner, charge.position, charge.heading,
                    size, size, size, .84 * power, time, SkillMeshes.Priority.BODY);
        });
        for (var cue : CUES.values()) {
            var at = cue.position();
            double age = Math.max(0, now - cue.tick());
            double t = age / cue.stage().life();
            if (t >= 1 || at.distanceToSqr(eye) > Math.pow(LindverHomingBarragePacket.RANGE, 2)) continue;
            double fade = (1 - t) * (1 - t);
            double radius = LindverHomingBarrageSystem.SLAM_RADIUS;
            switch (cue.stage()) {
                case VOLLEY -> SkillMeshes.surface(SkillMeshes.Asset.ORB_BURST, cue, at, cue.axis(),
                        .56 + t * .66, .56 + t * .66, fade, age, SkillMeshes.Priority.BODY);
                case DIVE -> SkillMeshes.ground(SkillMeshes.Asset.LINDVER_SIGIL, cue, at.add(0, .06, 0),
                        radius, radius, .6 + .2 * Math.sin(age * .59), age, SkillMeshes.Priority.CUE);
                case SLAM -> {
                    double reach = .45 + (radius - .45) * (1 - fade);
                    SkillMeshes.ground(SkillMeshes.Asset.AWAKENING_SHOCK, cue, at.add(0, .08, 0),
                            reach, reach, fade, age, SkillMeshes.Priority.CUE);
                }
                case BLOCK, TARGET -> {
                    double reach = .26 + (1 - fade) * (cue.strength() > 0 ? .70 : .48);
                    SkillMeshes.surface(SkillMeshes.Asset.BARRAGE_IMPACT, cue, at.add(cue.axis().scale(.032)),
                            cue.axis(), reach, reach, fade, age, SkillMeshes.Priority.BODY);
                }
            }
        }
    }
}

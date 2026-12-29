package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.InjuryMarkPacket;
import com.bich.shenron.combat.ShenronInjuryRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.LinkedHashMap;
import java.util.UUID;

/** Persistent status visuals follow tracked entities and fade when the server clears Injury. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class InjuryMarkRenderer {
    private static final int FADE_TICKS = 12, MAX_RENDERED = 24;
    private static final LinkedHashMap<UUID, Mark> MARKS = new LinkedHashMap<>();
    private static ClientLevel level;
    private static long clock;

    private static final class Mark {
        final int entity;
        final UUID victim;
        int stacks;
        long received, removed = Long.MAX_VALUE;
        boolean seen;

        Mark(InjuryMarkPacket packet) {
            entity = packet.entity();
            victim = packet.victim();
            update(packet.stacks());
        }

        void update(int next) {
            if (next == 0) {
                if (removed == Long.MAX_VALUE) removed = clock;
                return;
            }
            stacks = Math.min(ShenronInjuryRules.MAX_STACKS, next);
            received = clock;
            removed = Long.MAX_VALUE;
        }

        LivingEntity living() {
            return level.getEntity(entity) instanceof LivingEntity living && living.getUUID().equals(victim)
                    ? living : null;
        }
    }

    private InjuryMarkRenderer() {}

    @SubscribeEvent
    public static void receive(InjuryMarkPacket.Received event) {
        reset(Minecraft.getInstance().level);
        if (level == null) return;
        var p = event.packet;
        Mark mark = MARKS.get(p.victim());
        if (mark != null && mark.entity == p.entity()) mark.update(p.stacks());
        else if (p.stacks() > 0) MARKS.put(p.victim(), new Mark(p));
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        reset(mc.level);
        if (level == null || mc.isPaused()) return;
        clock++;
        var iterator = MARKS.values().iterator();
        while (iterator.hasNext()) {
            var mark = iterator.next();
            var living = mark.living();
            if (clock - mark.removed >= FADE_TICKS || (living == null
                    ? mark.seen || clock - mark.received > 20 : !living.isAlive())) iterator.remove();
            else if (living != null) mark.seen = true;
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        reset(null);
    }

    private static void reset(ClientLevel current) {
        if (level == current) return;
        level = current;
        MARKS.clear();
        clock = 0;
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        var mc = Minecraft.getInstance();
        if (!CinematicRenderPipeline.translucent(event) || level != mc.level || level == null) return;
        var view = event.getCamera().getPosition();
        var pose = event.getPoseStack();
        var buffers = mc.renderBuffers().bufferSource();
        var out = buffers.getBuffer(ShenronVfxGeometry.SILVER);
        int drawn = 0;
        for (var mark : MARKS.values()) {
            if (drawn >= MAX_RENDERED) break;
            var entity = mark.living();
            if (entity == null || !entity.isAlive() || !event.getFrustum().isVisible(entity.getBoundingBox())) continue;
            var at = entity.position().subtract(view);
            pose.pushPose();
            try {
                pose.translate(at.x, at.y + .04, at.z);
                float fade = mark.removed == Long.MAX_VALUE ? 1
                        : 1 - Math.clamp((clock - mark.removed) / (float) FADE_TICKS, 0, 1);
                ShenronVfxGeometry.ring(out, pose, entity.getBbWidth(), .035, 24, 0,
                        ShenronVfxGeometry.color(fade * .57, 0xC7B8EE));
            } finally {
                pose.popPose();
            }
            drawn++;
        }
        buffers.endBatch(ShenronVfxGeometry.SILVER);
    }
}

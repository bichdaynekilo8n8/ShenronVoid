package com.bich.shenron.client.temporal;

import com.bich.shenron.client.renderer.CinematicRenderPipeline;
import com.bich.shenron.client.renderer.ShenronVisualBudget;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.temporal.TemporalClock;
import com.bich.shenron.temporal.TemporalDominion;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import static com.bich.shenron.client.renderer.ShenronVfxGeometry.SILVER;

/** Skill 23 presentation driven by the existing tracked end tick. */
@EventBusSubscriber(modid = "shenronvoid", value = Dist.CLIENT)
public final class TemporalFieldRenderer {
    static final int COLLAPSE = 18;
    private static final int MAX_FIELDS = 4;
    private static final Map<UUID, Field> FIELDS = new LinkedHashMap<>();
    private static final List<ShenronBossEntity> ACTIVE = new ArrayList<>(MAX_FIELDS);
    private static final List<ShenronBossEntity> CANDIDATES = new ArrayList<>();
    private static ClientLevel level;

    private static final class Field {
        final long end;
        final double phase;
        ShenronBossEntity actor;
        Vec3 center;
        long closing = Long.MAX_VALUE;

        Field(ShenronBossEntity boss) {
            actor = boss;
            center = boss.position();
            end = boss.getTemporalEndTick();
            phase = (boss.getUUID().hashCode() & 1023) * (Math.TAU / 1024);
        }

        void close(long now) {
            if (closing == Long.MAX_VALUE) {
                closing = Math.min(now, end);
                center = actor.position();
            }
        }
    }

    private TemporalFieldRenderer() {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        reset(mc.level);
        if (level == null || mc.player == null) return;
        long now = level.getGameTime();
        FIELDS.values().removeIf(field -> field.actor.isRemoved() || !field.actor.isAlive()
                || now - field.closing >= COLLAPSE);
        ACTIVE.clear();
        CANDIDATES.clear();
        for (var entity : level.entitiesForRendering()) {
            if (entity instanceof ShenronBossEntity boss && TemporalDominion.active(boss)
                    && boss.distanceToSqr(mc.player) <= 164 * 164) CANDIDATES.add(boss);
        }
        var player = mc.player;
        CANDIDATES.sort((a, b) -> Double.compare(a.distanceToSqr(player), b.distanceToSqr(player)));
        for (var boss : CANDIDATES) {
            if (ACTIVE.size() == MAX_FIELDS) break;
            ACTIVE.add(boss);
        }
        FIELDS.values().removeIf(field -> TemporalDominion.active(field.actor) && !ACTIVE.contains(field.actor));
        for (var field : FIELDS.values()) {
            if (!TemporalDominion.active(field.actor)) field.close(now);
        }
        for (var boss : ACTIVE) {
            var old = FIELDS.get(boss.getUUID());
            if (old != null && old.end == boss.getTemporalEndTick() && old.closing == Long.MAX_VALUE) continue;
            if (old == null && FIELDS.size() >= MAX_FIELDS) {
                var closing = FIELDS.values().iterator();
                while (closing.hasNext()) {
                    if (closing.next().closing != Long.MAX_VALUE) {
                        closing.remove();
                        break;
                    }
                }
            }
            FIELDS.put(boss.getUUID(), new Field(boss));
        }
        CANDIDATES.clear();
        TemporalEntityEchoes.sample(level, player, ACTIVE, now);
        TemporalAfterimages.prune(level, now);
    }

    private static void reset(ClientLevel current) {
        if (current == level) return;
        level = current;
        FIELDS.clear();
        ACTIVE.clear();
        CANDIDATES.clear();
        TemporalEntityEchoes.clear();
        TemporalAfterimages.clear();
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (!CinematicRenderPipeline.translucent(event) || FIELDS.isEmpty()
                || level == null || Minecraft.getInstance().level != level) return;
        long tick = level.getGameTime();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double now = tick + partial;
        Vec3 camera = event.getCamera().getPosition();
        var stack = new PoseStack();
        stack.mulPose(event.getModelViewMatrix());
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        var output = buffers.getBuffer(SILVER);
        for (Field field : FIELDS.values()) {
            if (field.actor.isRemoved() || !field.actor.isAlive()) continue;
            double collapse = field.closing == Long.MAX_VALUE ? -1 : (now - field.closing) / COLLAPSE;
            if (collapse >= 1) continue;
            Vec3 center = collapse < 0 ? field.actor.getPosition(partial) : field.center;
            int detail = ShenronVisualBudget.segments(center.distanceToSqr(camera));
            if (detail == 0 || !event.getFrustum().isVisible(new AABB(center, center).inflate(TemporalClock.RADIUS + 2)))
                continue;
            stack.pushPose();
            stack.translate(center.x - camera.x, center.y - camera.y, center.z - camera.z);
            TemporalFieldMesh.draw(output, stack, now - (field.end - TemporalClock.DURATION),
                    Math.max(0, collapse), detail, field.phase);
            stack.popPose();
        }
        TemporalEntityEchoes.render(output, stack, camera, tick, partial, event.getFrustum());
        buffers.endBatch(SILVER);
    }
}

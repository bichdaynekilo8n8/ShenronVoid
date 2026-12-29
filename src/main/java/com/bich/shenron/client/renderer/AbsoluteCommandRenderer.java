package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.AbsoluteCommandRules;
import com.bich.shenron.combat.AbsoluteCommandVisualPacket;
import com.bich.shenron.combat.AbsoluteCommandVisualPacket.Stage;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.LinkedHashMap;
import java.util.UUID;


import static com.bich.shenron.client.renderer.ShenronVfxGeometry.*;

/** Buffered, depth-tested decree, subject shackles and release. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class AbsoluteCommandRenderer {
    private static final int INK = 0x24113c, VIOLET = 0xb47aff, PEARL = 0xf1d9ff, GOLD = 0xffdaa5;
    private static final int SEALED = 0xff7da7, FREE = 0xa2ffe2;
    private static final double LIMIT = AbsoluteCommandRules.HALF_WIDTH;
    private static final int MAX_FIELDS = 8, MAX_SUBJECTS = 64, MAX_DRAWN_SUBJECTS = 20;
    private static final RenderType COMMAND_SEAL = CinematicRenderPipeline.mesh("absolute_command_seal",
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "textures/effect/absolute_command_seal.png"),
            VertexFormat.Mode.QUADS, true, false);
    private static final LinkedHashMap<UUID, Field> FIELDS = new LinkedHashMap<>();
    private static final LinkedHashMap<UUID, AbsoluteCommandVisualPacket> SUBJECTS = new LinkedHashMap<>();
    private static final LinkedHashMap<UUID, Long> SERIALS = new LinkedHashMap<>();
    private static ClientLevel level;

    private static final class Field {
        AbsoluteCommandVisualPacket cue;
        AbsoluteCommandFootprint footprint;

        Field(AbsoluteCommandVisualPacket cue) { this.cue = cue; }

        AbsoluteCommandFootprint footprint() {
            if (footprint == null) footprint = new AbsoluteCommandFootprint(cue.anchor(), cue.layout());
            return footprint;
        }
    }

    private AbsoluteCommandRenderer() {}

    @SubscribeEvent
    public static void receive(AbsoluteCommandVisualPacket.Received event) {
        reset(Minecraft.getInstance().level);
        var cue = event.cue;
        if (level == null || !cue.dimension().equals(level.dimension().location())) return;
        if (cue.serial() <= SERIALS.getOrDefault(cue.actor(), -1L)) return;
        put(SERIALS, cue.actor(), cue.serial(), 256);
        if (cue.stage().field()) {
            Field old = FIELDS.get(cue.actor());
            if (old != null && old.cue.tick() > cue.tick()) return;
            if (cue.stage() == Stage.CANCEL_FIELD) { FIELDS.remove(cue.actor()); return; }
            if (expired(cue, level.getGameTime())) return;
            if (old == null || old.cue.stage() == Stage.VERDICT || !old.cue.anchor().equals(cue.anchor()))
                put(FIELDS, cue.actor(), new Field(cue), MAX_FIELDS);
            else old.cue = cue;
        } else {
            var old = SUBJECTS.get(cue.actor());
            if (old != null && old.tick() > cue.tick()) return;
            if (cue.stage() == Stage.CLEAR_SUBJECT) { SUBJECTS.remove(cue.actor()); return; }
            if (expired(cue, level.getGameTime())) return;
            put(SUBJECTS, cue.actor(), cue, MAX_SUBJECTS);
        }
    }

    private static <T> void put(LinkedHashMap<UUID, T> effects, UUID id, T value, int limit) {
        if (!effects.containsKey(id) && effects.size() >= limit) effects.pollFirstEntry();
        effects.put(id, value);
    }

    private static void reset(ClientLevel current) {
        if (level == current) return;
        level = current;
        FIELDS.clear();
        SUBJECTS.clear();
        SERIALS.clear();
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { reset(null); }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        reset(Minecraft.getInstance().level);
        if (level == null) return;
        long now = level.getGameTime();
        FIELDS.values().removeIf(field -> expired(field.cue, now));
        SUBJECTS.values().removeIf(cue -> expired(cue, now));
    }

    private static boolean expired(AbsoluteCommandVisualPacket cue, double time) {
        return time >= cue.tick() + cue.remaining();
    }

    private static double elapsed(AbsoluteCommandVisualPacket cue, double now) {
        int length = switch (cue.stage()) {
            case FIELD, PREPARE_SUBJECT -> AbsoluteCommandRules.PREPARATION_TICKS;
            case ENFORCEMENT_FIELD, ORDER, VIOLATED -> AbsoluteCommandRules.ENFORCEMENT_TICKS;
            case SEALED -> AbsoluteCommandRules.PENALTY_TICKS;
            default -> cue.remaining();
        };
        return Math.max(0, length - (cue.tick() + cue.remaining() - now));
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (!CinematicRenderPipeline.translucent(event) || level == null || level != Minecraft.getInstance().level) return;
        double now = level.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camera = event.getCamera().getPosition();
        var pose = event.getPoseStack();
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        var out = buffers.getBuffer(ShenronVfxGeometry.SILVER);
        for (Field field : FIELDS.values()) {
            var cue = field.cue;
            if (expired(cue, now)) continue;
            Vec3 center = cue.anchor().subtract(camera);
            int tint = ShenronVfxGeometry.color(fieldAlpha(cue, elapsed(cue, now)), PEARL);
            for (int x = -1; x <= 1; x += 2) {
                for (int z = -1; z <= 1; z += 2) {
                    var corner = center.add(x * LIMIT, .04, z * LIMIT);
                    if (x < 0) ShenronVfxGeometry.line(out, pose, corner, corner.add(2 * LIMIT, 0, 0), .035, tint);
                    if (z < 0) ShenronVfxGeometry.line(out, pose, corner, corner.add(0, 0, 2 * LIMIT), .035, tint);
                }
            }
        }
        buffers.endBatch(ShenronVfxGeometry.SILVER);
    }

    private static double fieldAlpha(AbsoluteCommandVisualPacket cue, double time) {
        return switch (cue.stage()) {
            case VERDICT -> 1 - com.bich.shenron.combat.ShenronSwordRules.between(time, 0, AbsoluteCommandRules.VERDICT_TICKS);
            case ENFORCEMENT_FIELD -> .76 + .24 * Math.sin(time * (.15 + time * .0033));
            default -> .37 + .63 * com.bich.shenron.combat.ShenronSwordRules.between(time, 0, 12);
        };
    }
}

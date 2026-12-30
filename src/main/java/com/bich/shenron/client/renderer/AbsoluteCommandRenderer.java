package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.AbsoluteCommandRules;
import com.bich.shenron.combat.AbsoluteCommandVisualPacket;
import com.bich.shenron.combat.AbsoluteCommandVisualPacket.Stage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.LinkedHashMap;
import java.util.UUID;



/** Buffered, depth-tested decree, subject shackles and release. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class AbsoluteCommandRenderer {
    private static final int SEALED = 0xff7da7, FREE = 0xa2ffe2;
    private static final double LIMIT = AbsoluteCommandRules.HALF_WIDTH;
    private static final int MAX_FIELDS = 8, MAX_SUBJECTS = 64, MAX_DRAWN_SUBJECTS = 20;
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
        if (!Double.isFinite(cue.anchor().lengthSqr())) return;
        if (cue.stage() == Stage.VERDICT || cue.stage() == Stage.SEALED || cue.stage() == Stage.RESTORED
                || cue.stage() == Stage.OBEYED) {
            if (level.getGameTime() - cue.tick() <= 6) {
                boolean punishment = cue.stage() == Stage.SEALED;
                CombatVfxReceipts.play(level, punishment ? "shared/noise_dissolve" : "shared/energy_impact",
                        cue.actor(), cue.serial(), cue.stage().ordinal(), cue.tick(), 17, cue.anchor(), null,
                        cue.stage().field() ? 2.2 : .78, punishment ? SEALED : FREE, .88);
            }
        }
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
        int drawn = 0;
        for (var cue : SUBJECTS.values()) {
            var entity = level.getEntity(cue.entityId());
            if (entity == null || !entity.getUUID().equals(cue.actor()) || !entity.isAlive()) continue;
            switch (cue.stage()) {
                case PREPARE_SUBJECT, ORDER, VIOLATED, SEALED -> {
                    var source = new VfxAttachment.Actor(entity, new net.minecraft.world.phys.Vec3(0, .07, 0));
                    int color = cue.stage() == Stage.SEALED || cue.stage() == Stage.VIOLATED ? SEALED : FREE;
                    CombatVfxReceipts.sustain(level, CombatVfxReceipts.key("shared/ground_decal", cue.actor(), cue.serial(), 0),
                            source, null, Math.max(.58, entity.getBbWidth()), color, .64, false);
                }
                default -> {}
            }
            if (++drawn == MAX_DRAWN_SUBJECTS) break;
        }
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
        if (!SkillMeshes.frame(event) || level == null || level != Minecraft.getInstance().level) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double now = level.getGameTime() + partial;
        for (Field field : FIELDS.values()) {
            var cue = field.cue;
            if (expired(cue, now)) continue;
            double age = elapsed(cue, now);
            SkillMeshes.model(SkillMeshes.Asset.COMMAND_WALL, field, cue.anchor().add(0, .04, 0),
                    SkillMeshes.FORWARD, LIMIT, 1.4, LIMIT, fieldAlpha(cue, age), age, SkillMeshes.Priority.CUE);
        }
    }

    private static double fieldAlpha(AbsoluteCommandVisualPacket cue, double time) {
        return switch (cue.stage()) {
            case VERDICT -> 1 - com.bich.shenron.combat.ShenronSwordRules.between(time, 0, AbsoluteCommandRules.VERDICT_TICKS);
            case ENFORCEMENT_FIELD -> .76 + .24 * Math.sin(time * (.15 + time * .0033));
            default -> .37 + .63 * com.bich.shenron.combat.ShenronSwordRules.between(time, 0, 12);
        };
    }
}

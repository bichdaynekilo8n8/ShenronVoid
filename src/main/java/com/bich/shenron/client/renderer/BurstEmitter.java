package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.renderer.CombatBursts.Cue;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class BurstEmitter {
    private static final int MAX_EFFECTS = 14;
    private static final int MAX_PARTICLES = 144;
    private static final int MAX_STARTS_PER_TICK = 5;
    private static final int RECENT_LIMIT = 192;
    private static final int RECEIPT_TTL = 90;
    private static final int RETIRE_DISTANCE = 68;

    enum Shape { RING, CONE, SPHERE }
    record Style(Shape shape, String texture, int color, int fadeColor, int count, int ttl,
                         float radius, float size, float speed, float gravity) {}
    record Preset(Style style, float angle, float noise, boolean alpha, boolean collision, float drag) {}
    private static final Map<Cue, Preset> GUARDIANS = new java.util.EnumMap<>(Cue.class);
    private record Receipt(Cue cue, Object source, long beat) {}
    private record Active(Receipt receipt, Vec3 position, long expires, int count, Runnable stopPhoton) {}

    private static final Map<Receipt, Long> RECENT = new LinkedHashMap<>();
    private static final List<Active> ACTIVE = new ArrayList<>();
    private static ClientLevel level;
    private static long budgetTick = Long.MIN_VALUE;
    private static int starts;
    private static int allocated;

    private BurstEmitter() {}

    static boolean play(ClientLevel current, Cue cue, Object source, long beat, Vec3 position, Vec3 axis, boolean reduced) {
        if (level != current) clear(current);
        long now = current.getGameTime();
        if (budgetTick != now) {
            budgetTick = now;
            starts = 0;
        }
        var receipt = new Receipt(cue, source, beat);
        if (RECENT.containsKey(receipt)) return true;
        boolean impact = impact(cue);
        int reserved = impact ? 0 : 3;
        if (starts >= MAX_STARTS_PER_TICK - (impact ? 0 : 1) || ACTIVE.size() >= MAX_EFFECTS - reserved) return false;
        Preset preset = GUARDIANS.get(cue);
        if (preset == null && cue.name().startsWith("GATEWAY_")) return false;
        Style style = preset == null ? style(cue) : preset.style;
        if (style == null) return false;
        int limit = reduced ? Math.min(style.count, Math.max(2, style.count / 2)) : style.count;
        int count = ShenronVisualBudget.reserveParticles(current,
                Math.min(MAX_PARTICLES - allocated - reserved * 8, limit), impact);
        if (count == 0) return false;

        boolean smoke = preset != null ? preset.alpha : style.texture.startsWith("abyss_mist_")
                || style.texture.startsWith("fracture_") && style.ttl >= 20;
        long seed = beat ^ ((long) cue.ordinal() << 32) ^ (source instanceof java.util.UUID
                || source instanceof Number || source instanceof String || source instanceof CombatBursts.Owner
                ? source.hashCode() : position.hashCode());
        Runnable stopPhoton = PhotonCombatVfx.play(current, cue, style, preset, count, position, axis);
        if (stopPhoton == null) {
            NativeSprites.emit(current, receipt, seed, impact, position, axis, "particle/" + style.texture, style.shape.name(),
                    count, style.ttl, style.radius, style.size, style.speed, style.gravity, style.color, style.fadeColor,
                    preset == null ? 26 : preset.angle, preset == null ? smoke ? .19 : 0 : preset.noise,
                    smoke, style.texture.startsWith("fracture_") || preset != null && preset.collision,
                    preset == null ? -1 : preset.drag, false);
        }
        ACTIVE.add(new Active(receipt, position, now + style.ttl + 3, count, stopPhoton));
        if (impact || switch (cue) {
            case SCULK_BLOOM, SCULK_RESONANCE, BOLT_SPARKS, ELECTRIC_ARC, GROUND_DISCHARGE, STORM_FLASH,
                    GAZE_IMPACT, RELIC_CONVERGENCE, RELIC_SEALING, ENERGY_ABSORB, DOMAIN_SOUL, DOMAIN_ASH,
                    DOMAIN_VOID -> true;
            default -> false;
        }) CinematicLights.fx(receipt, cue.name(), position, style.color & 0xffffff,
                reduced ? .32 : .65, impact ? 14 : 9);
        if (RECENT.size() >= RECENT_LIMIT) RECENT.remove(RECENT.keySet().iterator().next());
        RECENT.put(receipt, now);
        allocated += count;
        starts++;
        return true;
    }

    static boolean impact(Cue cue) {
        return switch (cue) {
            case SHENRON_SLASH, LINDVER_SLASH, SHENRON_BEAM, LINDVER_BEAM, METEOR, EXPLOSION -> true;
            default -> false;
        };
    }

    static void stop(Cue cue, Object source) {
        ACTIVE.removeIf(effect -> effect.receipt.cue == cue && effect.receipt.source.equals(source) && retire(effect));
    }

    static void tick(ClientLevel current, Vec3 camera) {
        if (level != current) clear(current);
        long now = current.getGameTime();
        ACTIVE.removeIf(effect -> (now >= effect.expires
                || (effect.receipt.source instanceof CombatBursts.Owner owner
                    ? owner.expired(current, now) || camera.distanceToSqr(effect.position) > 86 * 86
                    : camera.distanceToSqr(effect.position) > RETIRE_DISTANCE * RETIRE_DISTANCE)) && retire(effect));
        RECENT.values().removeIf(tick -> now - tick > RECEIPT_TTL);
    }

    private static boolean retire(Active effect) {
        if (effect.stopPhoton != null) effect.stopPhoton.run();
        else NativeSprites.stop(effect.receipt);
        CinematicLights.stop(effect.receipt);
        allocated -= effect.count;
        return true;
    }

    static void clear(ClientLevel next) {
        ACTIVE.forEach(BurstEmitter::retire);
        ACTIVE.clear();
        RECENT.clear();
        level = next;
        budgetTick = Long.MIN_VALUE;
        starts = allocated = 0;
    }

    static void reload(net.minecraft.server.packs.resources.ResourceManager resources) {
        // Keep packet receipts and the current tick's start budget. A resource reload
        // replaces textures, but does not create a new impact at the current beat.
        ACTIVE.forEach(BurstEmitter::retire);
        ACTIVE.clear();
        NativeSprites.clear();
        GUARDIANS.clear();
        PhotonCombatVfx.reload();
        loadPresets(resources, "guardians/bursts.json");
        loadPresets(resources, "textures/fracture/cosmic/bursts.json");
        loadPresets(resources, "textures/fracture/cosmic/terrain_bursts.json");
        loadPresets(resources, "textures/vfx/relic/bursts.json");
        loadPresets(resources, "textures/vfx/gateway/bursts.json");
    }

    private static void loadPresets(net.minecraft.server.packs.resources.ResourceManager resources, String path) {
        try (var reader = resources.getResourceOrThrow(GuardianModels.id(path)).openAsReader()) {
            for (var item : com.google.gson.JsonParser.parseReader(reader).getAsJsonObject().entrySet()) {
                var cue = Cue.valueOf(item.getKey());
                var data = item.getValue().getAsJsonObject();
                String texture = data.get("texture").getAsString();
                resources.getResourceOrThrow(GuardianModels.id("textures/particle/" + texture + ".png"));
                var shape = data.has("shape") ? Shape.valueOf(data.get("shape").getAsString()) : Shape.CONE;
                Style style = new Style(shape, texture, Integer.parseUnsignedInt(data.get("argb").getAsString(), 16),
                        Integer.parseUnsignedInt(data.get("fade").getAsString(), 16), data.get("count").getAsInt(),
                        data.get("ttl").getAsInt(), data.get("radius").getAsFloat(), data.get("size").getAsFloat(),
                        data.get("speed").getAsFloat(), data.get("gravity").getAsFloat());
                GUARDIANS.put(cue, new Preset(style, data.get("spread").getAsFloat(),
                        data.get("drift").getAsFloat(), data.get("alpha").getAsBoolean(),
                        data.has("collision") && data.get("collision").getAsBoolean(),
                        data.has("drag") ? data.get("drag").getAsFloat() : -1));
            }
        } catch (java.io.IOException | RuntimeException ex) {
            ShenronMod.LOGGER.error("Failed to load burst presets {}", path, ex);
        }
    }

    private static Style style(Cue cue) {
        return switch (cue) {
            case BLACK_HOLE -> new Style(Shape.RING, "abyss_spark_0", 0xCABF70FF, 0x006727ED, 10, 16, 2.4F, .15F, -.095F, 0);
            case METEOR -> new Style(Shape.CONE, "shenron_sword_spark_2", 0xE8FFD39E, 0x00EA541B, 12, 16, .42F, .22F, .19F, .37F);
            case SHENRON_BEAM -> new Style(Shape.CONE, "sky_laser_spark", 0xCEEBECFF, 0x007986F3, 6, 9, .16F, .13F, .14F, .04F);
            case LINDVER_BEAM -> new Style(Shape.CONE, "sky_laser_spark", 0xCDFAC0FF, 0x00A84CED, 7, 10, .25F, .15F, .16F, .04F);
            case AURA -> new Style(Shape.CONE, "abyss_spark_0", 0x99EDC8FF, 0x007959E8, 6, 20, 1.05F, .12F, .12F, 0);
            case SHENRON_SLASH -> new Style(Shape.CONE, "shenron_sword_spark_1", 0xDFE6DAFF, 0x007953D9, 7, 10, .28F, .16F, .25F, .04F);
            case LINDVER_SLASH -> new Style(Shape.CONE, "abyss_spark_0", 0xE5FFF1FF, 0x00B454E4, 8, 11, .28F, .17F, .24F, .04F);
            case EXPLOSION -> new Style(Shape.SPHERE, "abyss_spark_0", 0xE8FFF1FF, 0x006D24CA, 16, 17, .62F, .27F, .31F, .11F);
            case CINEMATIC -> new Style(Shape.RING, "shenron_sword_spark_2", 0xDFF5EBFF, 0x008960FF, 16, 23, .7F, .2F, .25F, -.085F);
            case GATEWAY_SOUL, GATEWAY_CINDER, GATEWAY_CRYSTAL, GATEWAY_MIST, GATEWAY_SPARK, GATEWAY_DEBRIS ->
                    throw new IllegalStateException("Missing Gateway native preset for " + cue);
            case PORTAL_MIST -> smoke("abyss_mist_1", 0x655a536a, 6, 36, 1.1F, 1.7F, .042F);
            case SCULK_MIST -> smoke("abyss_mist_0", 0x67546f75, 5, 30, .58F, .81F, .045F);
            case EMBER_SMOKE -> smoke("abyss_mist_2", 0x6d543132, 6, 43, .88F, 1.25F, .088F);
            case END_MIST -> smoke("abyss_mist_3", 0x625f526f, 5, 46, .70F, 1.7F, .055F);
            case GROUND_DUST -> smoke("abyss_mist_0", 0x746f6573, 5, 35, 1.7F, 1.9F, .068F);
            case STORM_SPRAY -> new Style(Shape.CONE, "fracture_mote", 0xc8e9deff, 0x00592b96, 9, 14, .61F, .28F, .28F, .46F);
            case TEPHRA -> smoke("fracture_ash", 0xcfa67b6a, 9, 24, .86F, .29F, .19F);
            case SOUL_WAKE -> smoke("fracture_wisp", 0x8776ffff, 4, 20, .23F, .57F, .029F);
            case VEIL -> smoke("fracture_mist", 0x89504462, 5, 31, .8F, 1.43F, .047F);
            case RIFT_LEAK -> smoke("fracture_smoke", 0x917358aa, 6, 29, .69F, 1.27F, .089F);
            case CINDER -> new Style(Shape.CONE, "fracture_fire", 0xdfffbf76, 0x00ed2104, 7, 13, .44F, .78F, .18F, -.17F);
            case DOMAIN_SOUL -> new Style(Shape.CONE, "soul_wisp_1", 0xb08bffec, 0x0029abc8, 4, 32, .57F, .24F, .042F, -.06F);
            case DOMAIN_ASH -> new Style(Shape.CONE, "abyss_shard_2", 0xd6ff8c38, 0x00300a0d, 6, 33, .84F, .082F, .055F, .08F);
            case DOMAIN_VOID -> new Style(Shape.CONE, "abyss_spark_2", 0xbbe5d5ff, 0x006627d5, 5, 25, .68F, .16F, .083F, -.02F);
            case DEATH_ASH -> smoke("abyss_mist_2", 0x695c535f, 8, 52, 1.9F, 2.2F, .069F);
            default -> null;
        };
    }

    private static Style smoke(String texture, int tint, int count, int lifetime, float radius, float size, float speed) {
        return new Style(Shape.CONE, texture, tint, tint & 0xffffff, count, lifetime, radius, size, speed, -.055F);
    }

}

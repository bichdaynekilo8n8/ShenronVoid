package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.CastingSockets.Socket;
import com.bich.shenron.combat.ShenronCombatCue;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.temporal.TemporalEntityTime;
import com.bich.shenron.world.altar.ArenaResonanceProfile;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/** Common cast layers. Projectile, field and entity adapters still own their authoritative coordinates. */
final class ShenronCombatVfx {
    enum Phase { PREPARATION, TELEGRAPH, RELEASE, IMPACT, AFTERMATH, CLEANUP }

    record Recipe(Socket socket, List<ResourceLocation> stages, double radius, int rgb, double pitch,
                  boolean impactAtContact) {}

    private record Active(ShenronBossEntity boss, Recipe recipe, Phase phase, long cast,
                          VfxDirector.Key key, long seen, double power) {}

    private static final Map<UUID, Active> ACTIVE = new LinkedHashMap<>();
    private static Map<Integer, Recipe> recipes = Map.of();
    private static ClientLevel world;

    private ShenronCombatVfx() {}

    static void reload(ResourceManager resources, Map<ResourceLocation, VfxDefinition> definitions) {
        var path = SharedVfx.preset("vfx/library/shenron_combat.json");
        try (var reader = resources.openAsReader(path)) {
            recipes = parse(JsonParser.parseReader(reader).getAsJsonObject(), id -> {
                var definition = definitions.get(id);
                return definition != null && definition.shared() != null && definition.shared().library() != null;
            });
            clear();
        } catch (IOException | RuntimeException failure) {
            recipes = Map.of();
            clear();
            ShenronMod.LOGGER.error("Could not load Shenron combat recipes from {}", path, failure);
        }
    }

    static Map<Integer, Recipe> parse(JsonObject root, Predicate<ResourceLocation> resolves) {
        var result = new HashMap<Integer, Recipe>();
        for (var entry : root.entrySet()) {
            int id = Integer.parseInt(entry.getKey());
            var data = entry.getValue().getAsJsonObject();
            if (!ShenronCombatCue.name(id).equals(data.get("skill").getAsString()) || ShenronCombatCue.name(id).isEmpty())
                throw new IllegalArgumentException("Skill name and ID differ for " + id);
            var layers = data.getAsJsonArray("stages");
            if (layers.size() != Phase.CLEANUP.ordinal()) throw new IllegalArgumentException("Missing layers for " + id);
            var stages = new java.util.ArrayList<ResourceLocation>(layers.size());
            for (var layer : layers) {
                var preset = SharedVfx.preset(layer.getAsString());
                if (!resolves.test(preset)) throw new IllegalArgumentException("Invalid combat preset " + preset);
                stages.add(preset);
            }
            var slot = Socket.valueOf(data.get("socket").getAsString());
            double radius = data.get("radius").getAsDouble(), pitch = data.get("pitch").getAsDouble();
            if (!(radius > 0 && radius <= 32 && pitch >= .45 && pitch <= 1.65))
                throw new IllegalArgumentException("Invalid cast tuning for " + id);
            String color = data.get("rgb").getAsString();
            if (!color.matches("[0-9a-fA-F]{6}")) throw new IllegalArgumentException("Invalid RGB for " + id);
            result.put(id, new Recipe(slot, List.copyOf(stages), radius, Integer.parseInt(color, 16), pitch,
                    data.has("at_contact") && data.get("at_contact").getAsBoolean()));
        }
        return Map.copyOf(result);
    }

    static Phase phase(ShenronCombatCue cue, long tick) {
        long age = tick - cue.started();
        long since = tick - cue.changed();
        return switch (cue.stage()) {
            case PREPARATION -> age > cue.duration() + 20 ? Phase.CLEANUP
                    : age < Math.min(8, Math.max(1, cue.duration() / 4)) ? Phase.PREPARATION : Phase.TELEGRAPH;
            case RELEASE -> since < 9 ? Phase.RELEASE : Phase.AFTERMATH;
            case IMPACT -> since < 8 ? Phase.IMPACT : Phase.AFTERMATH;
            case AFTERMATH -> since < 12 ? Phase.AFTERMATH : Phase.CLEANUP;
            case CLEANUP -> Phase.CLEANUP;
        };
    }

    static void tick(ClientLevel level) {
        bind(level);
        if (level == null) return;
        long now = level.getGameTime();
        ACTIVE.values().removeIf(active -> {
            if (active.boss().isAlive() && !active.boss().isInvisible() && now - active.seen() <= 1) return false;
            retire(level, active);
            return true;
        });
    }

    static void observe(ShenronBossEntity boss, ClientLevel level) {
        bind(level);
        var uuid = boss.getUUID();
        var old = ACTIVE.get(uuid);
        var cue = ShenronCombatCue.read(boss.combatCue());
        var recipe = cue == null ? null : recipes.get(cue.skill());
        long now = level.getGameTime();
        long tick = TemporalEntityTime.time(boss);
        if (recipe == null || tick < cue.started()
                || boss.distanceToSqr(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()) > 132 * 132) {
            if (old != null) retire(level, ACTIVE.remove(uuid));
            return;
        }
        var phase = cue.skill() == ShenronCombatCue.HEAVENLY_PUNISHMENT && boss.punishmentActive()
                && cue.stage() == ShenronCombatCue.Stage.RELEASE ? Phase.RELEASE : phase(cue, tick);
        if (phase == Phase.CLEANUP) {
            if (old != null) retire(level, ACTIVE.remove(uuid));
            return;
        }
        if (old == null && ACTIVE.size() >= 24) return;
        var id = recipe.stages().get(phase.ordinal());
        long slot = cue.cast() * Phase.values().length + phase.ordinal();
        if (phase == Phase.IMPACT) slot ^= Long.rotateLeft(cue.changed(), 24);
        var key = new VfxDirector.Key(id, uuid, slot);
        if (old != null && !old.key().equals(key)) retire(level, old);
        double normalizedAge = Math.clamp((tick - cue.started()) / (double) cue.duration(), 0, 1);
        double envelope = switch (phase) {
            case PREPARATION, TELEGRAPH -> .34 + .58 * normalizedAge;
            case RELEASE -> 1 - Math.clamp((tick - cue.changed()) / 11d, 0, .7);
            case IMPACT -> 1 - Math.clamp((tick - cue.changed()) / 9d, 0, .8);
            case AFTERMATH -> .32 * (1 - Math.clamp((tick - cue.changed()) / 23d, 0, 1));
            case CLEANUP -> 0;
        };
        double power = Math.min(1.4, envelope * ArenaResonanceProfile.intensity(cue.phase()) * (cue.rage() ? 1.14 : 1));
        var source = phase == Phase.IMPACT && recipe.impactAtContact()
                ? new VfxAttachment.World(cue.focus(), boss.getYRot()) : attach(boss, recipe.socket());
        double radius = recipe.radius();
        if (cue.skill() == 22 && phase.ordinal() <= Phase.TELEGRAPH.ordinal()) {
            radius *= net.minecraft.util.Mth.lerp(normalizedAge, 1.3, .36);
            power *= .65 + .35 * normalizedAge;
        }
        int rgb = cue.rage() ? rageTint(recipe.rgb()) : recipe.rgb();
        if (phase == Phase.IMPACT && old != null && old.cast() == cue.cast()
                && old.phase().ordinal() < Phase.RELEASE.ordinal() && tick - cue.changed() <= 2
                && !recipe.stages().get(Phase.RELEASE.ordinal()).equals(id)) {
            var release = new VfxDirector.Key(recipe.stages().get(Phase.RELEASE.ordinal()),
                    uuid, cue.cast() * Phase.values().length + Phase.RELEASE.ordinal());
            var envelopeRelease = new SharedVfx.Envelope(.85, .92, .28, SharedVfx.Easing.SMOOTH);
            var options = new SharedVfx.Options(null, null, SharedVfx.Playback.ONCE, 8, 1, 0, rgb,
                    envelopeRelease, SharedVfx.Lod.AUTO, null, false, false, false).withRadius(radius);
            SharedVfx.update(level, release, now, now, SharedVfx.seed(release), attach(boss, recipe.socket()), options);
        }
        sustain(level, key, source, radius, power, rgb);
        ACTIVE.put(uuid, new Active(boss, recipe, phase, cue.cast(), key, now, power));
    }

    private static void sustain(ClientLevel level, VfxDirector.Key key, VfxAttachment source,
                                double radius, double power, int rgb) {
        var options = new SharedVfx.Options(null, null, SharedVfx.Playback.CONTINUOUS, 20, 1,
                0, rgb, new SharedVfx.Envelope(power, power, power, SharedVfx.Easing.SMOOTH),
                SharedVfx.Lod.AUTO, null, false, false, false).withRadius(radius);
        SharedVfx.sustain(level, key, source, options);
    }

    private static int rageTint(int color) {
        int r = ((color >> 16 & 255) + 227) / 2;
        int g = ((color >> 8 & 255) + 53) / 2;
        int b = ((color & 255) + 150) / 2;
        return r << 16 | g << 8 | b;
    }

    private static VfxAttachment attach(ShenronBossEntity boss, Socket socket) {
        if (socket == Socket.GROUND) return new VfxAttachment.Actor(boss, new Vec3(0, .07, 0));
        if (socket == Socket.BODY) return new VfxAttachment.Actor(boss, new Vec3(0, boss.getBbHeight() * .5, 0));
        return new VfxAttachment.Bone(boss, socket.name(), Vec3.ZERO, (entity, name, offset) -> {
            Vec3 point = CastingSocketLayer.point(boss, socket, 0, null);
            if (point == null) point = com.bich.shenron.combat.CastingSockets.renderFrame(boss, socket, 0, 0).point();
            return new VfxAttachment.Pose(point, boss.getYRot());
        });
    }

    static void audio(ClientLevel level) {
        if (world != level) return;
        for (var active : ACTIVE.values()) {
            if (active.phase().ordinal() > Phase.TELEGRAPH.ordinal()) continue;
            var boss = active.boss();
            var socket = CastingSocketLayer.recent(boss, active.recipe().socket());
            var at = socket == null ? boss.position().add(0, boss.getBbHeight() * .6, 0) : socket;
            SpatialSoundController.loop(SharedVfx.seed(active.key()), "relic.channel_loop", at,
                    .14 * active.power(), active.recipe().pitch(), 36, SpatialSoundController.Bus.COMBAT,
                    SpatialSoundController.Priority.MOVING);
        }
    }

    private static void bind(ClientLevel level) {
        if (world == level) return;
        clear();
        world = level;
    }

    static void clear() {
        if (world != null) ACTIVE.values().forEach(active -> retire(world, active));
        ACTIVE.clear();
        world = null;
    }

    private static void retire(ClientLevel level, Active active) {
        SharedVfx.stop(level, active.key(), level.getGameTime() + 1, 0);
        SpatialSoundController.silence(SharedVfx.seed(active.key()));
    }
}

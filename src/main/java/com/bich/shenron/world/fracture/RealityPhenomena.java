package com.bich.shenron.world.fracture;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

import static com.bich.shenron.world.fracture.FracturePacket.Kind;
import static com.bich.shenron.world.fracture.FracturePacket.Phenomenon;
import static com.bich.shenron.world.fracture.FracturePacket.Track;
import static com.bich.shenron.world.fracture.PhenomenonRules.Realm;
import static com.bich.shenron.world.fracture.PhenomenonSites.Layer;

final class RealityPhenomena {
    private static final Map<ServerLevel, Map<UUID, Set<Event>>> VIEWERS = new WeakHashMap<>();
    private static final int RETRY = 80;
    private static final Kind[] QUIET = {Kind.DUST, Kind.WHISPER};
    private static final Layer[] LAYERS = Layer.values();

    record Event(Kind kind, Vec3 origin, long started, float strength, int mask, UUID actor,
                 Layer layer, long seed, int duration, List<Track> tracks) {
        boolean active(long now) { return now >= started && now - started < duration; }

        CompoundTag save() {
            var tag = point(origin);
            tag.putString("Kind", kind.name());
            tag.putString("Layer", layer.name());
            tag.putLong("Started", started);
            tag.putLong("Seed", seed);
            tag.putInt("Duration", duration);
            tag.putFloat("Strength", strength);
            tag.putInt("Mask", mask);
            if (actor != null) tag.putUUID("Actor", actor);
            var positions = new ListTag();
            for (var track : tracks) {
                var position = new CompoundTag();
                position.put("From", point(track.from()));
                position.put("To", point(track.to()));
                position.putInt("Delay", track.delay());
                position.putBoolean("Hazardous", track.hazardous());
                positions.add(position);
            }
            tag.put("Tracks", positions);
            return tag;
        }

        static Event load(CompoundTag tag, Layer fallback) {
            try {
                var kind = Kind.valueOf(tag.getString("Kind"));
                var origin = vector(tag);
                var layer = tag.contains("Layer") ? Layer.valueOf(tag.getString("Layer")) : fallback;
                float strength = tag.getFloat("Strength");
                if (!kind.environmental() || !valid(origin) || !(strength > 0 && strength <= 1)) return null;
                int duration = tag.contains("Duration") ? Math.clamp(tag.getInt("Duration"), 1, FractureTimeline.RETURN_END) : kind.duration();
                var tracks = new ArrayList<Track>();
                var positions = tag.getList("Tracks", Tag.TAG_COMPOUND);
                for (int i = 0; i < Math.min(positions.size(), PhenomenonRules.MAX_POINTS); i++) {
                    var position = positions.getCompound(i);
                    Vec3 from = vector(position.getCompound("From")), to = vector(position.getCompound("To"));
                    if (valid(from) && valid(to))
                        tracks.add(new Track(from, to, Math.clamp(position.getInt("Delay"), 0, duration),
                                position.contains("Hazardous") ? position.getBoolean("Hazardous")
                                        : FractureField.molten(kind) || kind == Kind.NETHER_CEILING_FRACTURE));
                }
                long started = tag.getLong("Started");
                return new Event(kind, origin, started, strength, tag.getInt("Mask") & RelicEnergy.ALL,
                        tag.hasUUID("Actor") ? tag.getUUID("Actor") : null, layer,
                        tag.contains("Seed") ? tag.getLong("Seed") : started, duration, List.copyOf(tracks));
            } catch (IllegalArgumentException ignored) {
                return null;
            }
        }

        private static CompoundTag point(Vec3 pos) {
            var tag = new CompoundTag();
            tag.putDouble("X", pos.x);
            tag.putDouble("Y", pos.y);
            tag.putDouble("Z", pos.z);
            return tag;
        }

        private static Vec3 vector(CompoundTag tag) {
            return new Vec3(tag.getDouble("X"), tag.getDouble("Y"), tag.getDouble("Z"));
        }

        private static boolean valid(Vec3 v) {
            return Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
        }
    }

    static final class State {
        final EnvironmentalHazards hazards = new EnvironmentalHazards();
        final List<Event> active = new ArrayList<>(PhenomenonRules.MAX_EVENTS);
        final Map<Kind, Long> cooldown = new EnumMap<>(Kind.class);
        final Map<Layer, Kind> previous = new EnumMap<>(Layer.class);
        long ambientAt, signatureAt, majorAt;
        int lastStage = -1;
        boolean farewell;

        CompoundTag save() {
            var tag = new CompoundTag();
            tag.putLong("AmbientAt", ambientAt);
            tag.putLong("SignatureAt", signatureAt);
            tag.putLong("MajorAt", majorAt);
            tag.putInt("Stage", lastStage);
            tag.putBoolean("Farewell", farewell);
            var events = new ListTag();
            for (var event : active) {
                var snapshot = event.save();
                int impacts = hazards.confirmed(event);
                if (impacts != 0) snapshot.putInt("ConfirmedImpacts", impacts);
                var contacts = new ListTag();
                for (var contact : hazards.contacts(event)) {
                    var tagContact = Event.point(contact.position());
                    tagContact.putInt("Lane", contact.lane());
                    tagContact.putInt("Age", contact.age());
                    tagContact.putByte("Face", (byte)contact.face().get3DDataValue());
                    contacts.add(tagContact);
                }
                if (!contacts.isEmpty()) snapshot.put("DebrisContacts", contacts);
                events.add(snapshot);
            }
            tag.put("Active", events);
            var times = new CompoundTag();
            cooldown.forEach((kind, time) -> times.putLong(kind.name(), time));
            tag.put("Cooldowns", times);
            var seen = new CompoundTag();
            previous.forEach((layer, kind) -> seen.putString(layer.name(), kind.name()));
            tag.put("Previous", seen);
            return tag;
        }

        static State load(CompoundTag tag) {
            var state = new State();
            state.ambientAt = tag.getLong("AmbientAt");
            state.signatureAt = tag.getLong("SignatureAt");
            state.majorAt = tag.getLong("MajorAt");
            state.lastStage = tag.contains("Stage") ? Math.clamp(tag.getInt("Stage"), -1, 3) : -1;
            state.farewell = tag.getBoolean("Farewell");
            var events = tag.getList("Active", Tag.TAG_COMPOUND);
            for (int i = 0; i < Math.min(events.size(), PhenomenonRules.MAX_EVENTS); i++) {
                var snapshot = events.getCompound(i);
                var event = Event.load(snapshot, Layer.AMBIENT);
                if (event != null) {
                    state.active.add(event);
                    state.hazards.restore(event, snapshot.getInt("ConfirmedImpacts"));
                    var saved = snapshot.getList("DebrisContacts", Tag.TAG_COMPOUND);
                    var contacts = new ArrayList<FracturePacket.DebrisContact>();
                    for (int j = 0; j < Math.min(saved.size(), FracturePacket.MAX_CONTACTS); j++) {
                        var contact = saved.getCompound(j);
                        int lane = contact.getInt("Lane"), age = contact.getInt("Age");
                        var position = Event.vector(contact);
                        if (lane >= 0 && lane < FracturePacket.MAX_CONTACTS && age >= 0 && age < event.duration && Event.valid(position))
                            contacts.add(new FracturePacket.DebrisContact(lane, age, position,
                                    net.minecraft.core.Direction.from3DDataValue(contact.getByte("Face"))));
                    }
                    state.hazards.restoreContacts(event, contacts);
                }
            }
            var times = tag.getCompound("Cooldowns");
            for (var kind : Kind.values()) if (times.contains(kind.name())) state.cooldown.put(kind, times.getLong(kind.name()));
            var seen = tag.getCompound("Previous");
            for (var layer : LAYERS) if (seen.contains(layer.name())) {
                try {
                    state.previous.put(layer, Kind.valueOf(seen.getString(layer.name())));
                } catch (IllegalArgumentException ignored) { }
            }
            return state;
        }
    }

    private RealityPhenomena() { }

    static int stabilizationAge(FractureData data, long now) {
        return !data.opened || data.openedAt < 0 ? -1
                : (int) Math.clamp(now - data.openedAt, 0, PhenomenonRules.STABILIZATION_TICKS);
    }

    static void tick(ServerLevel level, FractureData data, long now) {
        var realm = Realm.of(level.dimension());
        if (realm == null || !data.fractured || !data.returned || data.returnStart >= 0) return;
        if (data.opened && data.openedAt < 0) {
            data.openedAt = now;
            data.setDirty();
            FracturePacket.broadcast(level.getServer(), data);
        }
        int settling = stabilizationAge(data, now);
        if (settling >= PhenomenonRules.STABILIZATION_TICKS) {
            if (data.phenomena.remove(realm) != null) data.setDirty();
            VIEWERS.remove(level);
            return;
        }
        var state = data.phenomena.get(realm);
        if (state != null && state.active.removeIf(event -> !event.active(now))) data.setDirty();
        if (level.players().isEmpty()) {
            VIEWERS.remove(level);
            return;
        }
        if (state == null) {
            state = new State();
            // Give the local scene a short breath before signature and major events.
            state.signatureAt = now + 100;
            state.majorAt = now + 160;
            data.phenomena.put(realm, state);
            data.setDirty();
        }
        int stage = PhenomenonRules.stage(data.energyMask);
        if (state.lastStage != stage) {
            if (state.lastStage >= 0) {
                state.ambientAt = Math.min(state.ambientAt, now + realm.gap(stage, level.random));
                state.signatureAt = Math.min(state.signatureAt, now + 100);
            }
            state.lastStage = stage;
            data.setDirty();
        }
        if (state.active.stream().noneMatch(event -> event.kind == Kind.RETURN)) {
            // A due signature or major can reserve the last slot; active events always finish normally.
            schedule(level, data, state, realm, now, settling, stage, Layer.SIGNATURE);
            schedule(level, data, state, realm, now, settling, stage, Layer.MAJOR);
            schedule(level, data, state, realm, now, settling, stage, Layer.AMBIENT);
        }
        deliver(level, data, state, realm, now);
    }

    private static void schedule(ServerLevel level, FractureData data, State state, Realm realm, long now,
                                 int settling, int stage, Layer layer) {
        if (state.active.size() >= stage + 1) return;
        switch (layer) {
            case SIGNATURE -> {
                if (now < state.signatureAt || settling >= PhenomenonRules.SIGNATURE_CUTOFF) return;
            }
            case MAJOR -> {
                if (now < state.majorAt || settling >= 0
                        || state.active.stream().anyMatch(event -> event.layer == Layer.MAJOR)) return;
            }
            case AMBIENT -> {
                if (now < state.ambientAt) return;
            }
        }
        var player = subject(level);
        if (player == null) return;
        var random = level.random;
        PhenomenonSites.Definition selection = null;
        if (layer == Layer.AMBIENT && settling >= PhenomenonRules.SIGNATURE_CUTOFF) {
            var kind = state.previous.get(layer) == QUIET[0] ? QUIET[1] : QUIET[0];
            if (state.active.stream().noneMatch(event -> event.kind == kind))
                selection = new PhenomenonSites.Definition(kind, layer, 0, 1, 0, 0, 0);
        } else {
            selection = choose(state, layer, realm, stage, now, data, player, random);
            if (layer == Layer.AMBIENT && !state.farewell && settling >= 0 && settling < 1200) {
                var holder = data.holder == null ? null : level.getServer().getPlayerList().getPlayer(data.holder);
                if (holder != null && holder.level() == level && eligible(holder)
                        && state.active.stream().noneMatch(event -> event.kind == Kind.RESONANCE)
                        && PhenomenonSites.suitable(Kind.RESONANCE, realm, holder, data)) {
                    player = holder;
                    selection = new PhenomenonSites.Definition(Kind.RESONANCE, layer, 0, 1, 30, 0, 0);
                }
            }
        }
        long next = now + RETRY;
        if (selection != null) {
            long seed = random.nextLong();
            int duration = selection.duration(stage);
            if (settling >= 0) duration = Math.min(duration, PhenomenonRules.STABILIZATION_TICKS - settling);
            var kind = selection.kind();
            var site = PhenomenonSites.locate(kind, realm, player, data, stage, duration, seed);
            if (site != null) {
                float spacing = 1 + 2.5F * (1 - PhenomenonRules.stabilityFactor(settling));
                UUID actor = kind == Kind.RESONANCE || kind == Kind.ABYSSAL_WATCHER ? player.getUUID() : null;
                state.active.add(new Event(kind, site.origin(), now, realm.intensity(stage), data.energyMask, actor,
                        layer, seed, duration, site.tracks()));
                state.previous.put(layer, kind);
                if (kind == Kind.RESONANCE && settling >= 0) state.farewell = true;
                next = switch (layer) {
                    case AMBIENT -> now + Math.round(realm.gap(stage, random) * spacing);
                    case SIGNATURE -> {
                        long due = now + Math.round(PhenomenonSites.signatureGap(kind, stage, random) * spacing);
                        state.cooldown.put(kind, due);
                        yield realm == Realm.END ? now + Math.max(56, (due - now) / 2) : due;
                    }
                    case MAJOR -> {
                        state.cooldown.put(kind, now + duration + selection.cooldown(stage, random));
                        yield now + duration + Math.round(realm.gap(stage, random) * .6F * spacing);
                    }
                };
            }
        }
        switch (layer) {
            case AMBIENT -> state.ambientAt = next;
            case SIGNATURE -> state.signatureAt = next;
            case MAJOR -> state.majorAt = next;
        }
        data.setDirty();
    }

    private static PhenomenonSites.Definition choose(State state, Layer layer, Realm realm, int stage, long now,
                                                      FractureData data, ServerPlayer player, RandomSource random) {
        PhenomenonSites.Definition choice = null;
        int total = 0;
        for (var pool : List.of(PhenomenonSites.local(realm), PhenomenonSites.common())) {
            for (var def : pool) {
                if (def.layer() != layer || stage < def.stage() || state.cooldown.getOrDefault(def.kind(), 0L) > now
                        || layer != Layer.SIGNATURE && state.active.stream().anyMatch(event -> event.kind == def.kind())
                        || !PhenomenonSites.suitable(def.kind(), realm, player, data)) continue;
                int weight = PhenomenonSites.regionalWeight(def, player) * (def.kind() == state.previous.get(layer) ? 1 : 8);
                if (RelicEnergy.ABYSSAL.present(data.energyMask) && def.kind()==Kind.WHISPER
                        || RelicEnergy.DESTRUCTION.present(data.energyMask) && def.kind()==Kind.DUST
                        || RelicEnergy.ETERNITY.present(data.energyMask) && def.kind()==Kind.CRACK) weight *= 2;
                total += weight;
                if (random.nextInt(total) < weight) choice = def;
            }
        }
        return choice;
    }

    static void unload(ServerLevel level) {
        VIEWERS.remove(level);
        var realm = Realm.of(level.dimension());
        if (realm == null) return;
        var state = FractureData.get(level.getServer()).phenomena.get(realm);
        if (state != null) state.hazards.unload();
    }

    static void sync(ServerPlayer player, FractureData data) {
        var realm = Realm.of(player.level().dimension());
        var state = realm == null ? null : data.phenomena.get(realm);
        long now = player.level().getGameTime();
        FalseVictory.sync(player, data, now);
        if (data.returned && data.returnStart < 0 && state != null && stabilizationAge(data, now) < PhenomenonRules.STABILIZATION_TICKS)
            sendVisible(player, data, state, realm, now, null);
    }

    private static void deliver(ServerLevel level, FractureData data, State state, Realm realm, long now) {
        if (state.active.isEmpty()) {
            VIEWERS.remove(level);
            return;
        }
        var viewers = VIEWERS.computeIfAbsent(level, ignored -> new HashMap<>());
        viewers.keySet().removeIf(id -> {
            var player = level.getServer().getPlayerList().getPlayer(id);
            return player == null || player.level() != level;
        });
        for (var player : level.players()) sendVisible(player, data, state, realm, now, viewers);
    }

    private static void sendVisible(ServerPlayer player, FractureData data, State state, Realm realm, long now,
                                    Map<UUID, Set<Event>> viewers) {
        var cache = viewers != null ? viewers : VIEWERS.computeIfAbsent(player.serverLevel(), ignored -> new HashMap<>());
        var seen = cache.computeIfAbsent(player.getUUID(), ignored -> new HashSet<>());
        // Keep event identities until they expire, including when the player crosses the effect radius.
        seen.retainAll(state.active);
        for (var event : state.active) {
            if (!event.active(now) || viewers != null && seen.contains(event)) continue;
            var actor = event.actor == null ? null : player.server.getPlayerList().getPlayer(event.actor);
            if (actor != null && (actor.level() != player.level() || !eligible(actor))) actor = null;
            if (event.kind == Kind.RESONANCE && actor == null) continue;
            var origin = event.kind == Kind.RESONANCE ? actor.position() : event.origin;
            int range = event.layer == Layer.AMBIENT ? 156 : 350;
            if (origin.distanceToSqr(player.position()) > range * range) continue;
            sendEvent(player, data, realm, event, actor, origin, (int) (now - event.started), state.hazards.confirmed(event), state.hazards.contacts(event));
            seen.add(event);
        }
    }

    static void impact(ServerLevel level, FractureData data, State state, Event event, int flags, int age) {
        var viewers = VIEWERS.get(level);
        if (viewers == null || !state.active.contains(event)) return;
        var realm = Realm.of(level.dimension());
        var actor = event.actor == null ? null : level.getServer().getPlayerList().getPlayer(event.actor);
        if (actor != null && actor.serverLevel() != level) actor = null;
        for (var player : level.players()) {
            var seen = viewers.get(player.getUUID());
            if (seen != null && seen.contains(event)) sendEvent(player, data, realm, event, actor, event.origin, age, flags, state.hazards.contacts(event));
        }
    }

    private static void sendEvent(ServerPlayer player, FractureData data, Realm realm, Event event,
                                  ServerPlayer actor, Vec3 origin, int age, int flags, List<FracturePacket.DebrisContact> contacts) {
        FracturePacket.send(player, data, new FracturePacket.Effect(event.kind, event.origin,
                actor == null ? 0 : actor.getId(), actor == null ? null : origin.add(0, 1, 0), null,
                event.strength, event.started, age, event.mask,
                new Phenomenon(realm, event.seed, event.duration, event.tracks, flags, false, contacts)));
    }

    private static ServerPlayer subject(ServerLevel level) {
        ServerPlayer selected = null;
        int seen = 0;
        for (var player : level.players()) {
            if (eligible(player) && !UnknownGateway.suppresses(level, player.position())
                    && level.random.nextInt(++seen) == 0) selected = player;
        }
        return selected;
    }

    private static boolean eligible(ServerPlayer player) {
        return player.isAlive() && !player.isSpectator() && !(player instanceof FakePlayer);
    }
}

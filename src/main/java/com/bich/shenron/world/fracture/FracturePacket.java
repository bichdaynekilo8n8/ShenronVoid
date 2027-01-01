package com.bich.shenron.world.fracture;

import com.bich.shenron.ShenronMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;

public record FracturePacket(boolean fractured, boolean created, boolean collected, int energyMask, boolean opened,
                             boolean returned, Scene scene, Effect effect, int stabilizationAge) implements CustomPacketPayload {
    public static final String PROTOCOL = "reality_fracture_14";

    public FracturePacket(boolean fractured, boolean created, boolean collected, int energyMask, boolean opened,
                          boolean returned, Scene scene, Effect effect) {
        this(fractured, created, collected, energyMask, opened, returned, scene, effect, -1);
    }
    public record Scene(int tick, Vec3 dragon, Vec3 relic, float yaw, Vec3 portal) {
        public Scene(int tick, Vec3 dragon, Vec3 relic, float yaw) { this(tick, dragon, relic, yaw, relic); }
    }
    public enum Kind {
        RETURN(FractureTimeline.RETURN_END), CRACK(400), TREMOR(140), DISTORTION(280), WHISPER(110), DUST(320), SKY_PULSE(260),
        RESONANCE(160), ABSORPTION(RelicEnergy.ABSORPTION_TICKS), CLAIM(44),
        VOID_THUNDERSTORM(130), BLACK_SUN(1200), VOID_FOG(300), BLACK_RAIN(400), SHADOW_INVASION(100),
        INFERNAL_ERUPTION(140), HELLFIRE_STORM(240), SOUL_ESCAPE(160), NETHER_CEILING_FRACTURE(200), LAVA_REVERSAL(120),
        VOID_HEARTBEAT(148), ABYSS_LIGHTNING(170), VOID_SINGULARITY(200), DRAGON_AFTERIMAGE(160),
        ABYSSAL_WATCHER(120), REALITY_COLLAPSE(640),
        AWAKENING(GuardianEncounter.AWAKENING_TICKS), FINAL_CONVERGENCE(GuardianScenes.CONVERGENCE_TICKS),
        GUARDIAN_READY(48), GUARDIAN_DENIED(25), CANCEL_AWAKENING(1), GUARDIAN_ACTIVE(110), GATEWAY_PULSE(75),
        RELIC_TARGET(48), RELIC_CHANNEL(RelicFlight.TIMEOUT), RELIC_STOP(1);

        private final int duration;
        Kind(int duration) { this.duration = duration; }
        public int duration() { return duration; }

        public boolean environmental() { return this != ABSORPTION && this != CLAIM && ordinal() < AWAKENING.ordinal(); }
        public boolean relicLink() { return this == RELIC_TARGET || this == RELIC_CHANNEL || this == RELIC_STOP; }
        private boolean carriesEnergy() {
            return this == ABSORPTION || this == AWAKENING || this == GUARDIAN_READY || this == CANCEL_AWAKENING
                    || this == GUARDIAN_ACTIVE || relicLink();
        }
    }

    public record Track(Vec3 from, Vec3 to, int delay, boolean hazardous) {
        public Track(Vec3 from, Vec3 to, int delay) { this(from, to, delay, false); }
    }

    public static final int MAX_CONTACTS = PhenomenonRules.MAX_POINTS * 4;
    static final int PREVIEW_STOP = -1, PREVIEW_CLEAR = -2;

    public record DebrisContact(int lane, int age, Vec3 position, net.minecraft.core.Direction face) { }

    public record Phenomenon(PhenomenonRules.Realm realm, long seed, int duration, List<Track> tracks,
                             int confirmed, boolean preview, List<DebrisContact> contacts) {
        public Phenomenon(PhenomenonRules.Realm realm, long seed, int duration, List<Track> tracks,
                          int confirmed, boolean preview) {
            this(realm, seed, duration, tracks, confirmed, preview, List.of());
        }
        public Phenomenon(PhenomenonRules.Realm realm, long seed, int duration, List<Track> tracks) {
            this(realm, seed, duration, tracks, 0, false);
        }

        public boolean fired(int lane) { return (confirmed & (1 << lane)) != 0; }
    }

    public record Link(java.util.UUID boss, int holderId, boolean offHand) { }

    public record Source(int id, java.util.UUID uuid) { }

    public record Effect(Kind kind, Vec3 origin, int actorId, Vec3 destination, RelicEnergy energy, float strength,
                         long started, int elapsed, int energyMask, Phenomenon phenomenon, Link link, Source source) {
        public Effect(Kind kind, Vec3 origin, int actorId, Vec3 destination, RelicEnergy energy, float strength,
                      long started, int elapsed, int energyMask, Phenomenon phenomenon, Link link) {
            this(kind, origin, actorId, destination, energy, strength, started, elapsed, energyMask, phenomenon, link, null);
        }

        public Effect(Kind kind, Vec3 origin, int actorId, Vec3 destination, RelicEnergy energy, float strength,
                      long started, int elapsed, int energyMask, Phenomenon phenomenon) {
            this(kind, origin, actorId, destination, energy, strength, started, elapsed, energyMask, phenomenon, null);
        }

        public int holderId() { return link == null ? 0 : link.holderId(); }
        public boolean offHand() { return link != null && link.offHand(); }

        public Effect(Kind kind, Vec3 origin, int actorId, Vec3 destination, RelicEnergy energy, float strength,
                      long started, int elapsed, int energyMask) {
            this(kind, origin, actorId, destination, energy, strength, started, elapsed, energyMask, null);
        }

        public Effect(Kind kind, Vec3 origin, int actorId, Vec3 destination, RelicEnergy energy, float strength) {
            this(kind, origin, actorId, destination, energy, strength, -1, 0, 0);
        }

        public int duration() { return phenomenon == null ? kind.duration() : phenomenon.duration; }

    }

    public record ActiveEffect(Effect effect, long at) {
        public double age(long now, double partial) {
            // Share the server world clock when available, including for a late join or a correction.
            if ((effect.phenomenon != null || effect.link != null || effect.kind == Kind.CLAIM
                    || effect.kind == Kind.ABSORPTION || effect.kind == Kind.FINAL_CONVERGENCE)
                    && effect.started >= 0 && now >= effect.started)
                return Math.max(effect.elapsed, now - effect.started + partial);
            return effect.elapsed + Math.max(0, now - at + partial);
        }
    }
    public record Received(FracturePacket packet, long at) {
        public double age(long now, float partial) {
            int tick = packet.scene.tick;
            double elapsed = Math.max(0, now - at + partial);
            return tick + elapsed;
        }
    }

    public static final Type<FracturePacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "reality_fracture"));
    public static final StreamCodec<RegistryFriendlyByteBuf, FracturePacket> CODEC = StreamCodec.of(
            (buf, packet) -> {
                buf.writeBoolean(packet.fractured());
                buf.writeBoolean(packet.created());
                buf.writeBoolean(packet.collected());
                buf.writeByte(packet.energyMask());
                buf.writeBoolean(packet.opened());
                buf.writeBoolean(packet.returned());
                buf.writeVarInt(packet.stabilizationAge());
                var scene = packet.scene();
                buf.writeBoolean(scene != null);
                if (scene != null) {
                    buf.writeVarInt(scene.tick());
                    buf.writeVec3(scene.dragon());
                    buf.writeVec3(scene.relic());
                    buf.writeFloat(scene.yaw());
                    buf.writeVec3(scene.portal());
                }
                var effect = packet.effect();
                buf.writeBoolean(effect != null);
                if (effect != null) {
                    buf.writeEnum(effect.kind());
                    buf.writeVec3(effect.origin());
                    buf.writeVarInt(effect.actorId());
                    buf.writeBoolean(effect.destination() != null);
                    if (effect.destination() != null) buf.writeVec3(effect.destination());
                    if (effect.kind().carriesEnergy()) buf.writeEnum(effect.energy());
                    buf.writeFloat(effect.strength());
                    buf.writeLong(effect.started());
                    buf.writeVarInt(effect.elapsed());
                    buf.writeByte(effect.energyMask());
                    if (effect.kind.relicLink()) {
                        buf.writeUUID(effect.link.boss());
                        buf.writeVarInt(effect.holderId());
                        buf.writeBoolean(effect.offHand());
                    }
                    if (effect.kind == Kind.ABSORPTION || effect.kind == Kind.AWAKENING) {
                        buf.writeBoolean(effect.source != null);
                        if (effect.source != null) {
                            buf.writeVarInt(effect.source.id);
                            buf.writeUUID(effect.source.uuid);
                        }
                    }
                    buf.writeBoolean(effect.phenomenon != null);
                    if (effect.phenomenon != null) {
                        var event = effect.phenomenon;
                        buf.writeEnum(event.realm);
                        buf.writeLong(event.seed);
                        buf.writeVarInt(event.duration);
                        buf.writeVarInt(event.confirmed);
                        buf.writeBoolean(event.preview);
                        buf.writeVarInt(event.tracks.size());
                        for (var track : event.tracks) {
                            buf.writeVec3(track.from);
                            buf.writeVec3(track.to);
                            buf.writeVarInt(track.delay);
                            buf.writeBoolean(track.hazardous);
                        }
                        buf.writeVarInt(event.contacts.size());
                        for (var contact : event.contacts) {
                            buf.writeVarInt(contact.lane);
                            buf.writeVarInt(contact.age);
                            buf.writeVec3(contact.position);
                            buf.writeEnum(contact.face);
                        }
                    }
                }
            }, buf -> {
                boolean fractured = buf.readBoolean(), created = buf.readBoolean(), collected = buf.readBoolean();
                int mask = Math.clamp(buf.readByte(), 0, RelicEnergy.ALL);
                boolean opened = buf.readBoolean(), returned = buf.readBoolean();
                int age = buf.readVarInt();
                var scene = buf.readBoolean() ? new Scene(buf.readVarInt(), buf.readVec3(), buf.readVec3(), buf.readFloat(), buf.readVec3()) : null;
                return new FracturePacket(fractured, created, collected, mask, opened, returned, scene,
                        buf.readBoolean() ? decodeEffect(buf) : null, age);
            });
    private static final WeakHashMap<Level, Received> CLIENT = new WeakHashMap<>();
    private static final WeakHashMap<Level, ArrayDeque<ActiveEffect>> CLIENT_EFFECTS = new WeakHashMap<>();

    private static final WeakHashMap<Level, Effect> INTERRUPTED = new WeakHashMap<>();
    private static final WeakHashMap<Level, Long> RETIRED_CAST = new WeakHashMap<>();

    public static boolean interrupted(Level level, Effect channel) {
        var stop = INTERRUPTED.get(level);
        return stop != null && channel.link != null && stop.started == channel.started
                && stop.link.boss.equals(channel.link.boss);
    }

    private static Effect decodeEffect(RegistryFriendlyByteBuf buf) {
        Kind kind = buf.readEnum(Kind.class);
        Vec3 from = buf.readVec3();
        int actor = buf.readVarInt();
        Vec3 to = buf.readBoolean() ? buf.readVec3() : null;
        RelicEnergy energy = kind.carriesEnergy() ? buf.readEnum(RelicEnergy.class) : null;
        float strength = Math.clamp(buf.readFloat(), 0, 1);
        long started = buf.readLong();
        int elapsed = Math.clamp(buf.readVarInt(), 0, FractureTimeline.RETURN_END);
        int mask = Math.clamp(buf.readByte(), 0, RelicEnergy.ALL);
        Link link = kind.relicLink() ? new Link(buf.readUUID(), buf.readVarInt(), buf.readBoolean()) : null;
        Source source = (kind == Kind.ABSORPTION || kind == Kind.AWAKENING) && buf.readBoolean()
                ? new Source(buf.readVarInt(), buf.readUUID()) : null;
        Phenomenon event = null;
        if (buf.readBoolean()) {
            var realm = buf.readEnum(PhenomenonRules.Realm.class);
            long seed = buf.readLong();
            int duration = Math.clamp(buf.readVarInt(), 1, FractureTimeline.RETURN_END);
            int confirmed = buf.readVarInt();
            boolean preview = buf.readBoolean();
            int size = buf.readVarInt();
            if (size < 0 || size > PhenomenonRules.MAX_POINTS) throw new IllegalArgumentException("Invalid phenomenon track count");
            var points = new ArrayList<Track>(size);
            for (int i = 0; i < size; i++) points.add(new Track(buf.readVec3(), buf.readVec3(), buf.readVarInt(), buf.readBoolean()));
            int contacts = buf.readVarInt();
            if (contacts < 0 || contacts > MAX_CONTACTS) throw new IllegalArgumentException("Invalid debris contact count");
            var impacts = new ArrayList<DebrisContact>(contacts);
            for (int i = 0; i < contacts; i++) {
                int lane = buf.readVarInt(), tick = buf.readVarInt();
                Vec3 position = buf.readVec3();
                var face = buf.readEnum(net.minecraft.core.Direction.class);
                if (lane < 0 || lane >= MAX_CONTACTS || tick < 0 || tick >= duration
                        || !Double.isFinite(position.lengthSqr())) throw new IllegalArgumentException("Invalid debris contact");
                impacts.add(new DebrisContact(lane, tick, position, face));
            }
            event = new Phenomenon(realm, seed, duration, List.copyOf(points), confirmed & ((1 << size) - 1), preview,
                    List.copyOf(impacts));
        }
        return new Effect(kind, from, actor, to, energy, strength, started, elapsed, mask, event, link, source);
    }

    @Override public Type<FracturePacket> type() { return TYPE; }

    static void broadcast(MinecraftServer server, FractureData data) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) send(player, data);
    }

    static void send(ServerPlayer player, FractureData data) {
        send(player, data, null);
        RealityPhenomena.sync(player, data);
        GuardiansOfReality.sync(player, data, player.level().getGameTime());
    }

    static void broadcastProgress(MinecraftServer server, FractureData data, ServerLevel level, Effect effect) {
        for (ServerPlayer player : server.getPlayerList().getPlayers())
            send(player, data, player.level() == level && canSee(player, effect) ? effect : null);
    }

    private static boolean canSee(ServerPlayer player, Effect effect) {
        return effect.kind == Kind.RETURN || player.distanceToSqr(effect.origin) < 144 * 144
                || effect.actorId != 0 && effect.destination != null && player.distanceToSqr(effect.destination) < 80 * 80;
    }

    static void send(ServerPlayer player, FractureData data, Effect effect) {
        if (player.connection == null || player.connection.getConnection().channel() == null
                || !NetworkRegistry.hasChannel(player.connection, TYPE.id())) return;
        var level = player.serverLevel();
        Scene visible = null;
        if (level.dimension().equals(Level.END) && data.fractureStarted >= 0 && data.impactSite != null) {
            int age = (int) Math.clamp(level.getGameTime() - data.fractureStarted, 0, Integer.MAX_VALUE);
            boolean discovery = !data.collected && data.location != null && data.location.dimension().equals(Level.END);
            if (age < FractureTimeline.END || discovery) {
                var site = discovery && age >= FractureTimeline.CLAIM ? data.location : data.impactSite;
                visible = new Scene(age, data.dragonEcho, Vec3.atBottomCenterOf(site.pos()), data.dragonYaw,
                        level.getDragonFight() == null ? data.dragonEcho : level.getDragonFight().saveData().exitPortalLocation()
                            .map(Vec3::atCenterOf).orElse(data.dragonEcho));
            }
        }
        PacketDistributor.sendToPlayer(player, new FracturePacket(data.fractured, data.created, data.collected,
                data.energyMask, data.opened, data.returned, visible, effect,
                RealityPhenomena.stabilizationAge(data, level.getGameTime())));
    }

    public static void forgetClient(Level level) {
        CLIENT.remove(level);
        CLIENT_EFFECTS.remove(level);
        INTERRUPTED.remove(level);
        RETIRED_CAST.remove(level);
    }

    public static Received clientScene(Level level) {
        if (level == null || !level.dimension().equals(Level.END)) return null;
        var snapshot = CLIENT.get(level);
        return snapshot == null || snapshot.packet.scene == null ? null : snapshot;
    }

    public static Iterable<ActiveEffect> clientEffects(Level level) {
        var effects = CLIENT_EFFECTS.get(level);
        if (effects == null || level == null) return List.of();
        long now = level.getGameTime();
        boolean stable = clientStabilizationAge(level, 0) >= PhenomenonRules.STABILIZATION_TICKS;
        effects.removeIf(active -> active.age(now, 0) >= active.effect.duration()
                || stable && active.effect.kind.environmental() && (active.effect.phenomenon == null || !active.effect.phenomenon.preview));
        return effects;
    }

    static Effect clientLink(Level level) {
        var effects = CLIENT_EFFECTS.get(level);
        if (effects != null) for (var active : effects)
            if (active.effect.link != null && active.age(level.getGameTime(), 0) < active.effect.duration())
                return active.effect;
        return null;
    }

    static boolean replaceLink(ArrayDeque<ActiveEffect> effects, Effect incoming) {
        // A delayed stop may retire only its own session, never the next holder's binding.
        if (incoming.kind == Kind.RELIC_STOP) {
            effects.removeIf(a -> a.effect.link != null && incoming.link.boss.equals(a.effect.link.boss)
                    && (a.effect.kind == Kind.RELIC_TARGET ? a.effect.started <= incoming.started
                    : a.effect.started == incoming.started));
            return false;
        }
        for (var active : effects) {
            var previous = active.effect;
            if (previous.link == null) continue;
            boolean binding = previous.kind == Kind.RELIC_CHANNEL;
            if (binding && incoming.kind == Kind.RELIC_TARGET) return false;
            if (previous.kind == incoming.kind && previous.started > incoming.started) return false;
            if (binding && incoming.kind == Kind.RELIC_CHANNEL && previous.started == incoming.started
                    && previous.elapsed >= incoming.elapsed) return false;
        }
        effects.removeIf(a -> a.effect.link != null);
        return true;
    }

    public static double clientStabilizationAge(Level level, double partial) {
        var snapshot = CLIENT.get(level);
        return snapshot == null || snapshot.packet.stabilizationAge < 0 ? -1
                : snapshot.packet.stabilizationAge + Math.max(0, level.getGameTime() - snapshot.at + partial);
    }

    private static boolean preview(Effect effect) {
        return effect.phenomenon != null && effect.phenomenon.preview;
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar(PROTOCOL);
        registrar.playToServer(FalseVictory.Ready.TYPE, FalseVictory.Ready.CODEC, (message, context) ->
                context.enqueueWork(() -> {
                    if (context.player() instanceof ServerPlayer player) FalseVictory.ready(player, message.id());
                }));
        UnknownGatewayPacket.register(event.registrar(PROTOCOL + "-gateway_trinity1"));
        AbyssalShake.register(registrar);
        DomainPacket.register(event.registrar(PROTOCOL + "-domain3"));
        registrar.playToClient(TYPE, CODEC, (packet, context) -> context.enqueueWork(() -> {
            var level = context.player().level();
            if (!level.isClientSide) return;
            if (packet.effect != null && packet.effect.phenomenon != null
                    && packet.effect.phenomenon.realm != PhenomenonRules.Realm.of(level.dimension())) return;
            if (packet.effect != null && packet.effect.link != null && level.dimension() != packet.effect.energy.realm()) return;
            if (packet.effect != null && (packet.effect.kind == Kind.AWAKENING || packet.effect.kind == Kind.CANCEL_AWAKENING)
                    && level.dimension() != packet.effect.energy.realm()) return;
            CLIENT.put(level, new Received(packet, level.getGameTime()));
            if (packet.effect != null) {
                var effects = CLIENT_EFFECTS.computeIfAbsent(level, ignored -> new ArrayDeque<>());
                var incoming = packet.effect;
                if (incoming.kind == Kind.RELIC_CHANNEL
                        && incoming.started <= RETIRED_CAST.getOrDefault(level, Long.MIN_VALUE)) return;
                if (packet.effect.link != null && !replaceLink(effects, packet.effect)) {
                    if (incoming.kind == Kind.RELIC_STOP && incoming.elapsed > 0) {
                        long retired = RETIRED_CAST.getOrDefault(level, Long.MIN_VALUE);
                        if (incoming.started >= retired) {
                            RETIRED_CAST.put(level, incoming.started);
                            if (incoming.strength > 0) INTERRUPTED.put(level, incoming);
                        }
                    }
                    return;
                }
                if (preview(incoming) && incoming.actorId < 0) {
                    effects.removeIf(a -> preview(a.effect) && (incoming.actorId == PREVIEW_CLEAR || a.effect.kind == incoming.kind));
                    return;
                }
                if (incoming.kind == Kind.RETURN)
                    effects.removeIf(a -> a.effect.kind == Kind.RETURN && preview(a.effect) == preview(incoming));
                if (preview(incoming)) effects.removeIf(a -> preview(a.effect) && a.effect.kind == incoming.kind);
                if (packet.effect.kind == Kind.CANCEL_AWAKENING) {
                    effects.removeIf(active -> active.effect.kind == Kind.AWAKENING && active.effect.energy == packet.effect.energy
                            && active.effect.started == packet.effect.started);
                    return;
                }
                if (packet.effect.kind == Kind.AWAKENING)
                    effects.removeIf(active -> active.effect.kind == Kind.GUARDIAN_READY && active.effect.energy == packet.effect.energy);
                if (packet.effect.kind == Kind.GUARDIAN_READY || packet.effect.kind == Kind.GUARDIAN_DENIED) {
                    effects.removeIf(active -> active.effect.kind == packet.effect.kind
                            || packet.effect.kind == Kind.GUARDIAN_DENIED && active.effect.kind == Kind.GUARDIAN_READY);
                } else if (packet.effect.started >= 0) {
                    effects.removeIf(active -> active.effect.kind == packet.effect.kind
                            && active.effect.energy == packet.effect.energy && active.effect.started == packet.effect.started
                            && preview(active.effect) == preview(packet.effect));
                }
                if (incoming.kind.environmental()) {
                    int ambient = 0;
                    ActiveEffect oldestPreview = null;
                    for (var a : effects) {
                        if (!a.effect.kind.environmental()) continue;
                        ambient++;
                        if (oldestPreview == null && preview(a.effect)) oldestPreview = a;
                    }
                    if (ambient >= PhenomenonRules.MAX_EVENTS) {
                        if (oldestPreview == null) return;
                        effects.remove(oldestPreview);
                    }
                }
                if (effects.size() >= PhenomenonRules.MAX_EVENTS + 8) effects.removeFirst();
                effects.addLast(new ActiveEffect(packet.effect, level.getGameTime()));
            }
        }));
    }
}

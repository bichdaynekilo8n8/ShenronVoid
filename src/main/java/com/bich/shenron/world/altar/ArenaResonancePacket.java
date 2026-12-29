package com.bich.shenron.world.altar;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.world.UnknownRealm;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

public record ArenaResonancePacket(UUID caster, int skill, int layout, int phase, long started, long impact,
                                   long expires, Vec3 origin, Vec3 focus) implements CustomPacketPayload {
    public enum Stage { CAST, CHARGE, IMPACT, RECOVERY }
    static final Type<ArenaResonancePacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "arena_resonance"));
    static final StreamCodec<RegistryFriendlyByteBuf, ArenaResonancePacket> CODEC = StreamCodec.of(
            (buffer, cue) -> {
                buffer.writeUUID(cue.caster);
                buffer.writeVarInt(cue.skill);
                buffer.writeVarInt(cue.layout);
                buffer.writeByte(cue.phase);
                buffer.writeLong(cue.started);
                buffer.writeLong(cue.impact);
                buffer.writeLong(cue.expires);
                writePoint(buffer, cue.origin);
                writePoint(buffer, cue.focus);
            },
            buffer -> new ArenaResonancePacket(buffer.readUUID(), buffer.readVarInt(), buffer.readVarInt(),
                    buffer.readUnsignedByte(), buffer.readLong(), buffer.readLong(), buffer.readLong(),
                    readPoint(buffer), readPoint(buffer)));

    private static void writePoint(RegistryFriendlyByteBuf buffer, Vec3 point) {
        buffer.writeDouble(point.x);
        buffer.writeDouble(point.y);
        buffer.writeDouble(point.z);
    }

    private static Vec3 readPoint(RegistryFriendlyByteBuf buffer) {
        return new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble());
    }

    record Key(UUID caster, int skill) { }
    private static final int MAX_ECHOES = 12;
    private static final Map<Level, ClientState> CLIENT = new WeakHashMap<>();

    private static final class ClientState {
        final Map<Key, ArenaResonancePacket> active = new LinkedHashMap<>();
        final List<ArenaResonancePacket> echoes = new ArrayList<>();
    }

    @Override public Type<ArenaResonancePacket> type() { return TYPE; }
    Key key() { return new Key(caster, skill); }
    public ArenaResonanceProfile profile() { return ArenaResonanceProfile.byId(skill); }

    public Stage stage(double now) {
        if (impact >= 0) return now - impact < 5 ? Stage.IMPACT : Stage.RECOVERY;
        return now - started < 4 ? Stage.CAST : Stage.CHARGE;
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("arena_resonance_1").playToClient(TYPE, CODEC,
                (packet, context) -> context.enqueueWork(() -> accept(context.player().level(), packet)));
    }

    static void accept(Level level, ArenaResonancePacket packet) {
        if (!level.isClientSide() || !level.dimension().equals(UnknownRealm.KEY) || packet.profile() == null) return;
        var state = CLIENT.computeIfAbsent(level, ignored -> new ClientState());
        var previous = state.active.get(packet.key());
        if (previous != null && previous.started > packet.started) return;
        if (packet.expires < 0) {
            state.active.remove(packet.key());
            state.echoes.removeIf(echo -> echo.key().equals(packet.key()) && echo.started <= packet.started);
            return;
        }
        if (previous != null && previous.impact >= 0 && packet.started == previous.started
                && (packet.impact > previous.impact || packet.impact == previous.impact && !packet.focus.equals(previous.focus))
                && previous.expires > level.getGameTime()) {
            if (state.echoes.size() == MAX_ECHOES) state.echoes.removeFirst();
            state.echoes.add(previous);
        }
        state.active.put(packet.key(), packet);
    }

    public static List<ArenaResonancePacket> visible(Level level) {
        var state = CLIENT.get(level);
        if (state == null) return List.of();
        long now = level.getGameTime();
        state.active.values().removeIf(cue -> cue.expires <= now);
        state.echoes.removeIf(cue -> cue.expires <= now);
        var result = new ArrayList<>(state.active.values());
        result.addAll(state.echoes);
        return result;
    }
}

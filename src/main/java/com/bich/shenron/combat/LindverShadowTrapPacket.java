package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.LindverShadeEntity;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** One cue per native detonation. The armed phase uses the tracked shade's entity data. */
public record LindverShadowTrapPacket(ResourceLocation dimension, UUID shade, long tick, Vec3 center,
                                     boolean touched, List<Lock> locks) implements CustomPacketPayload {
    public record Lock(int entityId, UUID uuid) {}

    public static final double RANGE = 40.0;
    static final int MAX_LOCKS = 16;
    private static final Type<LindverShadowTrapPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "lindver_shadow_trap_visual"));
    private static final StreamCodec<RegistryFriendlyByteBuf, LindverShadowTrapPacket> CODEC = StreamCodec.of(
            (buffer, cue) -> {
                buffer.writeResourceLocation(cue.dimension);
                buffer.writeUUID(cue.shade);
                buffer.writeVarLong(cue.tick);
                buffer.writeVec3(cue.center);
                buffer.writeBoolean(cue.touched);
                buffer.writeCollection(cue.locks, (out, lock) -> {
                    out.writeVarInt(lock.entityId);
                    out.writeUUID(lock.uuid);
                });
            }, buffer -> new LindverShadowTrapPacket(buffer.readResourceLocation(), buffer.readUUID(),
                    buffer.readVarLong(), buffer.readVec3(), buffer.readBoolean(), readLocks(buffer)));

    private static List<Lock> readLocks(RegistryFriendlyByteBuf buffer) {
        int count = buffer.readVarInt();
        if (count < 0 || count > MAX_LOCKS) throw new DecoderException("Invalid Shadow Trap lock count: " + count);
        var locks = new ArrayList<Lock>(count);
        for (int i = 0; i < count; i++) locks.add(new Lock(buffer.readVarInt(), buffer.readUUID()));
        return List.copyOf(locks);
    }

    static void detonate(ServerLevel level, LindverShadeEntity shade, Vec3 center, boolean touched, List<Lock> locks) {
        var cue = new LindverShadowTrapPacket(level.dimension().location(), shade.getUUID(), level.getGameTime(),
                center, touched, List.copyOf(locks));
        PacketDistributor.sendToPlayersNear(level, null, center.x, center.y, center.z, RANGE, cue);
    }

    @Override public Type<LindverShadowTrapPacket> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("lindver_shadow_trap_visual_1").playToClient(TYPE, CODEC, (cue, context) -> {
            if (context.player().level().dimension().location().equals(cue.dimension))
                NeoForge.EVENT_BUS.post(new Received(cue));
        });
    }

    public static final class Received extends Event {
        public final LindverShadowTrapPacket cue;

        private Received(LindverShadowTrapPacket cue) {
            this.cue = cue;
        }
    }
}

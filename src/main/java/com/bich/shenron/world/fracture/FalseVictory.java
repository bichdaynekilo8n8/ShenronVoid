package com.bich.shenron.world.fracture;

import com.bich.shenron.ShenronMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.util.FakePlayer;

import java.util.List;
import java.util.UUID;

import static com.bich.shenron.world.fracture.FractureTimeline.*;

/** A single global projection, separate from the repeating, damaging weather scheduler. */
public final class FalseVictory {
    private FalseVictory() {}

    public record Ready(UUID id) implements CustomPacketPayload {
        static final Type<Ready> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "heart_ready"));
        static final StreamCodec<RegistryFriendlyByteBuf, Ready> CODEC = StreamCodec.of(
                (buf, p) -> buf.writeUUID(p.id), buf -> new Ready(buf.readUUID()));
        @Override public Type<Ready> type() { return TYPE; }
    }

    private static boolean present(ServerPlayer p) {
        return p.level().dimension() == Level.OVERWORLD && p.isAlive() && !p.isSpectator()
                && !p.isRemoved() && !(p instanceof FakePlayer);
    }

    static void credits(ServerPlayer player) {
        var data = FractureData.get(player.server);
        if (data.fractured && !data.returned && !data.creditsSeen && !(player instanceof FakePlayer)) {
            data.creditsSeen = true;
            data.setDirty();
        }
    }

    static void ready(ServerPlayer player, UUID id) {
        if (!present(player)) return;
        var data = FractureData.get(player.server);
        if ((!data.creditsSeen && !player.seenCredits) || !data.fractured || !data.collected || data.returned || data.returnStart >= 0
                || !id.equals(data.relicId) || RealityFracture.carriedRelic(data, player).isEmpty()) return;
        data.returnStart = player.server.overworld().getGameTime();
        data.witnesses.add(player.getUUID());
        data.checkpoint(player.server);
        FracturePacket.broadcast(player.server, data);
    }

    static void sync(ServerPlayer player, FractureData data, long now) {
        if (data.returnStart < 0 || data.pausedAt >= 0 || player.level().dimension() != Level.OVERWORLD) return;
        long age = now - data.returnStart;
        if (age < 0 || age >= RETURN_END) return;
        if (present(player) && data.witnesses.add(player.getUUID())) {
            if (data.returned) FractureAdvancement.REALITY_IS_BREAKING.grant(player);
            data.setDirty();
        }
        var scene = new FracturePacket.Phenomenon(PhenomenonRules.Realm.OVERWORLD,
                data.relicId.getLeastSignificantBits(), RETURN_END, List.of());
        FracturePacket.send(player, data, new FracturePacket.Effect(FracturePacket.Kind.RETURN,
                player.position(), 0, null, null, 1, data.returnStart, (int)age, data.energyMask, scene));
    }

    static void tick(MinecraftServer server, FractureData data, long now) {
        if (data.returnStart < 0) return;
        var world = server.overworld();
        if (world.players().stream().noneMatch(FalseVictory::present)) {
            if (data.pausedAt < 0) {
                data.pausedAt = now;
                data.setDirty();
            }
            return;
        }
        if (data.pausedAt >= 0) {
            data.returnStart += Math.max(0, now - data.pausedAt);
            data.pausedAt = -1;
            data.setDirty();
            FracturePacket.broadcast(server, data);
        }
        long t = now - data.returnStart;
        if (t >= TRUTH && !data.returned) {
            data.returned = true;
            for (UUID id : data.witnesses) FractureAdvancement.REALITY_IS_BREAKING.grant(server, data, id);
            if (data.holder != null) {
                var holder = server.getPlayerList().getPlayer(data.holder);
                if (holder != null) {
                    var heart = RealityFracture.carriedRelic(data, holder);
                    if (!heart.isEmpty()) {
                        heart.remove(RelicComponents.VEILED.get());
                        holder.getInventory().setChanged();
                    }
                }
                FractureAdvancement.CHOSEN_FRAGMENT.grant(server, data, data.holder);
            }
            data.checkpoint(server);
            // Publish custody and progress only. Do not re-anchor an active sky scene.
            for (var player : server.getPlayerList().getPlayers()) FracturePacket.send(player, data, null);
        }
        if (t >= RETURN_END) {
            data.returnStart = -1;
            data.witnesses.clear();
            for (var realm : PhenomenonRules.Realm.values()) {
                var state = new RealityPhenomena.State();
                state.ambientAt = now + 800;
                state.signatureAt = now + 1400;
                state.majorAt = now + 2100;
                data.phenomena.put(realm, state);
            }
            data.checkpoint(server);
            FracturePacket.broadcast(server, data);
        }
    }
}

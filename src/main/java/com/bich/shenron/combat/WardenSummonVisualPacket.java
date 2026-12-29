package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.UUID;

/** One visual cue per committed spawn, end of emergence and final removal. */
public record WardenSummonVisualPacket(ResourceLocation dimension, UUID warden, Stage stage,
                                       long tick, Vec3 feet, float yaw) implements CustomPacketPayload {
    public static final double RANGE = 80;
    public enum Stage {
        OPEN(154), SEAL(26), DISSOLVE(32);

        public final int lifetime;
        Stage(int lifetime) { this.lifetime = lifetime; }
    }

    public static final Type<WardenSummonVisualPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "warden_summon_visual"));
    private static final StreamCodec<RegistryFriendlyByteBuf, WardenSummonVisualPacket> CODEC = StreamCodec.of(
            (buf, cue) -> {
                buf.writeResourceLocation(cue.dimension);
                buf.writeUUID(cue.warden);
                buf.writeEnum(cue.stage);
                buf.writeVarLong(cue.tick);
                buf.writeVec3(cue.feet);
                buf.writeFloat(cue.yaw);
            }, buf -> new WardenSummonVisualPacket(buf.readResourceLocation(), buf.readUUID(),
                    buf.readEnum(Stage.class), buf.readVarLong(), buf.readVec3(), buf.readFloat()));

    @Override public Type<WardenSummonVisualPacket> type() { return TYPE; }

    public static WardenSummonVisualPacket publish(ServerLevel level, Warden warden, Stage stage, Vec3 feet) {
        var cue = new WardenSummonVisualPacket(level.dimension().location(), warden.getUUID(), stage,
                level.getGameTime(), feet, warden.getYRot());
        PacketDistributor.sendToPlayersNear(level, null, feet.x, feet.y, feet.z, RANGE, cue);
        return cue;
    }

    public void sendOpenTo(ServerPlayer player) {
        if (player.distanceToSqr(feet) <= RANGE * RANGE && player.level().getGameTime() < tick + stage.lifetime)
            PacketDistributor.sendToPlayer(player, this);
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("warden_summon_visual_1").playToClient(TYPE, CODEC, (cue, context) -> {
            if (context.player().level().dimension().location().equals(cue.dimension))
                NeoForge.EVENT_BUS.post(new Received(cue));
        });
    }

    public static final class Received extends Event {
        public final WardenSummonVisualPacket cue;
        private Received(WardenSummonVisualPacket cue) { this.cue = cue; }
    }
}

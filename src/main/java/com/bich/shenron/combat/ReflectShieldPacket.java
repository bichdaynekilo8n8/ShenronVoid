package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.ShenronBossEntity;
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

/** Cosmetic state and confirmed contacts for Skill 14. */
public record ReflectShieldPacket(ResourceLocation dimension, int owner, Cue cue,
                                  ReflectShieldGeometry.Surface surface, int elapsed, int remaining,
                                  float rate, Hit hit) implements CustomPacketPayload {
    public enum Cue { WINDUP, ACTIVE, HIT, END, CLEAR }
    public record Hit(Vec3 direction, Vec3 point, Vec3 returned) {}

    public static final int VIEW = 80;
    private static final Type<ReflectShieldPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "reflect_shield"));
    private static final StreamCodec<RegistryFriendlyByteBuf, ReflectShieldPacket> CODEC =
            StreamCodec.of(ReflectShieldPacket::write, ReflectShieldPacket::read);

    private static void write(RegistryFriendlyByteBuf buf, ReflectShieldPacket p) {
        buf.writeResourceLocation(p.dimension);
        buf.writeVarInt(p.owner);
        buf.writeEnum(p.cue);
        if (p.cue == Cue.CLEAR) return;
        buf.writeVec3(p.surface.center());
        buf.writeFloat((float) p.surface.width());
        buf.writeFloat((float) p.surface.height());
        buf.writeVarInt(p.elapsed);
        buf.writeVarInt(p.remaining);
        buf.writeFloat(p.rate);
        if (p.cue == Cue.HIT) {
            buf.writeVec3(p.hit.direction);
            buf.writeVec3(p.hit.point);
            buf.writeVec3(p.hit.returned);
        }
    }

    private static ReflectShieldPacket read(RegistryFriendlyByteBuf buf) {
        var dimension = buf.readResourceLocation();
        int owner = buf.readVarInt();
        Cue cue = buf.readEnum(Cue.class);
        if (cue == Cue.CLEAR) return new ReflectShieldPacket(dimension, owner, cue, null, 0, 0, 0, null);
        var surface = new ReflectShieldGeometry.Surface(buf.readVec3(), buf.readFloat(), buf.readFloat());
        int elapsed = buf.readVarInt(), remaining = buf.readVarInt();
        float rate = buf.readFloat();
        Hit hit = cue == Cue.HIT ? new Hit(buf.readVec3(), buf.readVec3(), buf.readVec3()) : null;
        return new ReflectShieldPacket(dimension, owner, cue, surface, elapsed, remaining, rate, hit);
    }

    static void send(ServerLevel level, ShenronBossEntity boss, Cue cue, int elapsed, int remaining, Hit hit) {
        var surface = ReflectShieldGeometry.surface(boss, boss.position());
        float rate = (float) (com.bich.shenron.temporal.TemporalDominion.accelerated(boss) ? 3
                : com.bich.shenron.temporal.TemporalDominion.rate(boss));
        var packet = new ReflectShieldPacket(level.dimension().location(), boss.getId(), cue, surface,
                elapsed, remaining, rate, hit);
        if (cue == Cue.CLEAR || cue == Cue.END)
            PacketDistributor.sendToPlayersInDimension(level, packet);
        else PacketDistributor.sendToPlayersNear(level, null, boss.getX(), boss.getY(), boss.getZ(), VIEW + 18, packet);
    }

    @Override public Type<ReflectShieldPacket> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("reflect_shield_1").playToClient(TYPE, CODEC, (packet, context) -> {
            if (context.player().level().dimension().location().equals(packet.dimension))
                NeoForge.EVENT_BUS.post(new Received(packet));
        });
    }

    public static final class Received extends Event {
        public final ReflectShieldPacket packet;
        private Received(ReflectShieldPacket packet) { this.packet = packet; }
    }
}

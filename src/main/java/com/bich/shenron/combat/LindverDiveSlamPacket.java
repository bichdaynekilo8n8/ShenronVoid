package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.LindverEntity;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/** The native drive emits only accepted motion samples and a confirmed impact. */
@EventBusSubscriber(modid = ShenronMod.MODID)
public record LindverDiveSlamPacket(ResourceLocation dimension, UUID actor, int entityId, UUID cast, int step,
                                   Stage stage, long tick, Vec3 landing, double radius, Vec3 feet,
                                   Vec3 movement, float height) implements CustomPacketPayload {
    public enum Stage { LIFT, WARNING, DIVE, IMPACT, CANCEL }

    public static final double RANGE = 96;
    private static final Map<LindverEntity, LindverDiveSlamPacket> ACTIVE = new WeakHashMap<>();
    public static final Type<LindverDiveSlamPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "lindver_dive_slam_visual"));
    private static final StreamCodec<RegistryFriendlyByteBuf, LindverDiveSlamPacket> CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeResourceLocation(p.dimension); buf.writeUUID(p.actor); buf.writeVarInt(p.entityId);
                buf.writeUUID(p.cast); buf.writeVarInt(p.step); buf.writeEnum(p.stage); buf.writeVarLong(p.tick);
                buf.writeVec3(p.landing); buf.writeDouble(p.radius); buf.writeVec3(p.feet); buf.writeVec3(p.movement); buf.writeFloat(p.height);
            }, buf -> new LindverDiveSlamPacket(buf.readResourceLocation(), buf.readUUID(), buf.readVarInt(),
                    buf.readUUID(), buf.readVarInt(), buf.readEnum(Stage.class), buf.readVarLong(),
                    buf.readVec3(), buf.readDouble(), buf.readVec3(), buf.readVec3(), buf.readFloat()));

    static void begin(ServerLevel level, LindverEntity actor, Vec3 landing, double radius) {
        publish(level, actor, new LindverDiveSlamPacket(level.dimension().location(), actor.getUUID(), actor.getId(),
                UUID.randomUUID(), 0, Stage.LIFT, level.getGameTime(), landing, radius, actor.position(), Vec3.ZERO, actor.getBbHeight()));
    }

    static void advance(LindverEntity actor, Stage stage, Vec3 movement) {
        var old = ACTIVE.get(actor);
        if (old == null || !(actor.level() instanceof ServerLevel level)) return;
        publish(level, actor, new LindverDiveSlamPacket(old.dimension, old.actor, old.entityId, old.cast, old.step + 1, stage,
                level.getGameTime(), old.landing, old.radius, actor.position(), movement, old.height));
    }

    private static void publish(ServerLevel level, LindverEntity entity, LindverDiveSlamPacket cue) {
        if (cue.stage == Stage.CANCEL || cue.stage == Stage.IMPACT) ACTIVE.remove(entity);
        else ACTIVE.put(entity, cue);
        Vec3 at = cue.landing;
        PacketDistributor.sendToPlayersNear(level, null, at.x, at.y, at.z, RANGE, cue);
    }

    @SubscribeEvent public static void tracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer viewer && event.getTarget() instanceof LindverEntity actor) {
            var cue = ACTIVE.get(actor);
            if (cue != null && viewer.distanceToSqr(cue.landing) <= RANGE * RANGE) PacketDistributor.sendToPlayer(viewer, cue);
        }
    }

    @Override public Type<LindverDiveSlamPacket> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("lindver_dive_slam_visual_1").playToClient(TYPE, CODEC, (cue, context) -> {
            if (context.player().level().dimension().location().equals(cue.dimension)) NeoForge.EVENT_BUS.post(new Received(cue));
        });
    }

    public static final class Received extends Event {
        public final LindverDiveSlamPacket cue;
        private Received(LindverDiveSlamPacket cue) { this.cue = cue; }
    }
}

package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.registry.ModMobEffects;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/** The server's visible stack count. Zero releases the mark into its client fade. */
@EventBusSubscriber(modid = ShenronMod.MODID)
public record InjuryMarkPacket(ResourceLocation dimension, int entity, UUID victim, int stacks)
        implements CustomPacketPayload {
    private record Status(int stacks, int duration) {}
    private static final Map<LivingEntity, Status> TRACKED = new WeakHashMap<>();

    private static final Type<InjuryMarkPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "injury_mark"));
    private static final StreamCodec<RegistryFriendlyByteBuf, InjuryMarkPacket> CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeResourceLocation(p.dimension);
                buf.writeVarInt(p.entity);
                buf.writeUUID(p.victim);
                buf.writeByte(p.stacks);
            },
            buf -> new InjuryMarkPacket(buf.readResourceLocation(), buf.readVarInt(), buf.readUUID(), buf.readUnsignedByte()));

    @SubscribeEvent
    public static void added(MobEffectEvent.Added event) {
        if (event.getEntity().level() instanceof ServerLevel
                && event.getEffectInstance().getEffect().is(ModMobEffects.INJURY.getKey()))
            TRACKED.putIfAbsent(event.getEntity(), status(event.getOldEffectInstance()));
    }

    /** Read the merged effect after the tick, including canceled removal and hidden-stack promotion. */
    @SubscribeEvent
    public static void flush(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || TRACKED.isEmpty()) return;
        var iterator = TRACKED.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            var victim = entry.getKey();
            if (victim.level() != level) continue;
            var previous = entry.getValue();
            if (victim.isRemoved() || !victim.isAlive()) {
                iterator.remove();
                continue;
            }
            var actual = status(victim.getEffect(ModMobEffects.INJURY));
            if (actual.stacks != previous.stacks || actual.duration > previous.duration
                    || actual.duration < 0 && previous.duration >= 0)
                PacketDistributor.sendToPlayersTrackingEntityAndSelf(victim, snapshot(victim, actual));
            if (actual.stacks == 0) iterator.remove();
            else entry.setValue(actual);
        }
    }

    @SubscribeEvent
    public static void startTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getTarget() instanceof LivingEntity victim)
            sendActive(player, victim);
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) sendActive(player, player);
    }

    @SubscribeEvent
    public static void changeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) sendActive(player, player);
    }

    private static void sendActive(ServerPlayer player, LivingEntity victim) {
        var status = status(victim.getEffect(ModMobEffects.INJURY));
        if (status.stacks > 0) {
            TRACKED.putIfAbsent(victim, status);
            PacketDistributor.sendToPlayer(player, snapshot(victim, status));
        }
    }

    private static Status status(MobEffectInstance effect) {
        return effect == null ? new Status(0, 0) : new Status(
                Math.clamp(effect.getAmplifier() + 1L, 1, ShenronInjuryRules.MAX_STACKS), effect.getDuration());
    }

    private static InjuryMarkPacket snapshot(LivingEntity victim, Status status) {
        return new InjuryMarkPacket(victim.level().dimension().location(), victim.getId(), victim.getUUID(), status.stacks);
    }

    @Override public Type<InjuryMarkPacket> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("injury_mark_1").playToClient(TYPE, CODEC, (packet, context) -> {
            if (context.player().level().dimension().location().equals(packet.dimension))
                NeoForge.EVENT_BUS.post(new Received(packet));
        });
    }

    public static final class Received extends Event {
        public final InjuryMarkPacket packet;

        private Received(InjuryMarkPacket packet) {
            this.packet = packet;
        }
    }
}

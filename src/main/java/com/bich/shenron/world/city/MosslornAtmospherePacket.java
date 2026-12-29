package com.bich.shenron.world.city;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.world.UnknownRealm;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.util.Mth;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** Sends nearby architectural bounds on entry and region changes. */
@EventBusSubscriber(modid = ShenronMod.MODID)
public record MosslornAtmospherePacket(List<ShatteredCityLayout.Footprint> volumes) implements CustomPacketPayload {
    private static final int MAX_VOLUMES = 45;
    private static final Map<ServerPlayer, Long> REGIONS = new WeakHashMap<>();
    public static final Type<MosslornAtmospherePacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "mosslorn_atmosphere"));
    private static final StreamCodec<RegistryFriendlyByteBuf, MosslornAtmospherePacket> CODEC =
            StreamCodec.of((buf, packet) -> {
                buf.writeVarInt(packet.volumes.size());
                for (var bounds : packet.volumes) {
                    buf.writeInt(bounds.minX()).writeInt(bounds.minY()).writeInt(bounds.minZ());
                    buf.writeInt(bounds.maxX()).writeInt(bounds.maxY()).writeInt(bounds.maxZ());
                }
            }, buf -> {
                int count = buf.readVarInt();
                if (count < 0 || count > MAX_VOLUMES) throw new io.netty.handler.codec.DecoderException("Invalid Mosslorn fog volume count");
                var volumes = new ArrayList<ShatteredCityLayout.Footprint>(count);
                for (int i = 0; i < count; i++)
                    volumes.add(new ShatteredCityLayout.Footprint(buf.readInt(), buf.readInt(), buf.readInt(),
                            buf.readInt(), buf.readInt(), buf.readInt()));
                return new MosslornAtmospherePacket(volumes);
            });

    public MosslornAtmospherePacket {
        if (volumes.size() > MAX_VOLUMES) throw new IllegalArgumentException("Too many Mosslorn fog volumes");
        volumes = List.copyOf(volumes);
    }

    @Override
    public Type<MosslornAtmospherePacket> type() {
        return TYPE;
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("mosslorn_2").playToClient(TYPE, CODEC, (packet, context) ->
                context.enqueueWork(() -> {
                    var level = context.player().level();
                    if (level.isClientSide() && level.dimension().equals(UnknownRealm.KEY)) {
                        NeoForge.EVENT_BUS.post(new Received(level, packet));
                    }
                }));
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        refresh(event.getEntity(), true);
    }

    @SubscribeEvent
    public static void changeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        refresh(event.getEntity(), true);
    }

    @SubscribeEvent
    public static void tick(PlayerTickEvent.Post event) {
        if (event.getEntity().level().dimension().equals(UnknownRealm.KEY)) refresh(event.getEntity(), false);
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) REGIONS.remove(player);
    }

    private static void refresh(net.minecraft.world.entity.player.Player entity, boolean resend) {
        if (!(entity instanceof ServerPlayer player)) return;
        if (!player.level().dimension().equals(UnknownRealm.KEY)) {
            REGIONS.remove(player);
            return;
        }
        int rx = ShatteredCityLayout.regionAt(Mth.floor(player.getX()));
        int rz = ShatteredCityLayout.regionAt(Mth.floor(player.getZ()));
        long key = (long) rx << 32 | Integer.toUnsignedLong(rz);
        if (!resend && REGIONS.getOrDefault(player, Long.MIN_VALUE) == key) return;
        if (!NetworkRegistry.hasChannel(player.connection, TYPE.id())) return;
        REGIONS.put(player, key);
        var level = player.serverLevel();
        var volumes = new ArrayList<ShatteredCityLayout.Footprint>(MAX_VOLUMES);
        if (ShatteredCityGeneration.hasArchipelago(level)) {
            var visited = new HashSet<Long>();
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
                for (var island : ShatteredCityGeneration.region(level, rx + dx, rz + dz).chunkIslands())
                    if (visited.add(island.id())) volumes.add(island.bounds());
        }
        // Keep the same volume set while the player remains in this planning region.
        double x = (double) rx * ShatteredCityLayout.REGION, z = (double) rz * ShatteredCityLayout.REGION;
        volumes.sort(Comparator.comparingDouble(bounds -> bounds.distanceSquared(x, z)));
        PacketDistributor.sendToPlayer(player, new MosslornAtmospherePacket(volumes.subList(0, Math.min(volumes.size(), MAX_VOLUMES))));
    }

    public static final class Received extends Event {
        public final Level level;
        public final MosslornAtmospherePacket packet;

        private Received(Level level, MosslornAtmospherePacket packet) {
            this.level = level;
            this.packet = packet;
        }
    }
}

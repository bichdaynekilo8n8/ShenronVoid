package com.bich.shenron.temporal;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.UUID;

/** The cylinder is synchronized independently of the caster's entity tracking range. */
@EventBusSubscriber(modid="shenronvoid", bus=EventBusSubscriber.Bus.MOD)
public record TemporalDomainPacket(ResourceLocation dimension, UUID owner, BlockPos center,
                                   long castStart, long activeStart, boolean present) implements CustomPacketPayload {
    public static final Type<TemporalDomainPacket> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("shenronvoid","temporal_domain"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TemporalDomainPacket> STREAM_CODEC=StreamCodec.of(
            (b,p)->{b.writeResourceLocation(p.dimension);b.writeUUID(p.owner);b.writeBlockPos(p.center);
                b.writeLong(p.castStart);b.writeLong(p.activeStart);b.writeBoolean(p.present);},
            b->new TemporalDomainPacket(b.readResourceLocation(),b.readUUID(),b.readBlockPos(),b.readLong(),b.readLong(),b.readBoolean()));
    @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event){
        event.registrar("temporal_domain_1").playToClient(TYPE,STREAM_CODEC,(packet,context)->
                context.enqueueWork(()->{
                    var level=context.player().level();
                    if(level.isClientSide && level.dimension().location().equals(packet.dimension))
                        TemporalDomain.accept(level,packet);
                }));
    }
}

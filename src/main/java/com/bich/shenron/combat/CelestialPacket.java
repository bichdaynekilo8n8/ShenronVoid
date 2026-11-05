package com.bich.shenron.combat;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.UUID;
@EventBusSubscriber(modid="shenronvoid",bus=EventBusSubscriber.Bus.MOD)
public record CelestialPacket(ResourceLocation dimension,UUID owner,BlockPos center,long start,boolean present) implements CustomPacketPayload {
    public static final Type<CelestialPacket> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("shenronvoid","celestial_annihilation"));
    public static final StreamCodec<RegistryFriendlyByteBuf,CelestialPacket> STREAM_CODEC=StreamCodec.of(
            (b,p)->{b.writeResourceLocation(p.dimension);b.writeUUID(p.owner);b.writeBlockPos(p.center);b.writeLong(p.start);b.writeBoolean(p.present);},
            b->new CelestialPacket(b.readResourceLocation(),b.readUUID(),b.readBlockPos(),b.readLong(),b.readBoolean()));
    @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent e){e.registrar("celestial_1").playToClient(TYPE,STREAM_CODEC,(p,c)->c.enqueueWork(()->{
        var l=c.player().level();if(l.isClientSide&&l.dimension().location().equals(p.dimension))CelestialAnnihilation.accept(l,p);
    }));}
}

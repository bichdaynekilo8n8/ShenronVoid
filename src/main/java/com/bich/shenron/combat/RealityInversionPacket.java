package com.bich.shenron.combat;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.UUID;

@EventBusSubscriber(modid="shenronvoid",bus=EventBusSubscriber.Bus.MOD)
public record RealityInversionPacket(ResourceLocation dimension,UUID owner,int entityId,Vec3 center,long start,long end,boolean present) implements CustomPacketPayload {
    public static final Type<RealityInversionPacket> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("shenronvoid","reality_inversion"));
    public static final StreamCodec<RegistryFriendlyByteBuf,RealityInversionPacket> CODEC=StreamCodec.of(
        (b,p)->{b.writeResourceLocation(p.dimension);b.writeUUID(p.owner);b.writeInt(p.entityId);b.writeDouble(p.center.x);b.writeDouble(p.center.y);b.writeDouble(p.center.z);b.writeLong(p.start);b.writeLong(p.end);b.writeBoolean(p.present);},
        b->new RealityInversionPacket(b.readResourceLocation(),b.readUUID(),b.readInt(),new Vec3(b.readDouble(),b.readDouble(),b.readDouble()),b.readLong(),b.readLong(),b.readBoolean()));
    @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent e){
        e.registrar("reality_inversion_1").playToClient(TYPE,CODEC,(p,c)->c.enqueueWork(()->RealityInversion.accept(c.player().level(),p)));
    }
}

package com.bich.shenron.combat;

import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.*;

/** One presentation receipt at the existing t200 commit. Never invokes gameplay on a client. */
public record SilverAwakeningReceipt(ResourceLocation dimension,UUID owner,int entityId,long tick,Vec3 origin)
        implements CustomPacketPayload {
    public static final Type<SilverAwakeningReceipt> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("shenronvoid","silver_awaken_release"));
    public static final StreamCodec<RegistryFriendlyByteBuf,SilverAwakeningReceipt> CODEC=StreamCodec.of(
            (b,p)->{b.writeResourceLocation(p.dimension);b.writeUUID(p.owner);b.writeVarInt(p.entityId);b.writeLong(p.tick);
                b.writeDouble(p.origin.x);b.writeDouble(p.origin.y);b.writeDouble(p.origin.z);},
            b->new SilverAwakeningReceipt(b.readResourceLocation(),b.readUUID(),b.readVarInt(),b.readLong(),new Vec3(b.readDouble(),b.readDouble(),b.readDouble())));
    private static final Map<Level,Map<UUID,SilverAwakeningReceipt>> TAILS=new WeakHashMap<>();
    @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    public static void register(RegisterPayloadHandlersEvent event){
        event.registrar("silver_awaken_1").playToClient(TYPE,CODEC,(p,c)->c.enqueueWork(()->accept(c.player().level(),p)));
    }
    public static void send(ShenronBossEntity boss){
        if(boss.level().isClientSide)return;
        PacketDistributor.sendToPlayersTrackingEntity(boss,new SilverAwakeningReceipt(boss.level().dimension().location(),
                boss.getUUID(),boss.getId(),boss.level().getGameTime(),boss.position().add(0,1,0)));
    }
    public static void accept(Level level,SilverAwakeningReceipt p){
        if(!level.isClientSide||!level.dimension().location().equals(p.dimension)||level.getGameTime()-p.tick>=8
                ||!Double.isFinite(p.origin.lengthSqr()))return;
        var map=TAILS.computeIfAbsent(level,k->new LinkedHashMap<>());
        var old=map.get(p.owner);if(old!=null&&old.tick>=p.tick)return;
        if(map.size()>=64)map.remove(map.keySet().iterator().next());map.put(p.owner,p);
    }
    public static Collection<SilverAwakeningReceipt> tails(Level level){
        var map=TAILS.get(level);if(map==null)return List.of();
        map.values().removeIf(p->level.getGameTime()-p.tick>=8 || level.getEntity(p.entityId)==null
                || !level.getEntity(p.entityId).getUUID().equals(p.owner));return map.values();
    }
    public static void clear(){TAILS.clear();}
}

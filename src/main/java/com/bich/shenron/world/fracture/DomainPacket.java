package com.bich.shenron.world.fracture;

import com.bich.shenron.ShenronMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import java.util.*;
import com.bich.shenron.world.fracture.DomainTimeline.State;

/** One transition snapshot per recipient. Tombstones reject delayed pre-cleanup packets. */
record DomainPacket(SovereignDomain field, long revision, DomainSignal signal, int samples, long serverTick, int progress,
                    int formationBeat, List<net.minecraft.world.phys.Vec3> towers) implements CustomPacketPayload {
    DomainPacket(SovereignDomain field,long revision,DomainSignal signal,int samples) {
        this(field,revision,signal,samples,field.since(),0,-1,List.of());
    }
    DomainPacket(SovereignDomain field,long revision,DomainSignal signal,int samples,long serverTick,int progress) {
        this(field,revision,signal,samples,serverTick,progress,-1,List.of());
    }
    private static final Type<DomainPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "sovereign_domain"));
    private record Received(DomainPacket packet, long tick, double previous) {
        double interpolated(double now) {
            double dt=Math.clamp(now-tick,0,5);
            int end=packet.progress;
            if(end>=packet.field.expansionTicks()-18) return Math.min(packet.field.expansionTicks(),end+dt);
            return previous+(end-previous)*(dt/5);
        }
    }
    private static final Map<Level, Map<UUID, Received>> CLIENT = new WeakHashMap<>();
    static final StreamCodec<RegistryFriendlyByteBuf, DomainPacket> STREAM = StreamCodec.of(
            (buf, packet) -> {
                var d = packet.field;
                buf.writeUUID(d.id());
                buf.writeUUID(d.owner());
                buf.writeEnum(d.energy());
                buf.writeVec3(d.center());
                buf.writeVarInt(d.radius());
                buf.writeVarInt(d.height());
                buf.writeEnum(d.state());
                buf.writeLong(d.opened());
                buf.writeLong(d.since());
                buf.writeByte(d.phase());
                buf.writeVarInt(d.expansionTicks());
                buf.writeVarInt(d.collapseTicks());
                buf.writeVarLong(packet.revision);
                buf.writeByte(packet.samples);
                buf.writeLong(packet.serverTick);
                buf.writeVarInt(packet.progress);
                buf.writeVarInt(packet.formationBeat);
                buf.writeByte(packet.towers.size());
                packet.towers.forEach(buf::writeVec3);
                var warning = packet.signal;
                buf.writeBoolean(warning != null);
                if (warning != null) {
                    buf.writeEnum(warning.kind());
                    buf.writeVec3(warning.origin());
                    buf.writeVarLong(warning.start());
                    buf.writeByte(warning.phase());
                    buf.writeBoolean(warning.crystal());
                    buf.writeBoolean(warning.resolved());
                }
            }, buf -> {
                var view = new SovereignDomain(buf.readUUID(), buf.readUUID(), buf.readEnum(RelicEnergy.class),
                    buf.readVec3(), Math.clamp(buf.readVarInt(), 40, 512), Math.clamp(buf.readVarInt(), 0, 144),
                    buf.readEnum(State.class), buf.readLong(), buf.readLong(), Math.clamp(buf.readUnsignedByte(), 1, 3),
                    Math.clamp(buf.readVarInt(), 100, 1200), Math.clamp(buf.readVarInt(), 60, 600));
                long revision = buf.readVarLong();
                int samples = Math.clamp(buf.readUnsignedByte(), 8, 32);
                long serverTick=buf.readLong();
                int progress=Math.clamp(buf.readVarInt(),0,view.expansionTicks());
                int formationBeat = Math.clamp(buf.readVarInt(), -1, 360);
                int towerCount = buf.readUnsignedByte();
                if (towerCount > 20) throw new IllegalArgumentException("Invalid Eternity tower count");
                var towers = new ArrayList<net.minecraft.world.phys.Vec3>(towerCount);
                for (int i = 0; i < towerCount; i++) towers.add(buf.readVec3());
                var signal = buf.readBoolean() ? new DomainSignal(buf.readEnum(DomainSignal.Kind.class), buf.readVec3(),
                        buf.readVarLong(), Math.clamp(buf.readUnsignedByte(), 1, 3), buf.readBoolean(), buf.readBoolean()) : null;
                return new DomainPacket(view, revision, signal, samples, serverTick, progress, formationBeat, List.copyOf(towers));
            });

    @Override public Type<DomainPacket> type() { return TYPE; }
    static void register(PayloadRegistrar registrar) {
        registrar.playToClient(TYPE, STREAM, (p, context) -> context.enqueueWork(() -> {
            Level level = context.player().level();
            var d = p.field;
            if (!level.isClientSide || level.dimension() != d.energy().arena()) return;
            var fields = CLIENT.computeIfAbsent(level, ignored -> new HashMap<>());
            var old = fields.get(d.id());
            if (old != null && (old.packet.revision > p.revision || old.packet.revision == p.revision && old.packet.serverTick >= p.serverTick)) return;
            long now=level.getGameTime();
            double previous=old==null ? p.progress : Math.min(p.progress,old.interpolated(now));
            fields.put(d.id(), new Received(p,now,previous));
        }));
    }

    static void forget(Level level) { CLIENT.remove(level); }
    static SovereignDomain client(Level level, double x, double z) {
        var fields = CLIENT.get(level);
        if (fields == null) return null;
        SovereignDomain selected = null;
        var it = fields.values().iterator();
        while (it.hasNext()) {
            var receipt = it.next();
            var d = receipt.packet.field;
            if (level.getGameTime() - receipt.tick > (d.energy().closed() && d.state()==State.FORMING ? 40 : 300)) { it.remove(); continue; }
            if (!d.state().visible() || !d.contains(x, z) || d.finished(level.getGameTime())) continue;
            if (selected == null || d.opened() > selected.opened()) selected = d;
        }
        return selected;
    }

    static double progress(Level level,UUID id,double partial) {
        var fields=CLIENT.get(level);
        var receipt=fields==null?null:fields.get(id);
        return receipt==null ? 0 : receipt.interpolated(level.getGameTime()+partial);
    }

    static DomainPacket received(Level level, UUID id) {
        var fields = CLIENT.get(level);
        var receipt = fields == null ? null : fields.get(id);
        return receipt == null ? null : receipt.packet;
    }

    static double formationAge(Level level, UUID id, double partial) {
        var fields = CLIENT.get(level);
        var receipt = fields == null ? null : fields.get(id);
        if (receipt == null || receipt.packet.formationBeat < 0) return -1;
        var d = receipt.packet.field;
        int cap = receipt.packet.progress < 100 ? 319 : 360;
        double ahead = Math.min(10, Math.max(0, level.getGameTime() - receipt.tick + partial));
        return Math.min(d.at(cap), d.at(receipt.packet.formationBeat) + ahead);
    }

    static void send(ServerPlayer player, DomainInstance d) {
        if (player.level().dimension() != d.energy.arena() || d.state == State.PREPARING
                || d.layout != null && !d.members.containsKey(player.getUUID())
                || player.connection == null || player.connection.getConnection().channel() == null
                || !NetworkRegistry.hasChannel(player.connection, TYPE.id())) return;
        var layout = d.energy == RelicEnergy.ETERNITY
                ? com.bich.shenron.reborn.world.EternityArena.layout(player.serverLevel()) : null;
        var towers = new ArrayList<net.minecraft.world.phys.Vec3>(20);
        if (layout != null && layout.encounter().equals(d.id) && d.state == State.FORMING) {
            for (var old : net.minecraft.world.level.levelgen.feature.SpikeFeature.getSpikesForLevel(player.serverLevel()))
                towers.add(new net.minecraft.world.phys.Vec3(old.getCenterX() + .5, old.getHeight() + 1, old.getCenterZ() + .5));
            for (var tower : layout.towers()) towers.add(net.minecraft.world.phys.Vec3.atBottomCenterOf(tower.crystal()));
        }
        PacketDistributor.sendToPlayer(player, new DomainPacket(d.view(), d.revision, d.fighting() ? d.rules.signal : null,
                DomainConfig.particles.get(),player.level().getGameTime(),d.progress,
                d.energy == RelicEnergy.ETERNITY && d.state == State.FORMING ? d.lastBeat : -1, towers));
    }
    static void broadcast(ServerLevel level, DomainInstance d) {
        if (d.layout == null) {
            for (var player : level.players()) if (!d.state.visible() || d.view().contains(player.getX(), player.getZ())) send(player, d);
        } else {
            for (var id : d.members.keySet()) if (level.getEntity(id) instanceof ServerPlayer player) send(player, d);
        }
    }
}

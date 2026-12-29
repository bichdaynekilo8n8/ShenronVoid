package com.bich.shenron.world.fracture;

import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;

final class GuardianScenes {
    static final int CONVERGENCE_TICKS = 140;
    private static final double RANGE_SQR = 150 * 150;

    private GuardianScenes() { }

    record Scene(ResourceKey<Level> realm, UUID recipient, Vec3 origin, Vec3 destination, long started,
                 FracturePacket.Source source) {
        Scene(ResourceKey<Level> realm, UUID recipient, Vec3 origin, Vec3 destination, long started) {
            this(realm, recipient, origin, destination, started, null);
        }

        Scene relocate(ResourceKey<Level> world, Vec3 hand) {
            boolean sameRealm = realm.equals(world);
            return new Scene(world, recipient, sameRealm ? origin : hand, hand, started, sameRealm ? source : null);
        }

        boolean absorbed(long now) {
            return now - started >= RelicEnergy.ABSORPTION_TICKS;
        }

        CompoundTag save() {
            var tag = new CompoundTag();
            tag.putString("Realm", realm.location().toString());
            tag.putUUID("Recipient", recipient);
            tag.putLong("Started", started);
            writePoint(tag, "Origin", origin);
            writePoint(tag, "Destination", destination);
            if (source != null) {
                tag.putUUID("SourceUUID", source.uuid());
                tag.putInt("SourceId", source.id());
            }
            return tag;
        }

        static Scene load(CompoundTag tag) {
            var realm = ResourceLocation.tryParse(tag.getString("Realm"));
            return realm == null || !tag.hasUUID("Recipient") ? null
                    : new Scene(ResourceKey.create(Registries.DIMENSION, realm), tag.getUUID("Recipient"),
                    readPoint(tag, "Origin"), readPoint(tag, "Destination"), tag.getLong("Started"),
                    tag.hasUUID("SourceUUID") ? new FracturePacket.Source(tag.getInt("SourceId"), tag.getUUID("SourceUUID")) : null);
        }
    }

    static void writePoint(CompoundTag tag, String name, Vec3 point) {
        var nbt = new CompoundTag();
        nbt.putDouble("X", point.x);
        nbt.putDouble("Y", point.y);
        nbt.putDouble("Z", point.z);
        tag.put(name, nbt);
    }

    static Vec3 readPoint(CompoundTag tag, String name) {
        var nbt = tag.getCompound(name);
        return new Vec3(nbt.getDouble("X"), nbt.getDouble("Y"), nbt.getDouble("Z"));
    }

    static void absorb(ServerLevel level, FractureData data, RelicEnergy energy, Vec3 origin, ServerPlayer holder) {
        absorb(level,data,energy,origin,holder,null);
    }

    static void absorb(ServerLevel level, FractureData data, RelicEnergy energy, Vec3 origin, ServerPlayer holder, net.minecraft.world.entity.LivingEntity boss) {
        if (energy.present(data.energyMask) || data.essences.containsKey(energy)) return;
        long now = level.getGameTime();
        var source = boss == null ? null : new FracturePacket.Source(boss.getId(), boss.getUUID());
        var scene = new Scene(level.dimension(), holder.getUUID(), origin, hand(holder), now, source);
        data.essences.put(energy, scene);
        data.checkpoint(level.getServer());
        for (var player : level.players()) send(player, data, FracturePacket.Kind.ABSORPTION, energy, scene, now);
    }

    static void settle(MinecraftServer server, FractureData data, long now) {
        boolean changed = false;
        ServerPlayer recipient = null;
        var pending = data.essences.entrySet().iterator();
        while (pending.hasNext()) {
            var entry = pending.next();
            var energy = entry.getKey();
            var scene = entry.getValue();
            if (!scene.absorbed(now)) continue;
            pending.remove();
            changed = true;
            if (energy.present(data.energyMask)) continue;
            data.energyMask = energy.addTo(data.energyMask);
            FractureAdvancement.forEnergy(energy).grant(server, data, scene.recipient);
            recipient = server.getPlayerList().getPlayer(scene.recipient);
            if (recipient != null) recipient.sendSystemMessage(Component.translatable("message.shenronvoid.fracture.absorbed", energy.displayName()));
            if (RelicEnergy.awakened(data.energyMask) && data.convergence == null && !data.opened) {
                var carrier = data.holder == null ? null : server.getPlayerList().getPlayer(data.holder);
                if (carrier == null || !carrier.isAlive() || RealityFracture.carriedRelic(data, carrier).isEmpty()) carrier = null;
                var at = carrier == null ? scene.destination : hand(carrier);
                data.convergence = new Scene(carrier == null ? scene.realm : carrier.level().dimension(),
                        scene.recipient, at, at, now);
            }
        }

        var convergence = data.convergence;
        if (convergence != null && now - convergence.started >= CONVERGENCE_TICKS) {
            changed = true;
            data.convergence = null;
            FractureAdvancement.SOVEREIGN.grant(server, data, convergence.recipient);
            var victor = server.getPlayerList().getPlayer(convergence.recipient);
            if (victor != null) {
                var title = Component.translatable("cinematic.shenronvoid.fracture.sovereign");
                if (victor.connection != null && victor.connection.getConnection().channel() != null)
                    victor.connection.send(new ClientboundSetTitleTextPacket(title));
                victor.sendSystemMessage(Component.translatable("message.shenronvoid.guardian.convergence_complete"));
            }
        }
        if (!changed) return;
        data.checkpoint(server);
        var holder = data.holder == null ? null : server.getPlayerList().getPlayer(data.holder);
        if (holder != null) {
            var relic = RealityFracture.carriedRelic(data, holder);
            if (!relic.isEmpty() && relic.getOrDefault(RelicComponents.ENERGY.get(), 0) != data.energyMask) {
                relic.set(RelicComponents.ENERGY.get(), data.energyMask);
                holder.getInventory().setChanged();
                holder.containerMenu.broadcastChanges();
            }
        }
        FracturePacket.broadcast(server, data);
    }

    static void sync(ServerPlayer player, FractureData data, long now) {
        data.essences.forEach((energy, scene) -> send(player, data, FracturePacket.Kind.ABSORPTION, energy, scene, now));
        if (data.convergence != null) send(player, data, FracturePacket.Kind.FINAL_CONVERGENCE, null, data.convergence, now);
    }

    static void returned(ServerPlayer player, FractureData data) {
        if (data.essences.isEmpty() && data.convergence == null || !player.getUUID().equals(data.holder)
                || !player.isAlive() || RealityFracture.carriedRelic(data, player).isEmpty()) return;
        var point = hand(player);
        data.essences.replaceAll((energy, scene) -> relocate(player, data, scene, point, energy));
        if (data.convergence != null) data.convergence = relocate(player, data, data.convergence, point, null);
        data.setDirty();
        // The holder receives the full snapshot via RealityFracture.sync. Observers need the new entity ID.
        var level = player.serverLevel();
        for (var observer : level.players()) if (observer != player) sync(observer, data, level.getGameTime());
    }

    private static Scene relocate(ServerPlayer player, FractureData data, Scene scene, Vec3 hand, RelicEnergy energy) {
        if (scene.realm != player.level().dimension()) {
            var previous = player.server.getLevel(scene.realm);
            var kind = energy == null ? FracturePacket.Kind.FINAL_CONVERGENCE : FracturePacket.Kind.ABSORPTION;
            // A correction at the end of the existing timeline retires it on the old clients.
            if (previous != null) for (var observer : previous.players()) {
                if (observer.distanceToSqr(scene.origin) <= RANGE_SQR || observer.distanceToSqr(scene.destination) <= RANGE_SQR)
                    FracturePacket.send(observer, data, new FracturePacket.Effect(kind, scene.origin, 0,
                            scene.destination, energy, 0, scene.started, kind.duration(), data.energyMask));
            }
        }
        return scene.relocate(player.level().dimension(), hand);
    }

    static void retarget(ServerLevel level, FractureData data) {
        if (data.essences.isEmpty() && data.convergence == null) return;
        for (var observer : level.players()) sync(observer, data, level.getGameTime());
    }

    private static void send(ServerPlayer player, FractureData data, FracturePacket.Kind kind, RelicEnergy energy, Scene scene, long now) {
        long age = now - scene.started;
        if (player.level().dimension() != scene.realm || age < 0 || age >= kind.duration()) return;
        UUID actor = data.holder;
        var holder = actor == null ? null : player.server.getPlayerList().getPlayer(actor);
        if (holder != null && (holder.level() != player.level() || !holder.isAlive()
                || RealityFracture.carriedRelic(data, holder).isEmpty())) holder = null;
        var destination = holder == null ? scene.destination : hand(holder);
        if (player.distanceToSqr(scene.origin) > RANGE_SQR && player.distanceToSqr(destination) > RANGE_SQR) return;
        var source = kind == FracturePacket.Kind.ABSORPTION ? scene.source : null;
        if (source != null) {
            // Runtime entity IDs can be reassigned after a restart. Only the UUID identifies this boss.
            var actorEntity = player.serverLevel().getEntity(source.uuid());
            if (actorEntity != null && actorEntity.getId() != source.id())
                source = new FracturePacket.Source(actorEntity.getId(), source.uuid());
        }
        FracturePacket.send(player, data, new FracturePacket.Effect(kind, scene.origin,
                holder == null ? 0 : holder.getId(), destination, energy, 1, scene.started, (int) age, data.energyMask,
                null, null, source));
    }

    static Vec3 hand(ServerPlayer player) {
        boolean main = RealityFracture.isRelic(player.getMainHandItem());
        boolean offhand = !main && RealityFracture.isRelic(player.getOffhandItem());
        double yaw = Math.toRadians(player.getYRot());
        if (!main && !offhand) return player.getEyePosition().add(-Math.sin(yaw)*.29,-.37,Math.cos(yaw)*.29);
        double side = (player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT ^ offhand) ? .40 : -.40;
        return player.position().add(Math.cos(yaw) * -side - Math.sin(yaw) * .34, .95,
                Math.sin(yaw) * -side + Math.cos(yaw) * .34);
    }
}

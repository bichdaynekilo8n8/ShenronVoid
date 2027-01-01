package com.bich.shenron.world.fracture;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** Client projection without membership, return addresses or combat state. */
public record SovereignDomain(UUID id, UUID owner, RelicEnergy energy, Vec3 center, int radius, int height,
                              DomainTimeline.State state, long opened, long since, int phase,
                              int expansionTicks, int collapseTicks) {
    public int canonicalTicks() {
        return switch (energy) { case ABYSSAL -> 240; case DESTRUCTION -> 280; case ETERNITY -> 360; };
    }
    public int at(int canonical) { return (int)Math.round((double)canonical * expansionTicks / canonicalTicks()); }
    public int releaseTick() {
        return at(switch (energy) { case ABYSSAL -> 84; case DESTRUCTION -> 98; case ETERNITY -> 80; });
    }

    public double age(Entity viewer,double partial) {
        long now=viewer.level().getGameTime();
        if(!energy.closed()) {
            double age = state == DomainTimeline.State.FORMING && viewer.level().isClientSide
                    ? DomainPacket.formationAge(viewer.level(), id, partial) : -1;
            return age >= 0 ? age : now-opened+partial;
        }
        var packet=DomainPacket.received(viewer.level(),id);
        if(state==DomainTimeline.State.FORMING && packet!=null)
            return DomainPacket.progress(viewer.level(),id,partial);
        return expansionTicks+Math.max(0,now-since+partial)+(state==DomainTimeline.State.ACTIVE?50:0);
    }

    public String key() { return energy.key(); }
    public boolean live() { return state == DomainTimeline.State.FORMING || state == DomainTimeline.State.REVEALING || state == DomainTimeline.State.ACTIVE; }
    boolean finished(long now) { return state == DomainTimeline.State.COLLAPSING && now - since >= collapseTicks; }

    public boolean contains(double x, double z) {
        double dx = x - center.x, dz = z - center.z;
        return dx * dx + dz * dz <= (double)radius * radius;
    }

    boolean owns(Entity actor) {
        return actor != null && owner.equals(actor.getUUID()) && switch (energy) {
            case ABYSSAL -> actor instanceof Warden;
            case DESTRUCTION -> actor instanceof WitherBoss;
            case ETERNITY -> actor instanceof EnderDragon;
        };
    }

    /** Read the active arena without changing the domain lifecycle. */
    public static SovereignDomain eternity(EnderDragon dragon) {
        if (!(dragon.level() instanceof net.minecraft.server.level.ServerLevel level)) return null;
        var field = FractureData.get(level.getServer()).domains.get(dragon.getUUID());
        return field != null && field.energy == RelicEnergy.ETERNITY && field.fighting()
                && field.view().owns(dragon) && level.dimension() == field.energy.arena() ? field.view() : null;
    }

    public static SovereignDomain clientAt(Entity viewer) {
        return viewer == null || !viewer.level().isClientSide ? null
                : DomainPacket.client(viewer.level(), viewer.getX(), viewer.getZ());
    }

    public DomainSignal signal(Entity viewer) {
        var packet = DomainPacket.received(viewer.level(), id);
        return packet == null ? null : packet.signal();
    }
    public int samples(Entity viewer) {
        var packet = DomainPacket.received(viewer.level(), id);
        return packet == null ? 8 : packet.samples();
    }
    public java.util.List<Vec3> towers(Entity viewer) {
        var packet = DomainPacket.received(viewer.level(), id);
        return packet == null ? java.util.List.of() : packet.towers();
    }

    public int construction(Entity viewer) {
        var packet = DomainPacket.received(viewer.level(), id);
        return packet == null ? 0 : packet.progress();
    }
}

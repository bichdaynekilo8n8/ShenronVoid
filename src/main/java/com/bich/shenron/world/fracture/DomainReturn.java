package com.bich.shenron.world.fracture;

import com.bich.shenron.world.UnknownRealm;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import java.util.Map;
import java.util.UUID;

record DomainReturn(ResourceKey<Level> realm, Vec3 point, float yaw, float pitch) {
    static DomainReturn of(ServerPlayer p) {
        return new DomainReturn(p.level().dimension(), p.position(), p.getYRot(), p.getXRot());
    }
    static DomainReturn spawn(MinecraftServer server) {
        return new DomainReturn(Level.OVERWORLD, Vec3.atBottomCenterOf(server.overworld().getSharedSpawnPos()), 0, 0);
    }
    static ListTag save(Map<UUID, DomainReturn> points) {
        var list = new ListTag();
        points.forEach((id, value) -> {
            var tag = new CompoundTag();
            tag.putUUID("Player", id);
            tag.putString("Realm", value.realm.location().toString());
            GuardianScenes.writePoint(tag, "Position", value.point);
            tag.putFloat("Yaw", value.yaw);
            tag.putFloat("Pitch", value.pitch);
            list.add(tag);
        });
        return list;
    }
    static void load(CompoundTag root, String key, Map<UUID, DomainReturn> points) {
        var list = root.getList(key, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            var t = list.getCompound(i);
            var id = ResourceLocation.tryParse(t.getString("Realm"));
            var pos = GuardianScenes.readPoint(t, "Position");
            if (id == null || !t.hasUUID("Player") || !Double.isFinite(pos.lengthSqr()) || Math.abs(pos.x) > 30000000 || Math.abs(pos.z) > 30000000
                    || !Float.isFinite(t.getFloat("Yaw")) || !Float.isFinite(t.getFloat("Pitch"))) continue;
            var realm = ResourceKey.create(Registries.DIMENSION, id);
            if (!RelicEnergy.isolated(realm)) points.put(t.getUUID("Player"),
                    new DomainReturn(realm, pos, t.getFloat("Yaw"), t.getFloat("Pitch")));
        }
    }
    DomainReturn safe(MinecraftServer server) {
        var level = server.getLevel(realm);
        if (level != null && level.getWorldBorder().isWithinBounds(BlockPos.containing(point))) {
            if (UnknownRealm.safe(level, point)) return this;
            var nearby = nearby(level, point);
            if (nearby != null) return new DomainReturn(realm, nearby, yaw, pitch);
        }
        var spawn = spawn(server);
        Vec3 nearby = nearby(server.overworld(), spawn.point);
        return nearby == null ? spawn : new DomainReturn(Level.OVERWORLD, nearby, yaw, pitch);
    }
    static Vec3 local(ServerLevel level,Vec3 point) {
        if(UnknownRealm.safe(level,point)) return point;
        var near=nearby(level,point);
        if(near!=null) return near;
        // Vertical caves and Nether ledges can be more than six blocks below the original flight path.
        for(int y=Math.min(level.getMaxBuildHeight()-3,(int)Math.floor(point.y)-7);y>level.getMinBuildHeight();y--) {
            for(int x=-2;x<=2;x++) for(int z=-2;z<=2;z++) {
                var at=Vec3.atBottomCenterOf(new BlockPos((int)Math.floor(point.x)+x,y,(int)Math.floor(point.z)+z));
                if(UnknownRealm.safe(level,at)) return at;
            }
        }
        return null;
    }
    private static Vec3 nearby(ServerLevel level, Vec3 at) {
        BlockPos origin = BlockPos.containing(at);
        for (int r = 0; r <= 8; r++) {
            for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                var base = origin.offset(dx, 0, dz);
                if (!level.getWorldBorder().isWithinBounds(base)) continue;
                for (int k = 0; k <= 12; k++) {
                    Vec3 point = Vec3.atBottomCenterOf(base.above((k + 1) / 2 * ((k & 1) == 1 ? 1 : -1)));
                    if (UnknownRealm.safe(level, point)) return point;
                }
                if (level.dimension() == Level.OVERWORLD) {
                    Vec3 top = Vec3.atBottomCenterOf(level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, base));
                    if (UnknownRealm.safe(level, top)) return top;
                }
            }
        }
        return null;
    }

    static Vec3 bossPoint(ServerLevel home, net.minecraft.world.entity.LivingEntity boss, Vec3 center) {
        // A boss may be taller than a player. Do not choose a two-block-high recovery space.
        for (int r = 0; r <= 5; r++) for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
            for (int i = 0; i < 13; i++) {
                var at = center.add(dx, (i + 1) / 2 * ((i & 1) == 1 ? 1 : -1), dz);
                var body = boss.getBoundingBox().move(at.subtract(boss.position()));
                if (body.minY < home.getMinBuildHeight() || body.maxY > home.getMaxBuildHeight()
                        || !home.getWorldBorder().isWithinBounds(body) || !home.noCollision(body) || home.containsAnyLiquid(body)) continue;
                if (boss instanceof net.minecraft.world.entity.boss.wither.WitherBoss || UnknownRealm.safe(home, at)) return at;
            }
        }
        return null;
    }
}

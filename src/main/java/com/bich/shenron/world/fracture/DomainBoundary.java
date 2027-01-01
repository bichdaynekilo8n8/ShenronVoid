package com.bich.shenron.world.fracture;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.ShenronMod;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.*;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.*;
import net.neoforged.neoforge.event.level.*;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.phys.AABB;
import static com.bich.shenron.world.fracture.DomainTimeline.State;
import java.util.UUID;
import java.util.function.Supplier;

@EventBusSubscriber(modid = ShenronMod.MODID)
public final class DomainBoundary {
    private static final ThreadLocal<UUID> PASS = new ThreadLocal<>();
    private DomainBoundary() {}
    static boolean internal(Entity e) { return e.getUUID().equals(PASS.get()); }
    private static <T> T bypass(Entity e, Supplier<T> action) {
        UUID before = PASS.get();
        PASS.set(e.getUUID());
        try { return action.get(); }
        finally { if (before == null) PASS.remove(); else PASS.set(before); }
    }

    static void discardDuplicate(Entity e) {
        bypass(e, () -> { e.discard(); return true; });
    }
    static Entity transfer(Entity e, ServerLevel to, Vec3 at) {
        return bypass(e, () -> e.changeDimension(new DimensionTransition(to, at, Vec3.ZERO,
                e.getYRot(), e.getXRot(), DimensionTransition.DO_NOTHING)));
    }
    static boolean move(ServerPlayer p, ServerLevel to, Vec3 at, float yaw, float pitch) {
        if (to == null || !p.isAlive()) return false;
        return bypass(p, () -> {
            p.stopRiding();
            p.ejectPassengers();
            if (p.isFallFlying()) p.stopFallFlying();
            p.teleportTo(to, at.x, at.y, at.z, Set.of(), yaw, pitch);
            p.setDeltaMovement(Vec3.ZERO);
            p.fallDistance = 0;
            return p.serverLevel() == to && p.distanceToSqr(at) < .05;
        });
    }

    // There is at most one live guardian of either kind in its home world.
    private static final ConcurrentHashMap<ServerLevel,DomainInstance> fields=new ConcurrentHashMap<>();
    static void register(ServerLevel level,DomainInstance d) {
        if(fields.get(level)==d) return;
        fields.put(level,d);
        // Close open containers before taking their before-image, including the other half of a double chest.
        var nearby=d.journal.bounds.inflate(8);
        for(var p:level.players()) if(p.containerMenu!=p.inventoryMenu && nearby.intersects(p.getBoundingBox()))
            p.closeContainer();
    }
    static void release(ServerLevel level,DomainInstance d) { fields.remove(level,d); }
    static DomainInstance at(ServerLevel level, BlockPos pos) {
        var d=fields.get(level);
        if(d!=null && d.layout.contains(pos.getX(),pos.getY(),pos.getZ())) return d;
        if(!RelicEnergy.isolated(level.dimension())) return null;
        return FractureData.get(level.getServer()).at(level,pos);
    }
    static boolean member(DomainInstance d,Entity e) {
        return d.owner().equals(e.getUUID()) || d.members.containsKey(e.getUUID())
                || e.getPersistentData().hasUUID(GuardianCombat.OWNER)
                && d.owner().equals(e.getPersistentData().getUUID(GuardianCombat.OWNER));
    }
    static DomainInstance forEntity(Entity e) {
        if(!(e.level() instanceof ServerLevel level)) return null;
        var d=fields.get(level);
        if(d==null) return at(level,e.blockPosition());
        if(e instanceof ServerPlayer) return d.members.containsKey(e.getUUID())?d:null;
        if(member(d,e)) return d;
        if(e instanceof Projectile shot && shot.getOwner()!=null && member(d,shot.getOwner())) return d;
        return null;
    }
    public static boolean overlaps(ServerLevel level,int x,int y,int z) {
        var d=fields.get(level);
        return d!=null && d.journal.bounds.intersects(x,y,z,x+16,y+16,z+16);
    }
    public static boolean protectedCell(ServerLevel level,BlockPos pos) {
        return at(level,pos)!=null;
    }
    public static boolean paused(ServerLevel level,BlockPos p) {
        var d=fields.get(level);
        return d!=null && !d.fighting() && d.layout.contains(p.getX(),p.getY(),p.getZ());
    }
    public static boolean freezeTicker(ServerLevel level,BlockPos p) {
        if(!fields.containsKey(level)) return false;
        if(paused(level,p)) return true;
        return level.getBlockState(p).is(Blocks.HOPPER) && touches(level,p);
    }
    private static boolean touches(ServerLevel level,BlockPos pos) {
        for(var dir:net.minecraft.core.Direction.values()) if(at(level,pos.relative(dir))!=null) return true;
        return at(level,pos)!=null;
    }
    public static boolean stunned(ServerPlayer p) {
        var d=fields.get(p.serverLevel());
        return d!=null && d.stunned() && d.members.containsKey(p.getUUID());
    }
    static void cinematic(FractureData data,ServerPlayer p) {
        var d=data.parties.get(p.getUUID());
        double slow=0;
        var local=fields.get(p.serverLevel());
        if(local!=null && local.sealed() && p.isAlive() && !p.isSpectator() && d!=local
                && at(p.serverLevel(),p.blockPosition())==local && !outside(p.serverLevel(),local,p)) local.failed=true;
        if(d!=null && d.inPlace() && d.state==State.FORMING && p.isAlive() && !p.isSpectator()) {
            slow=FractureTimeline.smooth(d.progress/(double)d.duration,.1,.35)*.7;
            if(d.stunned()) {
                p.stopUsingItem();
                if(p.isFallFlying()) p.stopFallFlying();
                p.setDeltaMovement(Vec3.ZERO);
                p.fallDistance=0;
            }
        }
        DomainCombat.cinematic(p,slow);
    }
    @SubscribeEvent public static void interact(PlayerInteractEvent.RightClickBlock event) {
        if(event.getEntity() instanceof ServerPlayer p && (stunned(p) || paused(p.serverLevel(),event.getPos())))
            event.setCanceled(true);
    }
    @SubscribeEvent public static void item(PlayerInteractEvent.RightClickItem event) {
        if(event.getEntity() instanceof ServerPlayer p && stunned(p)) event.setCanceled(true);
    }
    @SubscribeEvent public static void target(PlayerInteractEvent.EntityInteract event) {
        if(event.getEntity() instanceof ServerPlayer p && (stunned(p) ||
                at(p.serverLevel(),event.getTarget().blockPosition())!=null && forEntity(event.getTarget())==null))
            event.setCanceled(true);
    }
    @SubscribeEvent public static void precise(PlayerInteractEvent.EntityInteractSpecific event) {
        if(event.getEntity() instanceof ServerPlayer p && (stunned(p) ||
                at(p.serverLevel(),event.getTarget().blockPosition())!=null && forEntity(event.getTarget())==null))
            event.setCanceled(true);
    }
    @SubscribeEvent public static void attack(AttackEntityEvent event) {
        if(event.getEntity() instanceof ServerPlayer p && stunned(p)) event.setCanceled(true);
    }
    @SubscribeEvent public static void use(net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent.Start event) {
        if(event.getEntity() instanceof ServerPlayer p && stunned(p)) event.setCanceled(true);
    }

    public static boolean breakable(ServerLevel level, BlockPos pos) {
        var d = at(level, pos);
        if (d==null) return !RelicEnergy.isolated(level.dimension());
        if (!d.fighting() || pos.getY() < d.layout.floor()) return false;
        int x = pos.getX() - d.layout.x(), z = pos.getZ() - d.layout.z();
        double dist = Math.hypot(x + .5, z + .5);
        if (dist > d.layout.inner() || pos.getY() >= d.layout.floor() + d.layout.roof(dist)) return false;
        var state = level.getBlockState(pos);
        return !state.is(DomainBlocks.WALL.get()) && !state.is(DomainBlocks.SHELL.get());
    }
    /** Authoritative final check, even for direct writes by spells, fluids and portal generators. */
    public static boolean allowWrite(ServerLevel level, BlockPos pos, BlockState next) {
        if (DomainTerrain.writing(pos)) return true;
        if (!RelicEnergy.isolated(level.dimension()) && at(level,pos)==null) return true;
        if(paused(level,pos)) return false;
        if (!level.getServer().isSameThread()) return false;
        if (!next.getFluidState().isEmpty()) return false;
        if (next.isAir()) return breakable(level, pos);
        var current = level.getBlockState(pos);
        return current.is(next.getBlock()) && (current.is(Blocks.SCULK_SENSOR)
                || current.is(Blocks.CALIBRATED_SCULK_SENSOR) || current.is(Blocks.SCULK_SHRIEKER)
                && !next.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.CAN_SUMMON));
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void breakBlock(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel level && !breakable(level, event.getPos())) event.setCanceled(true);
    }
    @SubscribeEvent public static void drops(BlockDropsEvent event) {
        if (at(event.getLevel(),event.getPos())!=null || RelicEnergy.isolated(event.getLevel().dimension())) event.setCanceled(true);
    }
    @SubscribeEvent public static void piston(PistonEvent.Pre event) {
        if (event.getLevel() instanceof ServerLevel level && (fields.containsKey(level) || RelicEnergy.isolated(level.dimension())))
            for(int i=0;i<=13;i++) if(touches(level,event.getPos().relative(event.getDirection(),i))) { event.setCanceled(true); break; }
    }
    @SubscribeEvent public static void explosion(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !fields.containsKey(level)) return;
        var origin=at(level,BlockPos.containing(event.getExplosion().center()));
        event.getAffectedBlocks().removeIf(pos -> at(level,pos)!=origin || !breakable(level,pos));
        event.getAffectedEntities().removeIf(e -> at(level,e.blockPosition())!=origin
                || origin!=null && (!origin.fighting() || !member(origin,e)));
    }
    @SubscribeEvent public static void mount(EntityMountEvent event) {
        if (event.isMounting() && forEntity(event.getEntity())!=null
                && !internal(event.getEntity())) event.setCanceled(true);
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void travel(EntityTravelToDimensionEvent event) {
        var e = event.getEntity();
        if (internal(e) || !e.isAlive()) return;
        boolean witherShot = e.getPersistentData().getBoolean(WitherLegion.ARROW)
                || e instanceof net.minecraft.world.entity.projectile.WitherSkull && GuardianAppearance.marked(e);
        if (WitherLegion.tagged(e) || witherShot
                || forEntity(e) != null || RelicEnergy.isolated(event.getDimension())
                || RelicEnergy.isolated(e.level().dimension())) event.setCanceled(true);
    }

    static boolean safe(DomainInstance d, Entity e, ServerLevel level, Vec3 pos) {
        if (!Double.isFinite(pos.lengthSqr())) return false;
        var box = e.getBoundingBox().move(pos.subtract(e.position()));
        return d.fits(box) && ChunkAvailability.hasChunk(level, BlockPos.containing(pos)) && level.noBlockCollision(e, box)
                && !level.containsAnyLiquid(box) && !level.getBlockState(BlockPos.containing(pos)).is(Blocks.SOUL_FIRE);
    }
    public static boolean canLand(ServerPlayer p, ServerLevel target, double x, double y, double z) {
        if (internal(p) || !p.isAlive()) return true;
        if (forEntity(p)==null) return !RelicEnergy.isolated(target.dimension())
                && at(target,BlockPos.containing(x,y,z))==null;
        if (p.serverLevel() != target) return false;
        var d = forEntity(p);
        return d != null && d.fighting() && safe(d, p, target, new Vec3(x, y, z));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void teleport(EntityTeleportEvent event) {
        var e = event.getEntity();
        if (!(e.level() instanceof ServerLevel level) || internal(e)) return;
        var d = forEntity(e);
        if (d==null && at(level,BlockPos.containing(event.getTargetX(),event.getTargetY(),event.getTargetZ()))!=null)
            event.setCanceled(true);
        if (d != null && (!d.fighting() || !safe(d, e, level,
                new Vec3(event.getTargetX(), event.getTargetY(), event.getTargetZ())))) event.setCanceled(true);
    }

    /** Clipping a move preserves tangential velocity and allows valid internal teleports. */
    public static Vec3 motion(Entity e, Vec3 delta) {
        if (!(e.level() instanceof ServerLevel level)) return delta;
        var field=fields.get(level);
        if (field==null || internal(e)) return delta;
        if(e instanceof ServerPlayer p && stunned(p)) return Vec3.ZERO;
        if(!field.journal.bounds.intersects(e.getBoundingBox().expandTowards(delta))) return delta;
        var d = forEntity(e);
        if (d == null) {
            if(field.sealed() && at(level,e.blockPosition())==null && crosses(field,e,delta)) return Vec3.ZERO;
            return delta;
        }
        var box = e.getBoundingBox();
        if (!d.locked() && !(d.state==State.FORMING && d.progress>=d.duration*.35 && d.fits(box))) return delta;
        if (d.fits(box.move(delta))) return delta;
        // Preserve vanilla's vertical collision and onGround detection on the solid floor.
        if (!e.noPhysics && delta.y < 0 && box.minY + delta.y <= d.center.y
                && d.fits(box.move(delta.x, 0, delta.z))) return delta;
        if (!d.fits(box)) return Vec3.ZERO;
        double lo = 0, hi = 1;
        for (int i = 0; i < 10; i++) {
            double t = (lo + hi) * .5;
            if (d.fits(box.move(delta.scale(t)))) lo = t; else hi = t;
        }
        Vec3 clipped = delta.scale(lo);
        var remaining = delta.subtract(clipped);
        for (var component : new Vec3[]{new Vec3(remaining.x, 0, 0), new Vec3(0, remaining.y, 0), new Vec3(0, 0, remaining.z)})
            if (d.fits(box.move(clipped.add(component)))) clipped = clipped.add(component);
        return clipped;
    }

    static boolean shielded(LivingEntity e, DamageSource source) {
        if (!(e.level() instanceof ServerLevel level)) return false;
        if(fields.containsKey(level)) {
            var d=forEntity(e);
            var actor=source.getEntity();
            var attacker=actor==null?null:forEntity(actor);
            if(d!=null) return !d.fighting() || !d.fits(e.getBoundingBox()) || actor!=null && attacker!=d;
            if(attacker!=null || at(level,e.blockPosition())!=null) return true;
        }
        if (level.dimension() == Level.END && e instanceof ServerPlayer) {
            for (var d : FractureData.get(level.getServer()).domains.values())
                if (d.layout == null && d.state == DomainTimeline.State.FORMING && d.accepts((ServerPlayer)e)) return true;
        }
        return false;
    }

    static boolean recoverable(Entity shot) {
        return shot instanceof AbstractArrow arrow && arrow.pickup == AbstractArrow.Pickup.ALLOWED;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void projectile(EntityTickEvent.Pre event) {
        var shot = event.getEntity();
        if (!(shot.level() instanceof ServerLevel level)) return;
        var field=fields.get(level);
        if(field==null || shot instanceof ServerPlayer) return;
        if(field.owner().equals(shot.getUUID())) {
            if(shot.isAlive() && (field.state==State.RESTORING || field.state==State.RECOVERY)) event.setCanceled(true);
            return;
        }
        boolean inside=at(level,shot.blockPosition())!=null;
        if(shot instanceof Projectile projectile) {
            if(!inside && !field.journal.bounds.intersects(shot.getBoundingBox().expandTowards(shot.getDeltaMovement()))) return;
            var owner=projectile.getOwner();
            boolean participant=owner!=null && member(field,owner) || member(field,shot);
            if(!inside && !participant && !crosses(field,shot,shot.getDeltaMovement())) return;
            if(!participant || !field.fighting() || !field.fits(shot.getBoundingBox().move(shot.getDeltaMovement()))) {
                event.setCanceled(true);
                if(recoverable(shot)) {
                    shot.setDeltaMovement(Vec3.ZERO);
                    if(!inside) shot.setPos(shot.position().add(0,-.01,0));
                } else shot.discard();
            }
            return;
        }
        if(!inside || member(field,shot)) return;
        if(shot instanceof net.minecraft.world.entity.item.ItemEntity || shot instanceof ExperienceOrb) {
            if(field.fighting() || field.state==State.COLLAPSING) return;
        }
        event.setCanceled(true);
    }
    private static boolean crosses(DomainInstance d,Entity e,Vec3 delta) {
        if(!d.journal.bounds.intersects(e.getBoundingBox().expandTowards(delta))) return false;
        int steps=Math.clamp((int)Math.ceil(delta.length()/2),1,128);
        for(int i=1;i<=steps;i++) {
            var p=BlockPos.containing(e.position().add(delta.scale((double)i/steps)));
            if(d.layout.contains(p.getX(),p.getY(),p.getZ())) return true;
        }
        return false;
    }

    static boolean clearVisitors(ServerLevel level,DomainInstance d) {
        for(var p:level.players()) {
            if(!p.isAlive() || p.isSpectator() || member(d,p) || at(level,p.blockPosition())!=d) continue;
            if(!outside(level,d,p)) return false;
        }
        return true;
    }
    private static boolean outside(ServerLevel level,DomainInstance d,ServerPlayer p) {
        double angle=Math.atan2(p.getZ()-d.center.z,p.getX()-d.center.x);
        for(int i=0;i<48;i++) {
            double a=angle+(i%2==0?i:-i)*Math.PI/48;
            int x=(int)Math.floor(d.center.x+Math.cos(a)*(d.radius+3));
            int z=(int)Math.floor(d.center.z+Math.sin(a)*(d.radius+3));
            for(int j=0;j<192;j++) {
                var at=new BlockPos(x,p.getBlockY()+(j%2==0?j/2:-(j+1)/2),z);
                if(level.isOutsideBuildHeight(at) || !ChunkAvailability.hasChunk(level, at) || !level.getWorldBorder().isWithinBounds(at)
                        || level.dimension()==Level.NETHER && at.getY()>122) continue;
                var point=Vec3.atBottomCenterOf(at);
                if(com.bich.shenron.world.UnknownRealm.safe(level,point))
                    return move(p,level,point,p.getYRot(),p.getXRot());
            }
        }
        return false;
    }
    static boolean arrange(ServerLevel level,DomainInstance d,LivingEntity boss,boolean complete) {
        var center=new Vec3(d.trial.origin.x,d.spawn(d.owner()).y,d.trial.origin.z);
        if(safe(d,boss,level,center) && !level.getBlockState(BlockPos.containing(d.center).below()).isAir()) {
            boss.setPos(center);
            boss.setDeltaMovement(Vec3.ZERO);
            boss.fallDistance=0;
        } else if(complete) return false;
        for(var id:d.members.keySet()) if(level.getEntity(id) instanceof ServerPlayer p && d.accepts(p)) {
            if(d.safe.containsKey(id) && safe(d,p,level,p.position())) continue;
            boolean displaced=Math.abs(p.getY()-d.center.y)>5;
            if(!complete && level.noBlockCollision(p,p.getBoundingBox()) && !level.containsAnyLiquid(p.getBoundingBox())
                    && (!displaced || d.progress<d.duration*.48)) continue;
            var point=standing(d,p,level);
            if(point==null) { if(complete) return false; continue; }
            float pitch=p.getXRot();
            if(displaced && d.layout.ruin() && p.getLookAngle().dot(boss.position().subtract(p.position()).normalize())>-.05)
                pitch=(float)-Math.toDegrees(Math.atan2(9,Math.max(3,point.subtract(center).horizontalDistance())));
            if(!move(p,level,point,p.getYRot(),pitch)) return false;
            d.safe.put(id,point);
        }
        return true;
    }
    private static Vec3 standing(DomainInstance d,ServerPlayer p,ServerLevel level) {
        var point=d.members.get(p.getUUID()).point();
        for(int r=0;r<=10;r++) for(int x=-r;x<=r;x++) for(int z=-r;z<=r;z++) {
            if(Math.max(Math.abs(x),Math.abs(z))!=r) continue;
            for(int y=0;y<=10;y++) {
                var at=new Vec3(point.x+x,d.center.y+y,point.z+z);
                var below=BlockPos.containing(at).below();
                if(!ChunkAvailability.hasChunk(level, below) || !level.getBlockState(below).isFaceSturdy(level,below,net.minecraft.core.Direction.UP)) continue;
                if(safe(d,p,level,at) && level.noCollision(p,p.getBoundingBox().move(at.subtract(p.position())))) return at;
            }
        }
        var fallback=d.spawn(p.getUUID());
        return safe(d,p,level,fallback)?fallback:null;
    }
    static void guardRestoration(ServerLevel level,DomainInstance d) {
        for(var entry:d.members.entrySet()) if(level.getEntity(entry.getKey()) instanceof ServerPlayer p && p.isAlive()) {
            p.fallDistance=0;
            if(!level.noBlockCollision(p,p.getBoundingBox()) || level.containsAnyLiquid(p.getBoundingBox())
                    || p.getY()<d.center.y-1) {
                Vec3 home=DomainReturn.local(level,entry.getValue().point());
                if(home!=null) move(p,level,home,p.getYRot(),p.getXRot());
                else outside(level,d,p);
            }
        }
    }
    static boolean finish(ServerLevel level,DomainInstance d,LivingEntity boss) {
        if(!d.journal.committed) return true;
        var data=FractureData.get(level.getServer());
        var home=d.trial.origin.add(0,-.2,0);
        if(boss!=null && boss.isAlive()) {
            var point=DomainReturn.bossPoint(level,boss,home);
            if(point==null) {
                var body=boss.getBoundingBox().move(home.subtract(boss.position()));
                if(!level.noBlockCollision(boss,body) || level.containsAnyLiquid(body)) return false;
                point=home;
            }
            boss.setPos(point); boss.setDeltaMovement(Vec3.ZERO); boss.fallDistance=0;
        }
        Vec3 drop=home;
        for(var entry:d.members.entrySet()) {
            var back=entry.getValue();
            if(level.getEntity(entry.getKey()) instanceof ServerPlayer p && p.isAlive()) {
                Vec3 at=DomainReturn.local(level,back.point());
                if(at==null && outside(level,d,p)) { drop=p.position(); continue; }
                if(at==null || !move(p,level,at,p.getYRot(),p.getXRot())) return false;
                drop=at;
            } else data.returns.putIfAbsent(entry.getKey(),back);
        }
        var dest=DomainReturn.local(level,drop);
        if(dest==null) dest=home;
        for(var e:level.getEntities((Entity)null,d.journal.bounds)) {
            if(at(level,e.blockPosition())!=d || e==boss || e instanceof ServerPlayer) continue;
            if(e instanceof net.minecraft.world.entity.item.ItemEntity || e instanceof ExperienceOrb || recoverable(e)) {
                if(!level.noBlockCollision(e,e.getBoundingBox()) || level.containsAnyLiquid(e.getBoundingBox()) || recoverable(e)
                        || !com.bich.shenron.world.UnknownRealm.safe(level,e.position()))
                    e.setPos(dest.add(0,.4,0));
            } else if(member(d,e)) e.discard();
        }
        return true;
    }
    private static Vec3 nearest(DomainInstance d, Entity e, ServerLevel arena) {
        if (e.level() != arena || !Double.isFinite(e.position().lengthSqr())) return null;
        Vec3 relative = e.position().subtract(d.center);
        double length = relative.horizontalDistance();
        double radius = Math.min(length, d.layout.inner() - 2 - e.getBbWidth());
        for (int i = 0; i < 12; i++) {
            double r = Math.max(0, radius - i * .85);
            double factor = r / Math.max(.001, length);
            double high = d.layout.roof(r + 1.5) - e.getBbHeight() - .3;
            double y = Math.clamp(relative.y, 0, Math.max(0, high));
            Vec3 point = d.center.add(relative.x * factor, y, relative.z * factor);
            if (safe(d, e, arena, point)) return point;
            if (safe(d, e, arena, point.add(0, 1, 0))) return point.add(0, 1, 0);
        }
        return null;
    }

    static void correct(DomainInstance d, Entity e, ServerLevel arena, long now) {
        if (!ChunkAvailability.hasChunk(arena, BlockPos.containing(d.center))) return;
        if (e.isPassenger()) e.stopRiding();
        var id = e.getUUID();
        if (e.level() == arena && d.fits(e.getBoundingBox()) && ChunkAvailability.hasChunk(arena, e.blockPosition())
                && arena.noBlockCollision(e, e.getBoundingBox())) {
            if ((now & 3) == 0 && safe(d, e, arena, e.position())) d.safe.put(id, e.position());
            return;
        }
        if (now < d.corrected.getOrDefault(id, -6L) + 5) return;
        d.corrected.put(id, now);
        var at = nearest(d, e, arena);
        if (at == null) at = d.safe.get(id);
        if (at == null || !safe(d, e, arena, at)) at = d.spawn(id);
        if (!safe(d, e, arena, at)) {
            boolean found = false;
            for (int i = 1; i <= 8; i++) if (safe(d, e, arena, at.add(0, i, 0))) {
                at = at.add(0, i, 0); found = true; break;
            }
            if (!found) { d.failed = true; return; }
        }
        if (e instanceof ServerPlayer p) {
            if (!move(p, arena, at, p.getYRot(), p.getXRot())) d.failed = true;
        } else {
            e.teleportTo(at.x, at.y, at.z);
            e.setDeltaMovement(Vec3.ZERO);
            e.fallDistance = 0;
        }
    }

    static void reconcile(FractureData data, ServerPlayer player, long now) {
        if (!player.isAlive() || internal(player)) return;
        UUID id = player.getUUID();
        var d = data.parties.get(id);
        if (d != null && d.locked()) {
            var arena = player.server.getLevel(d.world());
            if (arena != null) correct(d, player, arena, now);
            return;
        }
        var back = data.returns.get(id);
        if (back == null && RelicEnergy.isolated(player.level().dimension()) && d == null)
            back = DomainReturn.spawn(player.server);
        if (back == null || d != null) return;
        if (player.level().dimension() == back.realm() && player.distanceToSqr(back.point()) < .25) {
            GuardianScenes.returned(player, data);
            data.returns.remove(id);
            data.setDirty();
            return;
        }
        if(player.level().dimension()==back.realm() && !RelicEnergy.isolated(back.realm())) {
            var at=DomainReturn.local(player.serverLevel(),back.point());
            if(at!=null && move(player,player.serverLevel(),at,back.yaw(),back.pitch())) {
                GuardianScenes.returned(player,data); data.returns.remove(id); data.setDirty();
            }
            return;
        }
        var point = back.safe(player.server);
        if (move(player, player.server.getLevel(point.realm()), point.point(), point.yaw(), point.pitch())) {
            GuardianScenes.returned(player, data);
            data.returns.remove(id);
            data.setDirty();
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void death(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        var data = FractureData.get(p.server);
        var d = data.parties.remove(p.getUUID());
        if (d == null) return;
        var origin = d.members.remove(p.getUUID());
        if (origin != null && d.legacyTransfer) data.returns.put(p.getUUID(), origin);
        DomainCombat.updatePlayer(data, p, true);
        if (d.members.isEmpty() && !d.resolved) DomainLifecycle.abort(data, d);
        data.setDirty();
    }

    @SubscribeEvent public static void position(PlayerRespawnPositionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !RelicEnergy.isolated(p.level().dimension())) return;
        var point = FractureData.get(p.server).returns.getOrDefault(p.getUUID(), DomainReturn.spawn(p.server)).safe(p.server);
        event.setDimensionTransition(new DimensionTransition(p.server.getLevel(point.realm()), point.point(), Vec3.ZERO,
                point.yaw(), point.pitch(), DimensionTransition.DO_NOTHING));
    }
    private static void sync(PlayerEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        var data = FractureData.get(p.server);
        DomainCombat.updatePlayer(data, p, true);
        for (var d : data.domains.values()) DomainPacket.send(p, d);
    }
    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event) { sync(event); }
    @SubscribeEvent public static void changed(PlayerEvent.PlayerChangedDimensionEvent event) { sync(event); }
    @SubscribeEvent public static void respawn(PlayerEvent.PlayerRespawnEvent event) { sync(event); }
    @SubscribeEvent public static void tracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getTarget() instanceof LivingEntity entity
                && GuardianAppearance.started(entity) >= 0) {
            var d = FractureData.get(player.server).domains.get(entity.getUUID());
            if (d != null) DomainPacket.send(player, d);
        }
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if(event.getLevel() instanceof ServerLevel server) fields.remove(server);
        if (event.getLevel() instanceof Level level && level.isClientSide) DomainPacket.forget(level);
    }
}

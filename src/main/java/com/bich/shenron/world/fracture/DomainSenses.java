package com.bich.shenron.world.fracture;

import com.bich.shenron.ShenronMod;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import java.util.*;

@EventBusSubscriber(modid = ShenronMod.MODID)
public final class DomainSenses {
    private record Echo(Vec3 at, long tick, double strength) {}
    private final Map<UUID, Echo> echoes = new HashMap<>();
    private final Map<UUID, Vec3> steps = new HashMap<>();
    private Vec3 investigate;
    long huntUntil;

    private static void emit(ServerPlayer p, double strength) {
        var d = DomainBoundary.forEntity(p);
        if (d == null || d.energy != RelicEnergy.ABYSSAL || !d.applies(p)) return;
        var senses = d.rules.senses;
        long now = p.level().getGameTime();
        var last = senses.echoes.get(p.getUUID());
        if (last == null || strength >= last.strength || now - last.tick > 12)
            senses.echoes.put(p.getUUID(), new Echo(p.position(), now, strength));
    }
    @SubscribeEvent public static void attack(AttackEntityEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) emit(player, 79);
    }
    @SubscribeEvent public static void mine(PlayerInteractEvent.LeftClickBlock event) {
        if (event.getEntity() instanceof ServerPlayer player) emit(player, 61);
    }
    @SubscribeEvent public static void launched(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof net.minecraft.server.level.ServerLevel level
                && event.getEntity() instanceof Projectile shot && DomainBoundary.at(level,shot.blockPosition())!=null
                && shot.getOwner() instanceof ServerPlayer owner) emit(owner, 69);
    }

    void sample(ServerPlayer p) {
        var at = p.position();
        var old = steps.put(p.getUUID(), at);
        if (old == null) return;
        var delta = at.subtract(old);
        double sound = loudness(delta.horizontalDistance(), delta.y, p.isShiftKeyDown(), p.isSprinting(), p.isFallFlying());
        if (sound > 0) emit(p, sound);
    }
    Vec3 lastHeard() { return investigate; }

    // Only the arena uses the echo. Ordinary Warden perception and navigation remain independent.
    void listen(DomainInstance d, Warden boss, long now) {
        investigate = null;
        double best = 0;
        for (var it = echoes.entrySet().iterator(); it.hasNext();) {
            var entry = it.next();
            var echo = entry.getValue();
            long age = now - echo.tick;
            if (age > 80 || !d.members.containsKey(entry.getKey())) {
                it.remove();
                continue;
            }
            if (!(boss.level() instanceof net.minecraft.server.level.ServerLevel level)
                    || !(level.getEntity(entry.getKey()) instanceof ServerPlayer player)
                    || !d.applies(player) || player.isCreative() || player.isSpectator()) continue;
            double intensity = score(echo.strength, age, boss.position().distanceTo(echo.at), d.phase, now < huntUntil);
            if (intensity > best) {
                best = intensity;
                investigate = echo.at;
            }
        }
    }

    static double loudness(double horizontal, double dy, boolean sneak, boolean sprint, boolean flying) {
        if (flying && horizontal > .05) return 86;
        if (dy > .25) return 49;
        if (dy < -.45) return 43;
        if (horizontal < .08) return 0;
        return sneak ? 4 : sprint ? 59 : 32;
    }

    static double score(double strength, long age, double distance, int phase, boolean hunting) {
        if (age < 0 || age > (hunting ? 80 : 44)) return 0;
        double radius = strength * (hunting ? 1.44 : 1) * (1 + (phase - 1) * .12);
        return Math.max(0, radius - distance - .79 * age);
    }
}

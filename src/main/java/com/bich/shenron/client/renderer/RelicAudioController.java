package com.bich.shenron.client.renderer;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.world.UnknownRealm;
import com.bich.shenron.world.fracture.FracturePacket;
import com.bich.shenron.world.fracture.FractureTimeline;
import com.bich.shenron.world.fracture.GuardianAwakening;
import com.bich.shenron.world.fracture.RealityFracture;
import com.bich.shenron.world.fracture.RelicComponents;
import com.bich.shenron.world.fracture.RelicEnergy;
import com.bich.shenron.world.fracture.RelicFlight;
import com.bich.shenron.world.fracture.RelicVisualPath;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.UUID;

import static com.bich.shenron.client.renderer.RelicCinematics.Passage;
import static com.bich.shenron.client.renderer.RelicCinematics.cross;
import static com.bich.shenron.client.renderer.SpatialSoundController.*;
import static com.bich.shenron.client.renderer.SpatialSoundController.Priority.*;
import static com.bich.shenron.world.fracture.FractureTimeline.smooth;

/** Shares the native passage, source bones, target socket and monotonic cue cursor. */
final class RelicAudioController {
    private static final long FORMATION = 0x52454C4943464F52L;
    private static final RelicEnergy[] ENERGIES = RelicEnergy.values();
    private static final String[] TRAILS = {"relic.abyssal.trail","relic.destruction.trail","relic.eternity.trail"};
    private static final String[] RESPONSES = {
            "relic.abyssal.heartbeat", "relic.destruction.growl", "relic.eternity.echo"
    };
    private static final HashMap<UUID,Carrier> carriers = new HashMap<>();
    private static int formed = -1;
    private static UUID detected;
    private static long seenTarget, lastClaim, lastConvergence;

    private RelicAudioController() {}

    static void reset() {
        carriers.clear();
        formed = -1;
        detected = null;
        seenTarget = lastClaim = lastConvergence = Long.MIN_VALUE;
        RelicCinematics.clear();
    }

    static void tick(Minecraft mc) {
        RelicCinematics.tick(mc);
        long now = mc.level.getGameTime();
        if (detected != null && now - seenTarget > 45) detected = null;
        for (Player player : mc.level.players()) {
            if (!player.isAlive() || player.isSpectator() || player.distanceToSqr(mc.player) > 36 * 36) continue;
            carriers.computeIfAbsent(player.getUUID(), id -> new Carrier()).update(player, player == mc.player, now);
        }
        carriers.values().removeIf(c -> c.seen != now);
    }

    private static boolean authentic(ItemStack item) {
        return RealityFracture.isRelic(item) && item.has(RelicComponents.SEAL.get()) && item.has(RelicComponents.ID.get());
    }

    private static final class Carrier {
        long seen = Long.MIN_VALUE;
        int hand, power = -1, region;
        long fullAt = Long.MAX_VALUE;
        Vec3 last;
        ItemStack stored = ItemStack.EMPTY;

        void update(Player player, boolean local, long now) {
            boolean first = seen == Long.MIN_VALUE;
            seen = now;
            int next = authentic(player.getMainHandItem()) ? 1 : authentic(player.getOffhandItem()) ? 2 : 0;
            if (next > 0) stored = next == 1 ? player.getMainHandItem() : player.getOffhandItem();
            else if (!local) stored = ItemStack.EMPTY;
            else if (first || hand != 0 || now % 10 == 0) {
                stored = ItemStack.EMPTY;
                var inventory = player.getInventory();
                for (int i = 0; i < inventory.getContainerSize(); ++i) {
                    var item = inventory.getItem(i);
                    if (authentic(item)) { stored = item; break; }
                }
            }
            long owner = player.getUUID().getLeastSignificantBits();
            if (!first && hand != next && now > lastClaim + 44) {
                if (next == 0 && last != null)
                    one(owner,"relic.unequip",last,.29,1,19,Bus.RELIC,INTERACTION,12);
                if (next != 0)
                    one(owner,hand == 0 ? "relic.equip" : "relic.fragment_rotate",
                            RelicHand.destination(player,null,0),.34,1,20,Bus.RELIC,INTERACTION,10);
            }
            hand = next;
            if (stored.isEmpty()) {
                power = -1;
                region = 0;
                fullAt = Long.MAX_VALUE;
                return;
            }
            if (hand != 0) last = RelicHand.destination(player,null,0);
            int mask = stored.getOrDefault(RelicComponents.ENERGY.get(),0);
            // Inventory and convergence can arrive on neighbouring ticks. Only the scene voices a normal unlock.
            if (power >= 0 && !RelicEnergy.awakened(power) && RelicEnergy.awakened(mask)) fullAt = now + 5;
            if (now >= fullAt) {
                if (RelicEnergy.awakened(mask) && now > lastConvergence + 145)
                    one(owner,"relic.awakened",RelicHand.destination(player,null,0),.5,.92,32,Bus.RELIC,INTERACTION,120);
                fullAt = Long.MAX_VALUE;
            }
            power = mask;
            if (!local || !first && now % 10 != 0) return;
            var level = player.level();
            if (!ChunkAvailability.hasChunk(level, player.blockPosition())) return;
            int zone = level.dimension() == UnknownRealm.KEY ? 4 : level.dimension() == Level.END ? 3
                    : level.dimension() == Level.NETHER ? 2 : level.getBiome(player.blockPosition()).is(Biomes.DEEP_DARK) ? 1 : 0;
            if (zone != 0 && zone != region && now > lastClaim + 44) {
                var energy = zone == 4 ? null : ENERGIES[zone-1];
                one(owner,zone == 4 ? "relic.soul_binding" : RESPONSES[zone-1],
                        RelicHand.destination(player,energy,0),.27,.84 + Integer.bitCount(mask)*.05,18,Bus.RELIC,DETAIL,240);
            }
            region = zone;
        }
    }

    static void resonate(RelicEnergy energy) {
        var player = Minecraft.getInstance().player;
        if (player != null) one(player.getUUID().getLeastSignificantBits(), RESPONSES[energy.ordinal()],
                RelicHand.destination(player,energy,0),.27,.98,24,Bus.RELIC,DETAIL,120);
    }

    static void formation(FracturePacket.Scene scene, int age) {
        if (age < 0 || age > FractureTimeline.CLAIM) return;
        Vec3 heart = scene.relic().add(EndFractureCinematic.heart(scene,age));
        Vec3 gather = scene.dragon().lerp(heart,smooth(age,55,250));
        if (CinematicMix.crossed(formed,age,55)) sound(FORMATION,"relic.abyssal.soul",gather,.46,.75);
        if (age >= 55 && age < 244) loop(FORMATION,"relic.abyssal.trail",gather,
                .3*smooth(age,55,128)*(1-smooth(age,198,244)),.74+age*.0016,112,Bus.RELIC,MOVING);
        if (CinematicMix.crossed(formed,age,FractureTimeline.ASSEMBLY)) sound(FORMATION,"relic.crystal_vibrate",heart,.52,.88);
        if (CinematicMix.crossed(formed,age,240)) sound(FORMATION,"relic.materialize",heart,.63,.87);
        if (CinematicMix.crossed(formed,age,288)) sound(FORMATION,"relic.fragment_rotate",heart,.4,.76);
        if (CinematicMix.crossed(formed,age,324)) sound(FORMATION,"relic.shell_close",heart,.57,.83);
        if (CinematicMix.crossed(formed,age,435)) sound(FORMATION,"relic.socket_lock",heart,.65,.78);
        if (age >= 212) loop(FORMATION,"relic.energy_flow",heart,.25*smooth(age,212,268),1,100,Bus.RELIC,AMBIENCE);
        formed = Math.max(formed,age);
    }

    static void endFormation() {
        if (formed < 0) return;
        cancel(FORMATION);
        formed=-1;
    }

    private static void sound(long owner,String id,Vec3 at,double gain,double pitch) {
        one(owner,id,at,gain,pitch,96,Bus.RELIC,INTERACTION,3);
    }

    static void update(ClientLevel level, Passage p, Vec3 at, int age) {
        var fx = p.effect;
        var energy = fx.energy();
        switch (fx.kind()) {
            case CLAIM -> {
                lastClaim = level.getGameTime()-age;
                var point = RelicVisualPath.claim(fx.origin(),at,age);
                if (cross(p,age,1)) sound(p.owner,"relic.claim",point,.57,1);
                if (cross(p,age,8)) sound(p.owner,"relic.soul_binding",point,.42,1.02);
                if (cross(p,age,16)) sound(p.owner,"relic.core_pulse",point,.46,.93);
                for (var e : ENERGIES) if (cross(p,age,23+5*e.ordinal()))
                    sound(p.owner,"relic.socket_lock",socket(level,p,e,at),.29,.84+.17*e.ordinal());
                if (cross(p,age,37)) sound(p.owner,"relic.shell_close",at,.54,1.06);
            }
            case GUARDIAN_DENIED -> {
                if (cross(p, age, 0)) sound(p.owner, "relic.channel_cancel", at, .42, .73);
            }
            case RELIC_TARGET -> {
                if (!fx.link().boss().equals(detected) && age <= 1)
                    one(fx.link().boss().getLeastSignificantBits(),RESPONSES[energy.ordinal()],fx.origin(),
                            .24+.10*fx.strength(),1,40,Bus.RELIC,INTERACTION,100);
                detected = fx.link().boss();
                seenTarget = level.getGameTime();
            }
            case RELIC_CHANNEL -> channel(p,age,energy,at);
            case ABSORPTION -> absorption(p,age,energy,at);
            case FINAL_CONVERGENCE -> {
                lastConvergence = level.getGameTime()-age;
                convergence(level,p,age,at);
            }
            case AWAKENING -> awaken(level,p,age,energy);
            default -> { }
        }
    }

    private static Vec3 socket(ClientLevel level,Passage p,RelicEnergy energy,Vec3 fallback) {
        return level.getEntity(p.effect.actorId()) instanceof Player player && player.isAlive()
                ? RelicHand.destination(player,p.seal,energy,0) : fallback;
    }

    static void interrupt(Passage p) {
        cancel(p.owner);
        if (p.from != null) {
            sound(p.owner,"relic.channel_cancel",p.from,.49,.97);
            if (p.previous > 45) sound(p.owner,"relic.power_down",p.from,.25,.88);
        }
    }

    private static void channel(Passage p,int age,RelicEnergy e,Vec3 origin) {
        int i=e.ordinal();
        int release=RelicFlight.CHARGE;
        if (age<=release+4 && cross(p,age,1)) sound(p.owner,"relic.channel_start",origin,.45,.92+i*.055);
        if (age<=release+4 && cross(p,age,release-4)) sound(p.owner,"relic.shell_open",origin,.29,.89+i*.06);
        if (age<release) {
            loop(p.owner,"relic.channel_loop",origin,.26*smooth(age,0,release),.81+i*.13+.15*age/release,
                    36,Bus.RELIC,MOVING);
            return;
        }
        if (p.from==null) return;
        if (age<=release+4 && cross(p,age,release)) sound(p.owner,"relic.energy_flow",p.from,.48,.90+i*.10);
        double speed=p.effect.destination()==null || RelicPreview.owns(p.effect) ? .5 : p.effect.destination().length();
        loop(p.owner,TRAILS[i],p.from,.32*smooth(age,release,release+5),
                .86+i*.06+.24*smooth(speed,.2,3.8),112,Bus.RELIC,MOVING);
    }

    private static void absorption(Passage p,int age,RelicEnergy energy,Vec3 target) {
        long id = p.owner;
        Vec3 at = p.from;
        if (cross(p,age,2)) sound(id,switch (energy) {
            case ABYSSAL -> "relic.abyssal.extract";
            case DESTRUCTION -> "relic.destruction.extract";
            case ETERNITY -> "relic.eternity.extract";
        },at,.57,.94);
        switch (energy) {
            case ABYSSAL -> {
                if (cross(p,age,10)) sound(id,"relic.abyssal.breath",at,.28,.88);
                if (cross(p,age,31)) sound(id,"relic.abyssal.soul",at,.42,1);
                if (cross(p,age,50)) sound(id,"relic.abyssal.sculk",at,.39,.97);
                if (cross(p,age,74)) sound(id,"relic.abyssal.heart",at,.57,1);
                if (cross(p,age,88)) one(id,"relic.abyssal.whisper",at,.41,.87,56,Bus.WHISPERS,DETAIL,60);
                if (cross(p,age,120)) sound(id,"relic.abyssal.wave",at,.51,.85);
                if (age > p.previous && RelicVisualPath.heartbeat(age))
                    sound(id,"relic.abyssal.heartbeat",at,.45,.76+.48*age/210);
            }
            case DESTRUCTION -> {
                if (cross(p,age,8)) sound(id,"relic.destruction.bones",p.source,.49,.91);
                if (cross(p,age,15)) sound(id,"relic.destruction.growl",p.source,.35,.9);
                if (cross(p,age,29)) sound(id,"relic.destruction.flame",p.sourceRight,.38,.95);
                if (cross(p,age,46)) sound(id,"relic.destruction.ash",p.sourceLeft,.27,.9);
                if (cross(p,age,62)) sound(id,"relic.destruction.lava",at,.34,1);
                if (age >= 20 && age < 92) {
                    for (int i=0;i<3;i++) {
                        var head = i == 0 ? p.source : i == 1 ? p.sourceRight : p.sourceLeft;
                        loop(id+i,"relic.energy_flow",head.lerp(at,smooth(age,48+i*6,92)),
                                .15*smooth(age,20+i*6,42)*(1-smooth(age,80,92)),.75+i*.17,76,Bus.RELIC,MOVING);
                    }
                }
                if (cross(p,age,86)) sound(id,"relic.destruction.merge",at,.52,.95);
                if (cross(p,age,104) || cross(p,age,136) || cross(p,age,158))
                    sound(id,"relic.destruction.arc",at,.29,1.05);
                if (cross(p,age,118)) sound(id,"relic.destruction.explosion",at,.36,1.14);
            }
            case ETERNITY -> {
                if (cross(p,age,12)) sound(id,"relic.eternity.echo",at,.38,.91);
                if (cross(p,age,34)) sound(id,"relic.eternity.glass",at,.51,1.03);
                if (cross(p,age,56)) sound(id,"relic.eternity.chime",at,.41,.92);
                if (cross(p,age,69)) sound(id,"relic.eternity.distortion",at,.19,1.05);
                if (cross(p,age,82)) sound(id,"relic.eternity.slow",at,.43,1);
                if (cross(p,age,109)) sound(id,"relic.eternity.pulse",at,.45,.92);
                if (cross(p,age,129)) sound(id,"relic.eternity.rift_open",
                        RelicVisualPath.absorption(energy,p.source,target,age+7),.51,.95);
                if (cross(p,age,145)) sound(id,"relic.eternity.dust",at,.33,1);
                if (cross(p,age,180)) sound(id,"relic.eternity.resume",at,.47,1);
                if (cross(p,age,194)) sound(id,"relic.eternity.rift_close",at,.4,.98);
            }
        }
        double ramp = smooth(age,75,120);
        if (age >= 75 && age < 212)
            loop(id,TRAILS[energy.ordinal()],at,.41*ramp*(1-smooth(age,192,212)),
                    .84+.2*ramp+.11*smooth(age,128,191),112,Bus.RELIC,MOVING);
        if (cross(p,age,180)) sound(id,"relic.socket_unlock",target,.41,.93);
        if (cross(p,age,207)) sound(id,switch (energy) {
            case ABYSSAL -> "relic.abyssal.absorption";
            case DESTRUCTION -> "relic.destruction.absorption";
            case ETERNITY -> "relic.eternity.absorption";
        },at,.67,1);
        if (cross(p,age,221)) sound(id,switch (energy) {
            case ABYSSAL -> "relic.abyssal.seal";
            case DESTRUCTION -> "relic.destruction.seal";
            case ETERNITY -> "relic.eternity.seal";
        },target,.57,1);
    }

    private static void convergence(ClientLevel level,Passage p,int age,Vec3 at) {
        long id = p.owner;
        if (cross(p,age,2)) sound(id,"relic.abyssal.heartbeat",at,.58,.85);
        if (cross(p,age,20)) sound(id,"relic.shell_open",at,.5,1);
        for (var e : ENERGIES) {
            int i = e.ordinal();
            if (cross(p,age,23+i*5)) sound(id,"relic.socket_unlock",socket(level,p,e,at),.28,.82+i*.16);
            if (age >= 40 && age < 100)
                loop(id,TRAILS[i],RelicVisualPath.convergence(e,at,age,0),
                        (.18+.14*smooth(age,66,90))*(1-smooth(age,94,100)),.78+i*.13+.2*smooth(age,62,98),80,Bus.RELIC,MOVING);
        }
        if (cross(p,age,70)) sound(id,"relic.convergence",at,.42,1.02);
        if (cross(p,age,100)) {
            silence(id);
            sound(id,"relic.suction",at,.58,1);
        }
        double near = 1-smooth(Minecraft.getInstance().player.distanceToSqr(at),64,1600);
        if (age >= 92 && age < 133) duck(Bus.RELIC,1-.9*near*smooth(age,92,104)*(1-smooth(age,110,133)));
        if (cross(p,age,110)) one(id,"gateway.bass",at,.91,1.1,105,Bus.RELIC,IMPACT,80);
        if (cross(p,age,120)) sound(id,"relic.awakened",at,.73,.99);
    }

    private static void awaken(ClientLevel level,Passage p,int age,RelicEnergy e) {
        var boss = GuardianAwakeningVfx.actor(level,p.effect);
        Vec3 at = boss == null ? p.effect.origin().add(0,2,0) : GuardianAwakeningVfx.socketPoint(boss,e,0,0);
        var t = GuardianAwakening.forEnergy(e);
        long id = p.owner;
        if (age>=0 && age<=3 && p.previous<0) {
            Vec3 contact=p.effect.destination()==null || RelicPreview.owns(p.effect) ? at : p.effect.destination();
            one(id,"relic.core_pulse",contact,.54,.84+e.ordinal()*.09,112,Bus.RELIC,IMPACT,12);
            sound(id,switch(e) {
                case ABYSSAL -> "relic.abyssal.wave";
                case DESTRUCTION -> "relic.destruction.explosion";
                case ETERNITY -> "relic.eternity.echo";
            },contact,.45,.89);
        }
        switch (e) {
            case ABYSSAL -> {
                if (age > p.previous && GuardianAwakening.heartbeat(age)) sound(id,"relic.abyssal.heartbeat",at,.42,age < 70 ? .79 : .94);
                if (cross(p,age,t.infusion+11)) sound(id,"relic.abyssal.sculk",at,.44,.81);
                if (cross(p,age,t.transform+12)) sound(id,"relic.awakening_emerge",at,.52,.88);
                if (cross(p,age,t.compression)) sound(id,"relic.awakening_sonic_charge",at,.48,.98);
                if (cross(p,age,t.burst)) sound(id,"relic.awakening_roar",at,.66,.92);
                if (cross(p,age,t.burst+4)) sound(id,"relic.awakening_sonic_boom",at,.43,.86);
            }
            case DESTRUCTION -> {
                if (cross(p,age,t.infusion)) sound(id,"relic.destruction.growl",at,.47,.87);
                if (cross(p,age,t.transform)) sound(id,"relic.awakening_charge",at,.48,.95);
                for (int i=0;i<3;i++) if (cross(p,age,t.transform+8+i*8))
                    sound(id,"relic.destruction.arc",boss == null ? at : GuardianAwakeningVfx.socketPoint(boss,e,i,0),.3,.86+i*.16);
                if (cross(p,age,t.compression)) sound(id,"relic.destruction.merge",at,.45,.94);
                if (cross(p,age,t.burst)) sound(id,"relic.awakening_spawn",at,.71,.91);
            }
            case ETERNITY -> {
                if (cross(p,age,t.infusion)) sound(id,"relic.eternity.rift_open",at,.53,.96);
                if (cross(p,age,t.transform)) sound(id,"relic.eternity.chime",at,.42,.79);
                if (cross(p,age,t.compression)) sound(id,"relic.eternity.pulse",at,.48,1);
                if (cross(p,age,t.burst)) sound(id,"relic.eternity.echo",at,.71,.81);
            }
        }
        if (cross(p,age,GuardianAwakening.DURATION-1))
            sound(id,"relic.awakening_rebirth",at,.37,.8+e.ordinal()*.07);
    }
}

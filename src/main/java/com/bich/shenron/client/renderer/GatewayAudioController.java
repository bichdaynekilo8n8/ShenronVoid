package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.world.UnknownRealm;
import com.bich.shenron.world.fracture.UnknownGateway;
import com.bich.shenron.world.fracture.GatewayGeometry;
import com.bich.shenron.world.fracture.UnknownGatewayPacket.Received;
import com.bich.shenron.world.fracture.UnknownGatewayPacket.Scene;
import com.bich.shenron.world.fracture.UnknownGatewayPacket.Stage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;

import java.util.ArrayList;
import static com.bich.shenron.client.renderer.SpatialSoundController.*;
import static com.bich.shenron.client.renderer.SpatialSoundController.Bus.*;
import static com.bich.shenron.client.renderer.SpatialSoundController.Priority.*;
import static com.bich.shenron.world.fracture.GatewayRitualTimeline.*;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class GatewayAudioController {
    private static final long WORLD = 0x5245414c4dL;
    private static final ArrayList<Track> tracks = new ArrayList<>(2);
    private static final String[] DISTANT = {"unknown_realm.call","unknown_realm.void_echo","unknown_realm.roar",
            "unknown_realm.whisper","gateway.thunder_rolling"};
    private static boolean crossing;
    private static double realmMix, leak;
    private static Vec3 leakSource;
    private static long previousRealmTick = -1;
    private static int previousTier;

    private GatewayAudioController() {}

    static final class Track {
        final long owner, seed;
        final Stage stage;
        final BlockPos base;
        int age, previous = -1;
        boolean seen, paused, freshStart;
        long thunderDue = -1, lastSky = Long.MIN_VALUE;
        Vec3 thunderSource, projected;
        long nextTransform;
        final long[] discharges = new long[9];

        Track(Scene s) {
            seed = s.seed();
            owner = s.seed() ^ Long.rotateLeft(s.base().asLong(),17) ^ ((long)s.stage().ordinal()<<57);
            base = s.base();
            stage = s.stage();
            java.util.Arrays.fill(discharges, Long.MIN_VALUE);
        }

        boolean at(int time) { return time == 0 && freshStart || CinematicMix.crossed(previous, age, time); }
        void cue(String id, Vec3 at, double volume) { cue(id, at, volume, 1); }
        void cue(String id, Vec3 at, double volume, double pitch) {
            one(owner,id,at,volume,pitch,at.y-base.getY() > 40 ? 174 : 98,
                    stage == Stage.CLOSING ? PORTAL : RITUAL,INTERACTION,3);
        }
    }

    // Both the native and fallback crossing send one targeted server confirmation.
    @SubscribeEvent public static void confirm(PlaySoundEvent event) {
        if (!event.getName().equals("gateway.cross") || event.getSound() == null
                || event.getSound() instanceof CinematicAcoustics.Source
                || !ShenronMod.MODID.equals(event.getSound().getLocation().getNamespace())) return;
        event.setSound(null);
        crossing = true;
    }

    public static float environmentVolume() { return environmentGain(); }

    static boolean changingWorld(ClientLevel old, ClientLevel next) {
        boolean pair = old.dimension()==Level.OVERWORLD && next.dimension()==UnknownRealm.KEY
                || old.dimension()==UnknownRealm.KEY && next.dimension()==Level.OVERWORLD;
        if (pair) {
            tracks.clear();
            previousTier = 0;
            previousRealmTick = -1;
            leakSource = null;
        }
        return pair;
    }

    static void clear() {
        tracks.clear();
        previousTier = 0;
        previousRealmTick = -1;
        realmMix = leak = 0;
        leakSource = null;
        crossing = false;
    }

    static void tick(Minecraft mc, Received received) {
        tracks.forEach(b -> b.seen = false);
        leak = 0;
        leakSource = null;
        long now = mc.level.getGameTime();
        if (received != null) {
            update(mc,received,received.packet().scene(),now);
            update(mc,received,received.packet().existing(),now);
        }
        for (int i=tracks.size()-1;i>=0;i--) {
            var b = tracks.get(i);
            if (!b.seen) {
                if (b.stage == Stage.OPENING) {
                    Scene next = received == null ? null : received.packet().scene();
                    if (next == null || next.stage()!=Stage.OPEN || !next.base().equals(b.base)) cancel(b.owner);
                }
                tracks.remove(i);
            } else if (!b.paused && b.thunderDue >= 0 && now >= b.thunderDue) {
                double distance = mc.player.getEyePosition().distanceTo(b.thunderSource);
                one(b.owner,distance < 43 ? "gateway.thunder_near" : "gateway.thunder_far",
                        b.thunderSource,.68,1-.14*ease(distance,21,137),160,THUNDER,INTERACTION,36);
                b.thunderDue = -1;
            }
        }
        int tier = received == null ? 0 : received.packet().resonance();
        if (tier == 5 && previousTier != 5)
            one(WORLD,"relic.core_pulse",RelicHand.destination(mc.player,null,1),.35,.86,9,RELIC,INTERACTION,86);
        previousTier = tier;
        if (crossing) {
            crossing = false;
            one(WORLD,"gateway.cross",mc.player.getEyePosition(),.72,1,28,PORTAL,IMPACT,25);
            realmMix = .85;
        }
        realm(mc,now);
    }

    private static Track find(Scene scene) {
        for (var track : tracks) if (track.base.equals(scene.base()) && track.stage == scene.stage()
                && track.seed == scene.seed())
            return track;
        return null;
    }

    private static void update(Minecraft mc, Received packet, Scene s, long now) {
        // A close preview replaces the packet for the still-open aperture until confirmation.
        if (s == null || s.stage()==Stage.PREVIEW) return;
        var b = find(s);
        if (b == null) {
            b = new Track(s);
            tracks.add(b);
            b.previous = (int)s.age(now-packet.receivedAt(),0) - 1;
            b.freshStart = !s.paused() && s.elapsed() == 0 && now-packet.receivedAt() <= 1;
        }
        b.seen = true;
        b.age = (int)s.age(now-packet.receivedAt(),0);
        if (s.paused()) {
            if (!b.paused) cancel(b.owner);
            b.paused = true;
            b.previous = Math.max(b.age,b.previous);
            b.thunderDue = -1;
            return;
        }
        b.paused = false;
        Vec3 center = Vec3.atBottomCenterOf(s.base());
        if (s.stage() == Stage.OPENING) GatewayRitualAudio.opening(mc,s,b,center);
        if (s.stage() == Stage.CLOSING) GatewayRitualAudio.closing(mc,s,b,center);
        if (s.stage() == Stage.FAILED) GatewayRitualAudio.failure(s,b,center);
        else portal(mc,s,b,center,now);
        b.previous = Math.max(b.age,b.previous);
        b.freshStart = false;
    }

    private static void portal(Minecraft mc, Scene s, Track b, Vec3 center, long now) {
        double aperture = UnknownGatewayRenderer.aperture(s,b.age);
        double distance = mc.player.position().distanceTo(center);
        if (aperture <= .008 || distance > 53) return;
        long id = portalId(s);
        double proximity = 1-ease(distance,5,25);
        Vec3 mouth = center.add(0,s.legacy() ? 1.3 : 2.3,0);
        loop(id,"gateway.ambient_loop",mouth,aperture*(.37+.28*proximity),.85+.16*proximity,54,PORTAL,MOVING);
        if (mc.level.dimension()==Level.OVERWORLD) {
            double other = CinematicMix.leak(distance)*aperture;
            if (other>leak) {
                leak = other;
                if (s.immersive() && UnknownGateway.immersiveAvailable() && (b.projected==null || now>=b.nextTransform)) {
                    b.projected = Projection.aperture(mc,center,s);
                    b.nextTransform = now+10;
                }
                leakSource = s.immersive() && b.projected!=null ? b.projected : mouth;
            }
        }
        if (s.stage()!=Stage.OPEN && s.stage()!=Stage.RETURN) return;
        if (b.at(0) && s.stage()==Stage.OPEN) b.cue("relic.awakened",mouth,.46);
        if (b.age < 246 && s.stage()==Stage.OPEN) {
            loop(b.owner,"relic.eternity.trail",mouth,.21*(1-ease(b.age,132,246)),.84,69,RITUAL,AMBIENCE);
        }
        if (distance < 5) loop(id,"gateway.suction",mouth,.48*(1-ease(distance,2,5)),1.07,12,PORTAL,MOVING);
        else if (distance < 12) loop(id,"gateway.static",mouth,.16,.94,18,PORTAL,DETAIL);
        else if (distance < 29) loop(id,"gateway.breath",mouth,.34,.88,38,PORTAL,AMBIENCE);
        // Sparse diegetic details use world time like the rim, independent of packet resync.
        long step = now + (s.seed() & 511);
        if (step%193==0 && distance < 24) {
            var edge = GatewayLightningVfx.edge(s,center,.43,(step/193%2==0 ? -1 : 1),1);
            var cue = switch ((int)(step/193%4)) {
                case 0 -> "relic.crystal_vibrate";
                case 1 -> "relic.fragment_rotate";
                case 2 -> "gateway.pulse";
                default -> "unknown_realm.whisper";
            };
            one(id,cue,edge,.36,.91,33,cue.endsWith("whisper") ? WHISPERS : PORTAL,DETAIL,100);
        }
    }

    /** IP forwards ClientLevel one-shots itself. Only project our own, directly mixed remote bed. */
    private static final class Projection {
        static Vec3 aperture(Minecraft mc, Vec3 center, Scene s) {
            var middle = center.add(0,s.legacy() ? 1.325 : GatewayGeometry.HEIGHT/2,0);
            var portals = mc.level.getEntitiesOfClass(qouteall.imm_ptl.core.portal.Portal.class,
                    new AABB(middle,middle).inflate(1), p -> UnknownGateway.immersiveTag(p.portalTag)
                            && p.getDestDim()==UnknownRealm.KEY && p.getOriginPos().distanceToSqr(middle)<1);
            for (var portal : portals) {
                if (portal.getNormal().dot(mc.player.getEyePosition().subtract(middle)) < 0) continue;
                Vec3 remote = portal.getDestPos().add(1.7,1.2,3.1);
                return portal.getNearestPointInPortal(portal.inverseTransformPoint(remote));
            }
            return center.add(0,1.6,0);
        }
    }

    private static void realm(Minecraft mc,long now) {
        boolean inside = mc.level.dimension()==UnknownRealm.KEY;
        double target = inside ? 1 : leak;
        realmMix += (target-realmMix)*.26;
        if (realmMix < .002 && !inside) return;
        Vec3 listener = mc.player.getEyePosition();
        Vec3 wind = leakSource == null ? listener.add(1.7,1.2,3.1) : leakSource;
        loop(WORLD,"unknown_realm.wind",wind,.49*realmMix,1,128,REALM,MOVING);
        if (!inside) return;
        loop(WORLD,"unknown_realm.islands",listener.add(-4,-5,2),.29*realmMix,.87,75,REALM,AMBIENCE);
        long segment = now/380;
        long call = segment*380+47+(long)(GatewayLightningVfx.unit(segment)*241);
        if (previousRealmTick>=0 && previousRealmTick<call && now==call) {
            double angle = Math.TAU*GatewayLightningVfx.unit(segment+157);
            int i = Math.floorMod(segment, DISTANT.length);
            Vec3 point = listener.add(28*Math.cos(angle),4,28*Math.sin(angle));
            one(WORLD,DISTANT[i],point,.44,.87,96,i==3 ? WHISPERS : i==4 ? THUNDER : REALM,DETAIL,250);
        }
        previousRealmTick = now;
    }

    static void thunder(Minecraft mc, Track b, Vec3 point, int elapsed) {
        int delay = CinematicMix.propagation(mc.player.getEyePosition().distanceTo(point));
        b.thunderDue = mc.level.getGameTime()+Math.max(0,delay-elapsed);
        b.thunderSource = point;
    }

    private static long portalId(Scene s) { return s.base().asLong() ^ 0x706f7274616cL; }

    static void discharge(Minecraft mc, Scene s, int slot, Vec3 start, Vec3 end, double time) {
        Track b = find(s);
        if (b==null || b.paused || mc.player==null) return;
        long now = mc.level.getGameTime();
        if (s.stage()==Stage.OPENING && time>=prime(s.duration()) && time<strike(s.duration())) return;
        int key = switch (slot) {
            case 810,811,812 -> slot-810;
            case 720 -> 3;
            case 110 -> 4;
            case 59 -> 5;
            case 98 -> 6;
            case 60,61,62 -> 7;
            case 190,191,192 -> 8;
            default -> -1;
        };
        if (key<0 || now<b.discharges[key]) return;
        b.discharges[key] = now+(key<3 ? 9 : key==8 ? 10 : 32);
        if (slot==720) {
            int passed = (int)now-s.carrierId();
            if (passed<0 || b.lastSky==s.carrierId()) return;
            b.lastSky = s.carrierId();
            if (passed <= 1) one(b.owner,"gateway.lightning_heavy",end,.79,.98,122,THUNDER,IMPACT,70);
            // A late packet may miss the crack while its distant thunder is still in flight.
            if (passed <= CinematicMix.propagation(mc.player.getEyePosition().distanceTo(end)))
                thunder(mc,b,end,passed);
        } else if (slot==110) {
            if (time-strike(s.duration())<1)
                one(b.owner,"gateway.divine_strike",start,.73,1,184,THUNDER,IMPACT,38);
        } else if (slot==811 && start.y-end.y>1) {
            one(portalId(s),"gateway.ground_arc",start,.51,.96,40,PORTAL,INTERACTION,75);
            contact(mc,b.owner,end,.42);
            one(b.owner,"gateway.spark",end,.26,1.03,25,PORTAL,DETAIL,56);
        } else if (slot==812) {
            one(portalId(s),"gateway.dimensional_lightning",end,.48,.94,47,PORTAL,INTERACTION,190);
        } else if (slot==810 || slot==811) {
            one(portalId(s),"gateway.rim_arc",end,.36,1,32,PORTAL,DETAIL,s.stage()==Stage.CLOSING ? 10 : 19);
        } else {
            String id = slot==59 ? "relic.destruction.arc" : slot==98 || key==8 ?
                    "gateway.lightning_small" : "gateway.lightning_medium";
            one(b.owner,id,start.lerp(end,.41),.29,.96,109,RITUAL,DETAIL,31);
        }
    }

    static void contact(Minecraft mc,long owner, Vec3 point, double gain) {
        var pos = BlockPos.containing(point.add(0,-.09,0));
        var state = mc.level.getBlockState(pos);
        var type = state.getSoundType(mc.level,pos,mc.player);
        String id = !state.getFluidState().isEmpty() ? "gateway.contact_water"
                : state.is(BlockTags.ICE) ? "gateway.contact_ice"
                : state.is(BlockTags.SAND) || type==SoundType.SAND ? "gateway.contact_sand"
                : state.is(BlockTags.DIRT) || type==SoundType.GRAVEL || type==SoundType.GRASS ? "gateway.contact_dirt"
                : state.is(BlockTags.LOGS) || state.is(BlockTags.PLANKS) || type==SoundType.WOOD ? "gateway.contact_wood"
                : type==SoundType.METAL || type==SoundType.COPPER || type==SoundType.ANVIL ? "gateway.contact_metal"
                : "gateway.contact_stone";
        one(owner,id,point,gain,1,56,ENVIRONMENT,INTERACTION,4);
    }
}

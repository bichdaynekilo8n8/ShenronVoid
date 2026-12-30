package com.bich.shenron.client.renderer;

import com.bich.shenron.client.event.ShenronDeathCameraShake;
import com.bich.shenron.combat.RealityRules;
import com.bich.shenron.combat.ShenronPhase5Rules;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.ShenronDeathCinematic;
import com.bich.shenron.world.altar.AltarEncounter;
import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.altar.CovenantPacket;
import com.bich.shenron.world.altar.CovenantTimeline;
import com.bich.shenron.world.altar.ShenronMusicPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ViewportEvent;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static com.bich.shenron.world.altar.CovenantTimeline.envelope;

/** Client presentation leases keyed to the existing, server-owned cinematic clocks. */
public final class ShenronCinematicVfx {
    public enum Socket { CHEST, RIGHT, LEFT, LINDVER }
    enum Scene {
        COVENANT(CovenantTimeline.SKY, CovenantTimeline.SWORD_IMPACT, CovenantTimeline.LOOK, CovenantTimeline.END),
        SILVER(40, 164, 188, 200),
        ABYSSAL(80, 360, 385, 400),
        INVOCATION(20, 100, 126, 140),
        REBIRTH(60, ShenronPhase5Rules.RELEASE, 391, ShenronPhase5Rules.DURATION),
        RAGE(1, 32, 870, RealityRules.RAGE_TICKS),
        DEATH(ShenronDeathCinematic.TREMBLE, ShenronDeathCinematic.RELEASE, ShenronDeathCinematic.DISSOLVE,
                ShenronDeathCinematic.END + ShenronDeathCinematic.AFTERGLOW),
        ASCENT(24, 300, 350, 400),
        CHARGE(23, 162, 163, Integer.MAX_VALUE);

        final VfxTimeline timeline;

        Scene(int buildup, int climax, int reveal, int duration) {
            timeline = new VfxTimeline(buildup, climax, 1, reveal, duration);
        }
    }
    private record Id(UUID owner, Scene scene) {}
    private record Pose(Vec3 point, long tick) {}
    private record Armor(Vec3 point, double gain, long tick) {}
    private record Beat(int tick, Socket socket, String effect, double radius, String sound,
                        int tint, double gain, double shake, int duration) {}
    private record Audible(Beat beat, Vec3 point) {}
    private record Frame(Id id, ShenronBossEntity boss, Vec3 ground, Vec3 body, Vec3 stage, int layout, int age, long start) {}
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final int SILVER = 0xdde8ff, VOID = 0x9771ee, ABYSS = 0x6443be;
    private static final int SPECTRAL = 0xb6c5dc, GOLD = 0xe4ae6d, ROYAL = 0xba87f9, RAGE = 0xe4497c;

    private static final Beat[] COVENANT = {
            beat(CovenantTimeline.SKY + 16, null, null, 1, "abyss_compression", VOID, .48, 0, 18),
            beat(CovenantTimeline.RIFT, null, null, 1, "covenant_fracture", VOID, .72, 0, 18),
            beat(CovenantTimeline.SWORD_DROP, null, null, 1, "invocation_exhale", SILVER, .56, 0, 18),
            beat(CovenantTimeline.SWORD_IMPACT, null, "pulse_shockwave", 27, "covenant_iron", SILVER, .91, .60, 27),
            beat(CovenantTimeline.EMERGE, Socket.CHEST, "noise_dissolve", 2.5, null, VOID, .64, 0, 30),
            beat(CovenantTimeline.LAND, null, "crystal_debris", 7, null, VOID, .75, .34, 23),
            beat(CovenantTimeline.GRIP_ALIGN, Socket.RIGHT, "energy_core", .6, null, SILVER, .55, 0, 22),
            beat(CovenantTimeline.GRIP, Socket.RIGHT, "energy_impact", .9, "sovereign_lock", GOLD, .7, .16, 15),
            beat(CovenantTimeline.LOOK, Socket.CHEST, "energy_impact", 2.3, "silver_bloom", ROYAL, .68, .26, 21)
    };
    private static final Beat[] SILVER_BEATS = {
            beat(12, Socket.CHEST, null, 1, "silver_bloom", SILVER, .40, 0, 20),
            beat(80, Socket.CHEST, "energy_impact", 1.8, null, SILVER, .56, 0, 19),
            beat(164, null, "pulse_shockwave", 7.5, "sovereign_release", SILVER, .88, .45, 26),
            beat(188, Socket.CHEST, "wandering_soul", 3, null, SILVER, .52, .19, 12)
    };
    private static final Beat[] ABYSS_BEATS = {
            beat(35, Socket.CHEST, null, 1, "abyss_compression", ABYSS, .52, 0, 19),
            beat(180, Socket.CHEST, "crystal_debris", 2.5, null, VOID, .63, .16, 29),
            beat(300, Socket.CHEST, "energy_impact", 3.5, null, ABYSS, .62, 0, 25),
            beat(360, null, "pulse_shockwave", 16, "sovereign_release", VOID, .94, .52, 38)
    };
    private static final Beat[] INVOCATION = {
            beat(20, null, null, 1, "invocation_exhale", SPECTRAL, .5, 0, 20),
            beat(60, Socket.RIGHT, "energy_impact", .85, "death_glass", SPECTRAL, .45, 0, 18),
            beat(100, Socket.LINDVER, "noise_dissolve", 4.5, "covenant_fracture", SPECTRAL, .77, .21, 21),
            beat(126, Socket.LINDVER, "wandering_soul", 3.2, "silver_bloom", SPECTRAL, .5, 0, 14)
    };
    private static final Beat[] REBIRTH = {
            beat(18, Socket.LINDVER, "wandering_soul", 2.2, "invocation_exhale", SPECTRAL, .53, 0, 28),
            beat(60, Socket.CHEST, "noise_dissolve", 2.3, null, ROYAL, .68, 0, 37),
            beat(100, Socket.CHEST, "energy_impact", 1.7, "silver_bloom", GOLD, .63, 0, 26),
            beat(160, Socket.CHEST, null, 1, "sovereign_lock", GOLD, .67, .13, 18),
            beat(220, null, "crystal_debris", 4, null, ROYAL, .62, .18, 26),
            beat(ShenronPhase5Rules.RELEASE, null, "pulse_shockwave", ShenronPhase5Rules.WAVE_RADIUS,
                    null, GOLD, 1, .65, 20)
    };
    private static final Beat[] RAGE_BEATS = {
            beat(1, Socket.CHEST, "energy_impact", 3, "rage_overload", RAGE, .83, .28, 21),
            beat(32, null, "pulse_shockwave", 8.5, null, RAGE, .6, 0, 26),
            beat(880, Socket.CHEST, "crystal_debris", 2.3, "death_glass", RAGE, .55, 0, 20)
    };
    private static final Beat[] DEATH = {
            beat(ShenronDeathCinematic.TREMBLE, Socket.CHEST, "energy_impact", 1.2, "death_glass", SILVER, .52, .18, 23),
            beat(ShenronDeathCinematic.SWORD, null, null, 1, "covenant_iron", SILVER, .64, 0, 25),
            beat(ShenronDeathCinematic.ECHOES, Socket.CHEST, "wandering_soul", 4.5, "invocation_exhale", SILVER, .56, 0, 35),
            beat(ShenronDeathCinematic.FAREWELL, Socket.CHEST, "crystal_debris", 4, "death_glass", ROYAL, .49, 0, 30),
            beat(ShenronDeathCinematic.LAST_HEARTBEAT, Socket.CHEST, "energy_impact", 1.35, "sovereign_lock", GOLD, .59, .16, 12),
            beat(291, null, "shenron/ending_wave", 32, null, ROYAL, .57, 0, 35),
            beat(ShenronDeathCinematic.RELEASE, null, "shenron/ending_wave", 32, "sovereign_release", SILVER, .89, 0, 35),
            beat(ShenronDeathCinematic.DISSOLVE, Socket.CHEST, "noise_dissolve", 5, "death_departure", SILVER, .71, 0, 48),
            beat(ShenronDeathCinematic.END, null, "wandering_soul", 5, null, GOLD, .35, 0, 23)
    };
    private static final Beat[] ASCENT = {
            beat(10, Socket.CHEST, "energy_impact", 2, "death_glass", VOID, .63, 0, 22),
            beat(350, Socket.CHEST, "noise_dissolve", 3, "death_departure", SILVER, .63, 0, 35)
    };
    private static final Beat[] CHARGE = {
            beat(6, Socket.CHEST, "energy_impact", 1.5, "abyss_compression", VOID, .6, 0, 26)
    };

    private static final class Track {
        final Id id;
        final long cast;
        final EnumMap<Socket, Pose> bones = new EnumMap<>(Socket.class);
        final Map<Integer, Armor> armor = new HashMap<>();
        final Map<Integer, VfxDirector.Key> keys = new HashMap<>();
        final ArrayDeque<Audible> cues = new ArrayDeque<>();
        Frame frame;
        int reached = -1;
        long seen;
        Vec3 oldSite, site;
        long siteChanged;

        Track(Frame frame, long now) {
            id = frame.id();
            cast = frame.start() ^ Long.rotateLeft(id.scene().ordinal() + 1L, 54);
            seen = now;
            this.frame = frame;
        }

        long soundOwner() { return cast ^ id.owner().getMostSignificantBits() ^ id.owner().getLeastSignificantBits(); }
    }

    private static final Map<Id, Track> tracks = new HashMap<>();
    private static ClientLevel world;
    private static long generation;

    private ShenronCinematicVfx() {}

    static void tick(ClientLevel level) {
        world = level;
        long now = level.getGameTime();
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        var covenant = CovenantPacket.scene(level);
        if (covenant != null && CovenantTimeline.visibleFrom(covenant.altarLayout(), camera)) {
            int age = (int) (now - covenant.start());
            if (age >= 0 && age < CovenantTimeline.END) {
                Vec3 altar = AltarEncounter.anchor();
                var boss = level.getEntitiesOfClass(ShenronBossEntity.class,
                        CovenantTimeline.CAGE_BOUNDS.inflate(12), entity -> covenant.id().equals(entity.getUUID()))
                        .stream().findFirst().orElse(null);
                Vec3 body = altar.add(boss == null ? new Vec3(0, CovenantTimeline.descent(age), 0)
                        : CovenantTimeline.arrivalOffset(age, boss.yBodyRot));
                update(level, new Frame(new Id(covenant.id(), Scene.COVENANT), boss, altar, body, altar, covenant.altarLayout(), age, covenant.start()));
            }
        }

        var ending = ShenronMusicPacket.lastCovenant(level);
        if (ending == null) ending = ShenronMusicPacket.deathAfterglow(level);
        UUID endingOwner = null;
        if (ending != null && ending.packet().deathScene() != null) {
            var data = ending.packet().deathScene();
            endingOwner = ending.packet().bossId();
            int age = ending.packet().elapsed() == ShenronDeathCinematic.END
                    ? ShenronDeathCinematic.END + (int) ShenronMusicPacket.afterglowAge(level, ending) : ending.ticks(now);
            if (data.origin().distanceToSqr(camera) < 144 * 144) {
                long start = data.startTick() == Long.MIN_VALUE ? ending.receivedAt() - ending.packet().elapsed() : data.startTick();
                Vec3 stage = data.layout() == 0 ? data.origin() : AltarEncounter.anchor();
                update(level, new Frame(new Id(endingOwner, Scene.DEATH), null,
                        data.origin(), data.body(age), stage, data.layout(), age, start));
            }
        }

        var candidates = level.getEntitiesOfClass(ShenronBossEntity.class, new AABB(camera, camera).inflate(116),
                boss -> !boss.isRemoved() && !boss.isShadowClone() && !boss.isInvisible() && scene(boss) != null);
        candidates.sort(Comparator.comparingDouble(boss -> boss.distanceToSqr(camera)));
        int visible = 0;
        for (var boss : candidates) {
            if (boss.getUUID().equals(endingOwner) || boss.isCovenantSummoning()) continue;
            if (visible++ == 3) break;
            Scene scene = scene(boss);
            int age = age(boss, scene);
            Id id = new Id(boss.getUUID(), scene);
            Track track = tracks.get(id);
            long start = track == null ? now - age : track.frame.start();
            Vec3 ground = switch (scene) {
                case DEATH, ASCENT -> boss.deathOrigin();
                case REBIRTH -> boss.getRebirthAnchor();
                default -> new Vec3(boss.getX(), boss.getBoundingBox().minY, boss.getZ());
            };
            if (ground == null) ground = boss.position();
            int layout = scene == Scene.DEATH ? boss.altarLayout() : 0;
            Vec3 stage = layout == 0 ? ground : AltarEncounter.anchor();
            update(level, new Frame(id, boss, ground, boss.position(), stage, layout, age, start));
        }

        for (var tail : com.bich.shenron.combat.SilverAwakeningReceipt.tails(level)) {
            if (tail.tick() <= now && tail.origin().distanceToSqr(camera) <= 96 * 96)
                CombatVfxReceipts.play(level, "shared/pulse_shockwave", tail.owner(), tail.tick(), 200, tail.tick(),
                        8, tail.origin(), null, 10, SILVER, .54);
        }
        tracks.values().removeIf(track -> {
            if (track.seen == now) return false;
            stop(track);
            return true;
        });
    }

    private static Scene scene(ShenronBossEntity boss) {
        if (boss.isDeathCinematic()) return boss.isLastCovenant() ? Scene.DEATH : Scene.ASCENT;
        if (boss.isDeathCharging()) return Scene.CHARGE;
        if (boss.isDeathLanding() || !boss.isAlive()) return null;
        if (boss.canRenderRebirth()) return Scene.REBIRTH;
        if (boss.isPhaseFourSummoning()) return Scene.INVOCATION;
        if (boss.isPhase3Awakening()) return Scene.ABYSSAL;
        if (boss.isSilverAwakening()) return Scene.SILVER;
        return boss.isFinalRage() ? Scene.RAGE : null;
    }

    private static int age(ShenronBossEntity boss, Scene scene) {
        return switch (scene) {
            case DEATH, ASCENT -> boss.getDeathCinematicTicks();
            case CHARGE -> boss.getDeathChargeTicks();
            case RAGE -> Math.min(RealityRules.RAGE_TICKS, boss.getFinalRageTicks());
            case INVOCATION -> {
                int elapsed = (int) boss.getCinematicTicks(0);
                yield boss.getInvocationBody() == null ? Math.min(100, elapsed) : elapsed;
            }
            default -> (int) boss.getCinematicTicks(0);
        };
    }

    private static void update(ClientLevel level, Frame next) {
        if (next.id().scene().timeline.phase(next.age()) == VfxTimeline.Phase.CLEANUP) return;
        Track track = tracks.get(next.id());
        if (track == null || next.start() != track.frame.start()) {
            if (track != null) stop(track);
            track = new Track(next, level.getGameTime());
            tracks.put(next.id(), track);
        }
        track.seen = level.getGameTime();
        track.frame = next;
        if (next.age() > track.reached) {
            for (Beat beat : beats(next.id().scene())) {
                // A blocked invocation waits for the exact linked body before firing its arrival.
                if (beat.tick() == 100 && next.id().scene() == Scene.INVOCATION
                        && !linked(next.boss())) break;
                if (currentCue(track.reached, next.age(), beat.tick()))
                    fire(level, track, beat);
            }
            if (next.id().scene() != Scene.INVOCATION || next.age() != 100 || linked(next.boss()))
                track.reached = next.age();
            else track.reached = Math.max(track.reached, 99);
        }
        layers(level, track);
    }

    static boolean currentCue(int reached, int now, int mark) {
        return mark > reached && now >= mark && now - mark <= 2;
    }

    private static boolean linked(ShenronBossEntity boss) {
        return !boss.isInvocationPaused() && boss.getInvocationBody() != null;
    }

    private static Beat beat(int tick, Socket socket, String effect, double radius, String sound,
                             int tint, double gain, double shake, int duration) {
        return new Beat(tick, socket, effect, radius, sound, tint, gain, shake, duration);
    }

    private static Beat[] beats(Scene scene) {
        return switch (scene) {
            case COVENANT -> COVENANT;
            case SILVER -> SILVER_BEATS;
            case ABYSSAL -> ABYSS_BEATS;
            case INVOCATION -> INVOCATION;
            case REBIRTH -> REBIRTH;
            case RAGE -> RAGE_BEATS;
            case DEATH -> DEATH;
            case ASCENT -> ASCENT;
            case CHARGE -> CHARGE;
        };
    }

    private static void fire(ClientLevel level, Track track, Beat beat) {
        Vec3 point = beat.socket() == null ? track.frame.ground().add(0, .055, 0) : point(track, beat.socket());
        if (track.id.scene() == Scene.COVENANT) {
            if (beat.tick() == CovenantTimeline.RIFT || beat.tick() == CovenantTimeline.SWORD_DROP)
                point = track.frame.ground().add(CovenantTimeline.PORTAL_CENTER);
            else if (beat.tick() == CovenantTimeline.LAND) point = track.frame.body().add(0, .05, 0);
        }
        double power = calm() ? beat.gain() * .68 : beat.gain();
        if (beat.effect() != null) {
            double radius = beat.radius();
            if (beat.effect().equals("shenron/ending_wave")) {
                double arena = ShenronSovereignDeathRenderer.radius(track.frame.layout());
                if (beat.tick() == ShenronDeathCinematic.RELEASE)
                    arena += track.frame.ground().subtract(track.frame.stage()).horizontalDistance();
                else point = track.frame.stage().add(0, .08, 0);
                radius = arena * .5; // This authored preset expands to twice its base size.
            }
            CombatVfxReceipts.play(level, key(track, 128 + beat.tick(), preset(beat.effect())),
                    level.getGameTime() - (track.frame.age() - beat.tick()), beat.duration(),
                    point, null, radius, beat.tint(), power, false);
        }
        if (beat.sound() != null) track.cues.addLast(new Audible(beat, point));
        if (beat.shake() > 0 && !calm() && ShenronVisualBudget.allowShake())
            ShenronDeathCameraShake.register(level, point, Math.min(beat.duration(), 22), 0,
                    (float) Math.clamp(beat.radius() * 2, 7, 48), (float) beat.shake(),
                    () -> world == level && tracks.get(track.id) == track);
    }

    static void audio(ClientLevel level) {
        if (level != world) return;
        for (Track track : tracks.values()) {
            Scene scene = track.id.scene();
            var bus = scene == Scene.RAGE ? SpatialSoundController.Bus.COMBAT : SpatialSoundController.Bus.RITUAL;
            while (!track.cues.isEmpty()) {
                Audible cue = track.cues.removeFirst();
                SpatialSoundController.one(track.soundOwner(), "cinematic." + cue.beat().sound(),
                        cue.point(), cue.beat().gain(), 1, 96, bus, SpatialSoundController.Priority.IMPACT, 1);
            }
            int t = track.frame.age();
            double gain = switch (scene) {
                case COVENANT -> .45 * envelope(t, 78, 152, 431, 490);
                case SILVER -> .28 * envelope(t, 10, 78, 157, 198);
                case ABYSSAL -> .46 * envelope(t, 10, 130, 327, 344);
                case INVOCATION -> .35 * envelope(t, 14, 55, 107, 138);
                case REBIRTH -> .45 * envelope(t, 67, 145, 350, 378);
                case RAGE -> .52 * envelope(t, 0, 30, 870, RealityRules.RAGE_TICKS);
                case DEATH -> .32 * envelope(t, 18, 110, 505, ShenronDeathCinematic.SILENCE);
                case ASCENT -> .26 * envelope(t, 1, 38, 324, 385);
                case CHARGE -> .32 * ramp(t, 0, 23);
            };
            if (gain > .012) SpatialSoundController.loop(track.soundOwner(),
                    scene == Scene.RAGE ? "cinematic.rage_bed" : "cinematic.ritual_pressure",
                    point(track, Socket.CHEST), gain, scene == Scene.RAGE ? 1 + .08 * playback(track) : .85,
                    82, bus, SpatialSoundController.Priority.AMBIENCE);
        }
    }

    private static void layers(ClientLevel level, Track track) {
        var frame = track.frame;
        int t = frame.age();
        Vec3 center = frame.ground(), heart = point(track, Socket.CHEST);
        switch (track.id.scene()) {
            case COVENANT -> {
                Vec3 portal = center.add(CovenantTimeline.PORTAL_CENTER);
                double aperture = envelope(t, CovenantTimeline.RIFT, 231, CovenantTimeline.EMERGE + 22, CovenantTimeline.LAND);
                put(level, track, 0, "shenron/covenant_aperture", portal, null, 2 + 7.5 * aperture, VOID, aperture);
                put(level, track, 5, "soft_fog", portal.add(0, 4, 0), null, 13, ABYSS,
                        .58 * envelope(t, CovenantTimeline.SKY, 187, 342, CovenantTimeline.RESTORE));
                double fall = envelope(t, CovenantTimeline.SWORD_DROP, 262, CovenantTimeline.SWORD_IMPACT, 318);
                Vec3 tip = center.add(0, CovenantTimeline.swordTipHeight(t), 0);
                put(level, track, 1, "energy_beam", portal, tip, 1.2, SILVER, fall * .63);
                double entry = envelope(t, CovenantTimeline.EMERGE, 334, 365, CovenantTimeline.LAND);
                put(level, track, 2, "noise_dissolve", heart, null, 2.7, VOID, entry * .71);
                put(level, track, 3, "energy_beam", portal, heart, .75, ROYAL, entry * .65);
                double reveal = envelope(t, CovenantTimeline.GRIP_ALIGN, CovenantTimeline.GRIP, CovenantTimeline.LOOK, CovenantTimeline.END);
                put(level, track, 4, "plasma_core", point(track, Socket.RIGHT), null, .65, ROYAL, reveal * .77);
                light(track, portal, VOID, .63 * aperture, 8);
                light(track, heart, ROYAL, reveal * .7, 5);
            }
            case SILVER -> {
                double strength = envelope(t, 3, 79, 184, 200);
                put(level, track, 0, "energy_core", heart, null, .38 + strength * .64, SILVER,
                        strength * (.65 + .22 * Math.sin(t * .2)));
                arms(level, track, SILVER, .47 * envelope(t, 38, 94, 172, 198));
                put(level, track, 3, "wandering_soul", frame.body().add(0, .85, 0), null, 2.8, SILVER,
                        .66 * envelope(t, 118, 164, 188, 200));
                light(track, heart, SILVER, .68 * strength, 5);
            }
            case ABYSSAL -> {
                double charge = envelope(t, 10, 265, 323, 345), reveal = envelope(t, 358, 368, 391, 400);
                put(level, track, 0, "plasma_core", heart, null, .6 + charge * 1.2 + reveal * .38, VOID,
                        charge * .82 + reveal * .58);
                put(level, track, 1, "gravity_well", center.add(0, .2, 0), null, 6.8, ABYSS, charge * .62);
                put(level, track, 2, "energy_beam", center.add(0, .12, 0), heart, .63, VOID, charge * .46);
                put(level, track, 3, "wandering_soul", frame.body(), null, 4, VOID, reveal * .78);
                light(track, heart, VOID, charge * .59 + reveal * .57, 7);
            }
            case INVOCATION -> invocation(level, track, heart, t);
            case REBIRTH -> rebirth(level, track, heart, t);
            case RAGE -> {
                double live = envelope(t, 0, 28, 870, RealityRules.RAGE_TICKS);
                double rate = playback(track);
                put(level, track, 0, "shenron/final_rage", heart, null, .86 + .16 * Math.sin(t * .31), RAGE,
                        live * (.63 + .14 * Math.sin(t * .35)));
                put(level, track, 1, "energy_trail", point(track, Socket.RIGHT), null, .72, RAGE, live * (.27 + .17 * rate));
                put(level, track, 2, "energy_trail", point(track, Socket.LEFT), null, .58, 0x952d85, live * (.24 + .14 * rate));
                put(level, track, 3, "wandering_soul", frame.body().add(0, .35, 0), null, 2.6, RAGE, live * .41);
                light(track, heart, RAGE, live * .64, 4.5);
            }
            case DEATH -> death(level, track, heart, t);
            case ASCENT, CHARGE -> {
                boolean charge = track.id.scene() == Scene.CHARGE;
                double power = charge ? ramp(t, 0, 30) : envelope(t, 0, 24, 325, 395);
                put(level, track, 0, "plasma_core", heart, null, .74, VOID, power * .68);
                put(level, track, 1, "wandering_soul", frame.body(), null, 2.7, SILVER,
                        charge ? 0 : .52 * envelope(t, 122, 245, 360, 400));
                if (!charge) put(level, track, 2, "shenron/death_shards", heart, null,
                        1 + 7 * ramp(t, 300, 400), SILVER, .72 * envelope(t, 300, 322, 366, 400));
                light(track, heart, VOID, power * .53, 4);
            }
        }
    }

    private static void invocation(ClientLevel level, Track track, Vec3 heart, int t) {
        var boss = track.frame.boss();
        var body = boss.getInvocationBody();
        var ground = boss.getInvocationGround();
        Vec3 site = ground == null ? null : Vec3.atBottomCenterOf(ground);
        if (site == null && body != null) site = body.position();
        if (!java.util.Objects.equals(site, track.site)) {
            track.oldSite = track.site;
            track.site = site;
            track.siteChanged = level.getGameTime();
        }
        double fade = ramp(level.getGameTime() - track.siteChanged, 0, 6);
        double glow = envelope(t, 20, 44, 125, 140);
        aperture(level, track, 0, site, glow * fade);
        aperture(level, track, 1, track.oldSite, glow * (1 - fade));
        Vec3 hand = point(track, Socket.RIGHT);
        Vec3 endpoint = body == null ? (site == null ? null : site.add(0, 1.6, 0)) : point(track, Socket.LINDVER);
        if (endpoint != null)
            put(level, track, 2, "energy_beam", hand, endpoint, .26, SPECTRAL, .69 * envelope(t, 39, 67, 118, 138));
        put(level, track, 3, "energy_core", hand, null, .35, SILVER, .64 * glow);
        if (linked(boss) && t >= 100)
            put(level, track, 4, "noise_dissolve", point(track, Socket.LINDVER), null, 3.8, SPECTRAL,
                    .72 * envelope(t, 99, 109, 119, 140));
        light(track, heart, SPECTRAL, .42 * glow, 4.5);
    }

    private static void aperture(ClientLevel level, Track track, int slot, Vec3 site, double gain) {
        if (site == null) return;
        Vec3 aperture = site.add(0, .32, 0);
        put(level, track, slot, "dimensional_rift", aperture, aperture.add(UP), 2.55, SPECTRAL, gain * .66);
    }

    private static void rebirth(ClientLevel level, Track track, Vec3 heart, int t) {
        double farewell = envelope(t, 0, 15, 40, 60), form = envelope(t, 59, 75, 90, 104);
        double core = envelope(t, 93, 135, 371, 400), compression = ramp(t, 300, 380);
        Vec3 soul = point(track, Socket.LINDVER), ground = track.frame.ground();
        double release = envelope(t, 379, 384, 390, 400);
        put(level, track, 0, "energy_beam", soul, heart, .5, SPECTRAL,
                .66 * envelope(t, 0, 17, 82, 102));
        put(level, track, 5, "noise_dissolve", soul, null, 3.1, SPECTRAL, farewell * .59);
        put(level, track, 1, "noise_dissolve", heart, null, 2.7, ROYAL, form * .82);
        put(level, track, 2, "plasma_core", heart, null, .68 + .6 * core - .42 * compression, GOLD,
                core * (.58 + .36 * compression));
        put(level, track, 3, "energy_beam", ground.add(0, .13, 0), heart, .56, ROYAL,
                .8 * envelope(t, 220, 253, 355, 380));
        put(level, track, 4, "wandering_soul", track.frame.body(), null, 3.5, ROYAL, .92 * release);
        put(level, track, 6, "shenron/sovereign_glyph", ground.add(0, .08, 0), null,
                1 + 5 * (1 - compression), GOLD, .62 * envelope(t, 159, 220, 369, 393));
        double heartbeat = 0;
        for (int i = 0; i < 3; i++) {
            int marker = com.bich.shenron.combat.ShenronPhase5Ritual.heartbeatTick(i);
            heartbeat = Math.max(heartbeat, envelope(t, marker - 2, marker, marker + 2, marker + 19));
        }
        put(level, track, 7, "energy_core", heart, null, 1.1, GOLD, .48 * heartbeat);
        armorLayers(level, track, GOLD);
        light(track, heart, GOLD, core * .6 + release * .38, 7.5);
    }

    private static void death(ClientLevel level, Track track, Vec3 heart, int t) {
        double fracture = envelope(t, 9, 80, 515, ShenronDeathCinematic.SILENCE);
        double release = envelope(t, ShenronDeathCinematic.RELEASE - 1, 576, 588, ShenronDeathCinematic.DISSOLVE);
        double dissolve = envelope(t, ShenronDeathCinematic.DISSOLVE - 1, 626, 650, ShenronDeathCinematic.END);
        put(level, track, 0, "plasma_core", heart, null, .38 + .62 * fracture, SILVER,
                fracture * (.55 + .18 * Math.sin(t * .37)));
        put(level, track, 1, "energy_beam", track.frame.ground().add(0, .12, 0), heart.add(0, 42, 0),
                1.7, SILVER, release * .84);
        put(level, track, 2, "wandering_soul", heart, null, 5.3, SILVER, dissolve * .75);
        put(level, track, 3, "soft_fog", track.frame.ground().add(0, .4, 0), null, 9.5, ROYAL,
                .42 * envelope(t, 620, 660, 699, ShenronDeathCinematic.END + ShenronDeathCinematic.AFTERGLOW));
        Vec3 aperture = track.frame.stage().add(0, CovenantStormRenderer.DEATH_RIFT_HEIGHT, 0);
        double open = ShenronDeathCinematic.rift(t);
        put(level, track, 4, "shenron/covenant_aperture", aperture, null, 8.2, ROYAL, .79 * open);
        put(level, track, 5, "energy_beam", track.frame.ground(), aperture, .43, SILVER,
                .57 * envelope(t, ShenronDeathCinematic.SWORD, 211, 283, ShenronDeathCinematic.ECHOES));
        put(level, track, 6, "shenron/death_shards", heart, null,
                1 + 4 * (1 - ramp(t, ShenronDeathCinematic.SILENCE, ShenronDeathCinematic.RELEASE)),
                SILVER, .68 * envelope(t, 449, 484, 538, ShenronDeathCinematic.RELEASE));
        armorLayers(level, track, SILVER);
        light(track, heart, SILVER, .57 * fracture + .73 * release, 7);
    }

    private static void arms(ClientLevel level, Track track, int tint, double gain) {
        put(level, track, 1, "energy_trail", point(track, Socket.RIGHT), null, .58, tint, gain);
        put(level, track, 2, "energy_trail", point(track, Socket.LEFT), null, .58, tint, gain);
    }

    private static void armorLayers(ClientLevel level, Track track, int tint) {
        if (Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceToSqr(track.frame.body()) > 36 * 36)
            return;
        track.armor.values().removeIf(pose -> track.seen - pose.tick() > 2);
        track.armor.forEach((slot, pose) -> put(level, track, 16 + slot, "noise_dissolve",
                pose.point(), null, .56, tint, pose.gain()));
    }

    private static void put(ClientLevel level, Track track, int slot, String preset, Vec3 point, Vec3 end,
                            double radius, int tint, double amount) {
        if (amount <= .015 || !SharedVfx.finite(point) || end != null && point.distanceToSqr(end) < .01) return;
        CombatVfxReceipts.sustain(level, key(track, slot, preset(preset)), new VfxAttachment.World(point),
                end, radius, tint, calm() ? amount * .68 : amount,
                preset.endsWith("aperture") && !calm() && CovenantClientConfig.REALITY_DISTORTION.get());
    }

    private static String preset(String name) {
        return name.indexOf('/') >= 0 ? name : "shared/" + name;
    }

    private static VfxDirector.Key key(Track track, int slot, String path) {
        return track.keys.computeIfAbsent(slot, ignored -> CombatVfxReceipts.key(path, track.id.owner(), track.cast, slot));
    }

    public static boolean captures(ShenronBossEntity boss) {
        return boss.level() == world && !boss.isShadowClone() && !boss.isInvisible()
                && (boss.isCovenantSummoning() || scene(boss) != null);
    }

    public static long generation() { return generation; }

    public static void bone(ShenronBossEntity boss, Socket socket, Vec3 point) {
        if (boss.level() != world || world == null || !CinematicRenderPipeline.mainView() || !SharedVfx.finite(point)) return;
        if (boss.isCovenantSummoning()) {
            capture(tracks.get(new Id(boss.getUUID(), Scene.COVENANT)), socket, point);
            return;
        }
        Scene scene = scene(boss);
        if (scene != null) capture(tracks.get(new Id(boss.getUUID(), scene)), socket, point);
    }

    private static void capture(Track track, Socket socket, Vec3 point) {
        if (track != null) track.bones.put(socket, new Pose(point, world.getGameTime()));
    }

    public static void armor(ShenronBossEntity boss, int slot, Vec3 point, double gain) {
        if (boss.level() != world || world == null || !CinematicRenderPipeline.mainView()
                || !SharedVfx.finite(point) || slot < 0 || slot >= 12 || gain <= 0) return;
        Scene scene = scene(boss);
        if (scene != Scene.REBIRTH && scene != Scene.DEATH) return;
        Track track = tracks.get(new Id(boss.getUUID(), scene));
        if (track != null) track.armor.put(slot, new Armor(point, gain, world.getGameTime()));
    }

    private static Vec3 point(Track track, Socket socket) {
        Pose pose = track.bones.get(socket);
        if (pose != null && track.seen - pose.tick() <= 2) return pose.point();
        var frame = track.frame;
        var boss = frame.boss();
        double scale = boss == null ? 1 : boss.getScale();
        if (socket == Socket.LINDVER && boss != null) {
            var body = boss.getInvocationBody();
            if (track.id.scene() == Scene.INVOCATION && body != null) return body.position().add(0, body.getBbHeight() * .61, 0);
            if (track.id.scene() == Scene.REBIRTH) return boss.getRebirthSoulOrigin(0).add(0, .9, 0);
        }
        if (socket == Socket.CHEST || socket == Socket.LINDVER) return frame.body().add(0, 1.52 * scale, 0);
        double side = socket == Socket.RIGHT ? -.57 : .57;
        Vec3 offset = new Vec3(side * scale, 1.12 * scale, -.35 * scale);
        return frame.body().add(offset.yRot((float) Math.toRadians(boss == null ? 0 : -boss.yBodyRot)));
    }

    private static double playback(Track track) {
        return Math.clamp(track.frame.boss().getCombatPlaybackRate() / RealityRules.RAGE_PLAYBACK, .33, 1);
    }

    private static double ramp(double t, double start, double end) {
        return Math.clamp((t - start) / (end - start), 0, 1);
    }

    private static boolean calm() {
        return CinematicMaterials.reduced() || CovenantClientConfig.REALITY_REDUCED_FLASH.get();
    }

    private static void light(Track track, Vec3 at, int tint, double intensity, double radius) {
        if (intensity > .015) CinematicLights.cinematic(track, "cinematic", at, tint, intensity, radius);
    }

    static void fog(ViewportEvent.ComputeFogColor event) {
        if (Minecraft.getInstance().level != world || world == null || !CinematicRenderPipeline.primaryCamera()
                || event.getCamera().getFluidInCamera() != net.minecraft.world.level.material.FogType.NONE) return;
        if (event.getCamera().getEntity() instanceof net.minecraft.world.entity.LivingEntity viewer
                && (viewer.hasEffect(net.minecraft.world.effect.MobEffects.BLINDNESS)
                    || viewer.hasEffect(net.minecraft.world.effect.MobEffects.DARKNESS))) return;
        double shade = 0;
        for (Track track : tracks.values()) {
            if (track.id.scene() != Scene.ABYSSAL) continue;
            double age = track.frame.age() + event.getPartialTick();
            double distance = track.frame.body().distanceTo(event.getCamera().getPosition());
            shade = Math.max(shade, envelope(age, 18, 130, 345, 397) * (1 - ramp(distance, 12, 88)));
        }
        float weight = (float) (shade * (calm() ? .26 : .58));
        if (weight <= 0) return;
        event.setRed(Mth.lerp(weight, event.getRed(), .037F));
        event.setGreen(Mth.lerp(weight, event.getGreen(), .018F));
        event.setBlue(Mth.lerp(weight, event.getBlue(), .08F));
    }

    private static void stop(Track track) {
        if (world != null) for (VfxDirector.Key key : track.keys.values()) CombatVfxReceipts.stop(world, key);
        SpatialSoundController.silence(track.soundOwner());
        CinematicLights.stop(track);
    }

    static void clear(boolean retireEmitters) {
        for (Track track : tracks.values()) {
            if (retireEmitters) stop(track);
            else {
                SpatialSoundController.silence(track.soundOwner());
                CinematicLights.stop(track);
            }
        }
        tracks.clear();
        world = null;
        generation++;
    }
}

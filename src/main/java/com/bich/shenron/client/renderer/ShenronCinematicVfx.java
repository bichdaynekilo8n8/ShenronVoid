package com.bich.shenron.client.renderer;

import com.bich.shenron.client.event.ShenronDeathCameraShake;
import com.bich.shenron.combat.RealityRules;
import com.bich.shenron.combat.ShenronPhase5Rules;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.LindverEntity;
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
    public enum Socket { CHEST, RIGHT, LEFT, LINDVER, HEAD, BACK, RIGHT_SHOULDER, LEFT_SHOULDER }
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
    record Id(UUID owner, Scene scene) {}
    private record Pose(Vec3 point, long tick) {}
    record Armor(Vec3 point, double gain, long tick) {}
    private record Beat(int tick, Socket socket, String effect, double radius, String sound,
                        int tint, double gain, double shake, int duration) {}
    private record Audible(Beat beat, Vec3 point) {}
    private record PhaseAudible(ShenronPhaseProfile.Cue cue, Vec3 point) {}
    private record PhaseBurst(UUID owner, long cast, CombatBursts.Cue cue, int tick) {}
    record Atmosphere(double weight, float red, float green, float blue, double shock) {}
    static final Atmosphere CLEAR = new Atmosphere(0, 0, 0, 0, 0);
    record Frame(Id id, ShenronBossEntity boss, Vec3 ground, Vec3 body, Vec3 stage, int layout, int age, long start) {}
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final int SILVER = 0xdde8ff, VOID = 0x9771ee, ABYSS = 0x6443be;
    private static final int GOLD = 0xe4ae6d, ROYAL = 0xba87f9;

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

    static final class Track {
        final Id id;
        final long cast;
        final EnumMap<Socket, Pose> bones = new EnumMap<>(Socket.class);
        final Map<Integer, Armor> armor = new HashMap<>();
        final Map<Integer, VfxDirector.Key> keys = new HashMap<>();
        final ArrayDeque<Audible> cues = new ArrayDeque<>();
        final ArrayDeque<PhaseAudible> phaseCues = new ArrayDeque<>();
        final Map<PhaseBurst, Long> bursts = new HashMap<>();
        Vec3 floor;
        long completedAt = Long.MIN_VALUE;
        boolean hush;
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

        double visualAge(float partial) {
            if (completedAt != Long.MIN_VALUE) return frame.age() + partial;
            return id.scene() == Scene.RAGE ? Math.min(RealityRules.RAGE_TICKS, frame.age() + partial)
                    : frame.boss() == null ? frame.age() + partial : frame.boss().getCinematicTicks(partial);
        }

        Vec3 terrain() { return floor == null ? frame.ground() : floor; }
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
            long start = switch (scene) {
                case INVOCATION -> boss.getInvocationGeneration().getLeastSignificantBits();
                case RAGE -> boss.getFinalRageStart();
                default -> track == null ? now - age : track.frame.start();
            };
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

        tracks.values().removeIf(track -> {
            if (track.seen == now || invocationTail(track, level, now)) return false;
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
                int elapsed = boss.getCinematicElapsed();
                yield boss.getInvocationBody() == null ? Math.min(100, elapsed) : elapsed;
            }
            default -> boss.getCinematicElapsed();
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
        var profile = ShenronPhaseProfile.of(next.id().scene());
        if (profile != null) {
            phaseTick(level, track, profile);
            return;
        }
        if (next.age() > track.reached) {
            for (Beat beat : beats(next.id().scene())) {
                if (currentCue(track.reached, next.age(), beat.tick()))
                    fire(level, track, beat);
            }
            track.reached = next.age();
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
            case SILVER, ABYSSAL, INVOCATION, REBIRTH, RAGE -> throw new IllegalArgumentException("Transition profile");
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
            var profile = ShenronPhaseProfile.of(scene);
            if (profile != null) {
                phaseAudio(track, profile);
                continue;
            }
            var bus = scene == Scene.RAGE ? SpatialSoundController.Bus.COMBAT : SpatialSoundController.Bus.RITUAL;
            while (!track.cues.isEmpty()) {
                Audible cue = track.cues.removeFirst();
                SpatialSoundController.one(track.soundOwner(), "cinematic." + cue.beat().sound(),
                        cue.point(), cue.beat().gain(), 1, 96, bus, SpatialSoundController.Priority.IMPACT, 1);
            }
            int t = track.frame.age();
            double gain = switch (scene) {
                case COVENANT -> .45 * envelope(t, 78, 152, 431, 490);
                case SILVER, ABYSSAL, INVOCATION, REBIRTH, RAGE -> 0;
                case DEATH -> .32 * envelope(t, 18, 110, 505, ShenronDeathCinematic.SILENCE);
                case ASCENT -> .26 * envelope(t, 1, 38, 324, 385);
                case CHARGE -> .32 * ramp(t, 0, 23);
            };
            if (gain > .012) SpatialSoundController.loop(track.soundOwner(),
                    "cinematic.ritual_pressure", point(track, Socket.CHEST), gain, .85,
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
            case SILVER, ABYSSAL, INVOCATION, REBIRTH, RAGE -> { }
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
                || !SharedVfx.finite(point) || slot < 0 || slot >= 12) return;
        Scene scene = scene(boss);
        if (scene != Scene.REBIRTH && (scene != Scene.DEATH || gain <= 0)) return;
        Track track = tracks.get(new Id(boss.getUUID(), scene));
        if (track != null) track.armor.put(slot, new Armor(point, gain, world.getGameTime()));
    }

    static Vec3 point(Track track, Socket socket) {
        Pose pose = track.bones.get(socket);
        if (pose != null && track.seen - pose.tick() <= 2) return pose.point();
        var frame = track.frame;
        var boss = frame.boss();
        double scale = boss == null ? 1 : boss.getScale();
        if (socket == Socket.LINDVER && boss != null) {
            var body = boss.getInvocationBody();
            if (track.id.scene() == Scene.INVOCATION) {
                if (body != null) return body.position().add(0, body.getBbHeight() * .61, 0);
                var ground = boss.getInvocationGround();
                if (ground != null) return Vec3.atBottomCenterOf(ground).add(0, 1.6, 0);
                if (track.site != null) return track.site.add(0, 1.6, 0);
            }
            if (track.id.scene() == Scene.REBIRTH) return boss.getRebirthSoulOrigin(0).add(0, .9, 0);
        }
        if (socket == Socket.CHEST || socket == Socket.LINDVER) return frame.body().add(0, 1.52 * scale, 0);
        if (socket == Socket.HEAD) return frame.body().add(0, 1.93 * scale, 0);
        double side = socket == Socket.RIGHT || socket == Socket.RIGHT_SHOULDER ? -.57 : .57;
        double height = socket == Socket.RIGHT || socket == Socket.LEFT ? 1.12 : 1.63;
        Vec3 offset = socket == Socket.BACK ? new Vec3(0, 1.53 * scale, .33 * scale)
                : new Vec3(side * scale, height * scale, -.35 * scale);
        return frame.body().add(offset.yRot((float) Math.toRadians(boss == null ? 0 : -boss.yBodyRot)));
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

    private static void phaseTick(ClientLevel level, Track track, ShenronPhaseProfile profile) {
        int t = track.frame.age();
        long now = level.getGameTime();
        Vec3 ground = track.frame.ground();
        if (track.floor == null || (profile == ShenronPhaseProfile.RAGE
                && track.floor.subtract(ground).horizontalDistanceSqr() > 2.25))
            track.floor = ShenronPhaseArt.floor(level, ground);
        if (profile == ShenronPhaseProfile.INVOCATION && track.completedAt == Long.MIN_VALUE) {
            var block = track.frame.boss().getInvocationGround();
            var body = track.frame.boss().getInvocationBody();
            Vec3 site = body != null ? body.position() : block == null ? null : Vec3.atBottomCenterOf(block);
            if (!java.util.Objects.equals(site, track.site)) {
                track.oldSite = track.site;
                track.site = site;
                track.siteChanged = now;
            }
        }
        if (track.reached < 0 && t > 2) track.reached = t;
        boolean blocked = profile == ShenronPhaseProfile.INVOCATION && t == 100 && !linked(track.frame.boss());
        for (var cue : profile.cues) {
            if (blocked && cue.tick() >= 100) continue;
            var at = cue.anchor() == null ? track.terrain() : point(track, cue.anchor());
            if (cue.sound() != null && currentCue(track.reached, t, cue.soundTick()))
                track.phaseCues.addLast(new PhaseAudible(cue, at));
            if (!currentCue(track.reached, t, cue.tick())) continue;
            if (cue.burst() > 0) phaseBurst(level, track, profile.burst, cue.tick(), at, UP);
            if (cue.shake() > 0 && !calm() && ShenronVisualBudget.allowShake())
                ShenronDeathCameraShake.register(level, at, 16, 0, 45, (float)cue.shake(),
                        () -> world == level && tracks.get(track.id) == track);
        }
        if (profile == ShenronPhaseProfile.REBIRTH) {
            track.armor.entrySet().removeIf(entry -> now - entry.getValue().tick() > 3);
            if (t > track.reached) track.armor.forEach((slot, pose) -> {
                int mark = 178 + slot * 4;
                if (currentCue(track.reached, t, mark)) phaseBurst(level, track, profile.mote, 2300 + mark, pose.point(), UP);
            });
        }
        track.bursts.values().removeIf(expires -> now >= expires);
        if (t > track.reached && !(profile == ShenronPhaseProfile.ABYSSAL && t >= 344 && t < 360)) {
            int interval = calm() ? 16 : 9;
            if ((t + track.frame.boss().getId()) % interval == 0) {
                Vec3 at = profile == ShenronPhaseProfile.RAGE ? point(track, Socket.BACK)
                        : profile == ShenronPhaseProfile.INVOCATION && track.site != null ? track.site.add(0, .32, 0)
                        : track.terrain().add(0, .32, 0);
                phaseBurst(level, track, profile.mote, 1000 + t, at, point(track, Socket.CHEST).subtract(at));
            }
            if (t > 40 && (profile == ShenronPhaseProfile.SILVER || profile == ShenronPhaseProfile.RAGE)) {
                PhotonSkillVfx.trail(level, new PhaseBurst(track.id.owner(), track.cast, profile.mote, -1), point(track, Socket.LEFT),
                        9, .24f, profile == ShenronPhaseProfile.SILVER ? "textures/vfx/transitions/silver_trail.png"
                                : "textures/vfx/transitions/rage_trail.png");
                PhotonSkillVfx.trail(level, new PhaseBurst(track.id.owner(), track.cast, profile.mote, -2), point(track, Socket.RIGHT),
                        9, .24f, profile == ShenronPhaseProfile.SILVER ? "textures/vfx/transitions/silver_trail.png"
                                : "textures/vfx/transitions/rage_trail.png");
            }
        }
        track.reached = Math.max(track.reached, blocked ? 99 : t);
        double power = profile.shade(t) * .48 + profile.shock(t) * .45;
        light(track, point(track, Socket.CHEST), profile.tint, power, profile == ShenronPhaseProfile.REBIRTH ? 10 : 5);
    }

    private static boolean invocationTail(Track track, ClientLevel level, long now) {
        if (track.id.scene() != Scene.INVOCATION || track.frame.boss().isRemoved() || track.site == null
                || track.frame.boss().getPhaseFourSummonTicks() < 140 || track.reached < 124) return false;
        if (track.completedAt == Long.MIN_VALUE) {
            if (now - track.seen > 3) return false;
            track.completedAt = now;
        }
        int age = 140 + (int)(now - track.completedAt);
        if (age >= 154) return false;
        var f = track.frame;
        track.frame = new Frame(f.id(), f.boss(), f.ground(), f.body(), f.stage(), f.layout(), age, f.start());
        track.seen = now;
        phaseTick(level, track, ShenronPhaseProfile.INVOCATION);
        return true;
    }

    private static void phaseBurst(ClientLevel level, Track track, CombatBursts.Cue cue, int mark, Vec3 at, Vec3 axis) {
        PhaseBurst key = new PhaseBurst(track.id.owner(), track.cast, cue, mark);
        if (CombatBursts.play(cue, key, mark, at, axis)) track.bursts.put(key, level.getGameTime() + 43);
    }

    private static void phaseAudio(Track track, ShenronPhaseProfile profile) {
        var bus = profile == ShenronPhaseProfile.RAGE ? SpatialSoundController.Bus.COMBAT : SpatialSoundController.Bus.RITUAL;
        int t = track.frame.age();
        if (profile == ShenronPhaseProfile.ABYSSAL && t >= 344 && t < 360 && !track.hush) {
            SpatialSoundController.silence(track.soundOwner());
            track.hush = true;
        }
        while (!track.phaseCues.isEmpty()) {
            var receipt = track.phaseCues.removeFirst();
            var cue = receipt.cue();
            SpatialSoundController.one(track.soundOwner(), "phase." + profile.audio + "." + cue.sound(), receipt.point(),
                    cue.gain(), 1, 96, bus, SpatialSoundController.Priority.IMPACT, 1);
        }
        double gain = .46 * ShenronPhaseProfile.window(t, profile.loopIn, profile.loopPeak, profile.loopFade, profile.loopEnd);
        if (gain > .012) {
            Vec3 origin = profile == ShenronPhaseProfile.RAGE ? point(track, Socket.CHEST) : track.terrain().add(0, .9, 0);
            SpatialSoundController.loop(track.soundOwner(), "phase." + profile.audio + ".bed",
                    origin, gain, 1, 86, bus, SpatialSoundController.Priority.AMBIENCE);
        }
    }

    static Iterable<Track> phaseTracks() { return tracks.values(); }

    public static ShenronBossEntity farewellOwner(LindverEntity lindver) {
        for (var track : tracks.values()) {
            if (track.id.scene() == Scene.REBIRTH && track.frame.boss().getRebirthBody() == lindver)
                return track.frame.boss();
        }
        return null;
    }

    public static float musicGain(UUID owner) {
        double duck = 1;
        for (var track : tracks.values()) {
            if (!track.id.owner().equals(owner)) continue;
            var profile = ShenronPhaseProfile.of(track.id.scene());
            if (profile == null) continue;
            int t = track.frame.age();
            double pulse = profile.shock(t);
            double attenuation = pulse > .002 ? Math.max(.25, 1 - 1.41 * pulse) : 1;
            duck = Math.min(duck, attenuation);
        }
        return (float)duck;
    }

    static Atmosphere atmosphere(Vec3 eye, float partial) {
        if (Minecraft.getInstance().level != world || world == null) return CLEAR;
        var result = CLEAR;
        for (Track track : tracks.values()) {
            var profile = ShenronPhaseProfile.of(track.id.scene());
            if (profile == null) continue;
            double age = track.visualAge(partial);
            double distance = track.terrain().distanceTo(eye);
            double span = 1 - ramp(distance, profile == ShenronPhaseProfile.REBIRTH ? 38 : 15,
                    profile == ShenronPhaseProfile.REBIRTH ? 79 : 83);
            double shade = profile.shade(age) * span;
            double shock = profile.shock(age) * span;
            if (shade > result.weight() || (result.weight() == 0 && shock > result.shock())) {
                int tint = profile.tint;
                result = new Atmosphere(shade, ((tint >>> 16) & 255) / 255F, ((tint >>> 8) & 255) / 255F,
                        (tint & 255) / 255F, Math.max(shock, result.shock()));
            } else if (shock > result.shock())
                result = new Atmosphere(result.weight(), result.red(), result.green(), result.blue(), shock);
        }
        return result;
    }

    static void fog(ViewportEvent.ComputeFogColor event) {
        if (!CinematicRenderPipeline.primaryCamera() || event.getCamera().getFluidInCamera() != net.minecraft.world.level.material.FogType.NONE)
            return;
        if (event.getCamera().getEntity() instanceof net.minecraft.world.entity.LivingEntity viewer
                && (viewer.hasEffect(net.minecraft.world.effect.MobEffects.BLINDNESS)
                    || viewer.hasEffect(net.minecraft.world.effect.MobEffects.DARKNESS))) return;
        var shade = atmosphere(event.getCamera().getPosition(), (float)event.getPartialTick());
        float weight = (float) (shade.weight() * (calm() ? .26 : .63));
        if (weight <= 0) return;
        event.setRed(Mth.lerp(weight, event.getRed(), .12F * shade.red()));
        event.setGreen(Mth.lerp(weight, event.getGreen(), .10F * shade.green()));
        event.setBlue(Mth.lerp(weight, event.getBlue(), .18F * shade.blue()));
    }

    private static void stop(Track track) {
        if (world != null) for (VfxDirector.Key key : track.keys.values()) CombatVfxReceipts.stop(world, key);
        track.bursts.keySet().forEach(key -> VfxDirector.stopBurst(key.cue(), key));
        var profile = ShenronPhaseProfile.of(track.id.scene());
        if (profile != null) {
            PhotonSkillVfx.stop(new PhaseBurst(track.id.owner(), track.cast, profile.mote, -1));
            PhotonSkillVfx.stop(new PhaseBurst(track.id.owner(), track.cast, profile.mote, -2));
            SpatialSoundController.cancel(track.soundOwner());
        } else SpatialSoundController.silence(track.soundOwner());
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

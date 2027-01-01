package com.bich.shenron.client.renderer;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.registry.ModItems;
import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.fracture.FracturePacket.Effect;
import com.bich.shenron.world.fracture.FractureTimeline;
import com.bich.shenron.world.fracture.FracturePacket.Kind;
import com.bich.shenron.world.fracture.PhenomenonRules;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import static com.bich.shenron.client.renderer.SpatialSoundController.Bus;
import static com.bich.shenron.client.renderer.SpatialSoundController.Priority;
import static com.bich.shenron.world.fracture.FractureField.*;
import static com.bich.shenron.world.fracture.FractureTimeline.*;

final class CatastropheVfx {
    private static final int[] RELIC_COLORS = {0x42c9b2, 0xd84b55, 0xb6a7ed};
    private record Column(Vec3 ground, Vec3 air) {}
    private record Spirit(FractureAssets.Rig rig, Vec3 pos, Vec3 heading, double scale, double alpha, int rgb, String action, double progress) {}

    final long seed;
    private final UUID owner;
    private final long voice;
    private final String preset;
    private final Flight[] flights;
    private final Vec3[][] channels;
    private final int[] strikeClocks;
    private final List<Column> columns = new ArrayList<>(6);
    private final List<Spirit> spirits = new ArrayList<>(8);
    Effect event;
    int age = -1;
    double gain;
    long seen;
    private ClientLevel level;
    private int previous, stage, detail, heardStrikes, nextColumns;
    private long heardContacts;

    CatastropheVfx(Effect event) {
        seed = event.phenomenon().seed();
        owner = new UUID(seed, Long.rotateLeft(event.started(), 29) ^ event.kind().ordinal() ^ 0x434154415354L);
        voice = seed ^ owner.getLeastSignificantBits();
        preset = event.kind() == Kind.RETURN ? "false_victory" : event.kind().name().toLowerCase(Locale.ROOT);
        var tracks = event.phenomenon().tracks();
        flights = flights(event.kind(), seed, tracks);
        channels = new Vec3[tracks.size()][];
        strikeClocks = new int[tracks.size()];
        Arrays.fill(strikeClocks, -1);
    }

    void tick(ClientLevel world, Effect snapshot, Vec3 eye, int now, int detail, double gain) {
        level = world;
        event = snapshot;
        seen = world.getGameTime();
        previous = age < 0 ? Math.max(-1, now - 3) : age;
        age = now;
        stage = PhenomenonRules.stage(event.energyMask());
        this.detail = detail;
        this.gain = gain;
        spirits.clear();

        Kind kind = event.kind();
        Vec3 at = event.origin();
        double phase = (double) age / event.duration();
        double mass = .78 + .19 * stage;
        switch (kind) {
            case CRACK -> {
                Vec3 seam = level.dimension() == Level.NETHER ? at.add(0, -.65, 0) : at.add(0, 10, 0);
                point(preset, 0, seam, 6 * mass, .64);
                motes(seam, 4 * mass, false);
            }
            case TREMOR -> tremor();
            case DISTORTION -> lease(preset, 0, at.add(0, 1.9, 0), null, 4.8 * mass, .67 + .22 * Math.sin(age * .12), true, null);
            case SKY_PULSE -> {
                if (level.dimension() == Level.NETHER) {
                    double shimmer = Math.max(FractureTimeline.pulse(age, 48), .68 * FractureTimeline.pulse(age, 100));
                    Vec3 ceiling = at.add(0, -.16, 0);
                    link("ceiling_pulse", 0, ceiling, ceiling.add(0, -.09, 0), 6 * mass, shimmer * .80);
                } else {
                    wave(preset, 0, at, 48, .75);
                    wave(preset, 1, at, 100, .46);
                }
            }
            case WHISPER, SOUL_ESCAPE, SHADOW_INVASION -> spirits(eye);
            case DUST, VOID_FOG, BLACK_RAIN, VOID_THUNDERSTORM -> weather(eye);
            case BLACK_SUN -> {
                if (mark(28) && open(level, eye)) sound("weight", at.add(0, 22, 0), .60, .81, Bus.ENVIRONMENT, Priority.AMBIENCE);
            }
            case RESONANCE -> resonance();
            case INFERNAL_ERUPTION, LAVA_REVERSAL, NETHER_CEILING_FRACTURE -> terrain();
            case HELLFIRE_STORM -> hellfire();
            case VOID_HEARTBEAT -> heartbeatWaves(eye, 1);
            case ABYSS_LIGHTNING -> {} // Render the authoritative strike lanes below.
            case VOID_SINGULARITY -> {
                double power = singularityScale(phase);
                point(preset, 0, at, CORE_RADIUS * power * mass, .92);
                lease("distortion", 7, at, null, 6.2 * power * mass, .25 * power, true, null);
                motes(at, (7 + stage * 2) * power, true);
            }
            case DRAGON_AFTERIMAGE -> {
                Vec3 body = dragonPoint(at, phase);
                double alpha = smooth(phase, 0, .19) * (1 - smooth(phase, .70, 1));
                spirit(FractureAssets.DRAGON, body, dragonPoint(at, phase + .014).subtract(body), mass * 1.55, alpha * .86, 0xc3b2ee);
                point(preset, 0, body, 2.5 * mass, alpha * .70);
            }
            case ABYSSAL_WATCHER -> {
                var tracks = event.phenomenon().tracks();
                Vec3 target = tracks.isEmpty() ? eye : tracks.getFirst().to();
                point(preset, 0, at.add(0, .65, 0), 2.4 * mass, .77);
                spirit(FractureAssets.WATCHER, at, target.subtract(at), 2.1 * mass, .83, 0xc9afff);
            }
            case REALITY_COLLAPSE -> {
                double power = collapseGravity(phase);
                lease(preset, 0, at.add(0, 9, 0), null, (8 + stage * 4) * (.45 + power), .81, true, null);
                motes(at.add(0, 9, 0), 13 * mass, true);
                heartbeatWaves(eye, .78);
            }
            case RETURN -> returns(eye);
            default -> {}
        }
        if (strikeEvent(kind)) strikes(eye);
        if (flights.length > 0 || !event.phenomenon().contacts().isEmpty()) debris(eye);
        if (kind != Kind.RETURN && kind != Kind.BLACK_SUN && kind != Kind.RESONANCE && mark(25)) {
            String cue = switch (kind) {
                case CRACK, NETHER_CEILING_FRACTURE, TREMOR -> "rupture";
                case WHISPER, SHADOW_INVASION, VOID_FOG, SOUL_ESCAPE -> "whisper";
                case DUST, HELLFIRE_STORM, VOID_THUNDERSTORM -> "wind";
                case BLACK_RAIN -> "rain";
                case INFERNAL_ERUPTION, LAVA_REVERSAL -> "hiss";
                case DRAGON_AFTERIMAGE -> "other_side";
                default -> "charge";
            };
            sound(cue, at, .45 + .06 * stage, .85 + .06 * stage, Bus.ENVIRONMENT, Priority.AMBIENCE);
        }
    }

    private boolean mark(int tick) {
        return crossed(previous, age, tick) && age - tick <= 2;
    }

    private void point(String name, int lane, Vec3 at, double size, double power) {
        lease(name, lane, at, null, size, power, false, null);
    }

    private void link(String name, int lane, Vec3 from, Vec3 to, double size, double power) {
        if (from.distanceToSqr(to) >= .001) lease(name, lane, from, to, size, power, false, null);
    }

    private void lease(String name, int lane, Vec3 from, Vec3 to, double size, double power, boolean distortion, Integer tint) {
        if (power * gain <= .015 || !SharedVfx.finite(from) || to != null && !SharedVfx.finite(to)
                || !ChunkAvailability.hasChunk(level, BlockPos.containing(from))) return;
        FracturePresentationVfx.lease(level, "catastrophe/" + name, owner, event.started(), lane,
                new VfxAttachment.World(from), to == null ? null : new VfxAttachment.World(to), size, power * gain,
                distortion && CovenantClientConfig.REALITY_DISTORTION.get() && detail > 0, tint, Math.max(0, level.getGameTime() - age));
    }

    private void sound(String name, Vec3 at, double volume, double pitch, Bus bus, Priority priority) {
        SpatialSoundController.one(voice, name.indexOf(':') >= 0 ? name : "fracture_" + name, at,
                volume * gain * CovenantClientConfig.REALITY_VOLUME.get(), pitch, Math.min(128, PhenomenonPresentation.range()), bus, priority, 2);
    }

    private void bed(String name, Vec3 at, double volume, double pitch, Bus bus) {
        SpatialSoundController.loop(voice, "fracture_" + name, at, volume * gain * CovenantClientConfig.REALITY_VOLUME.get(),
                pitch, Math.min(96, PhenomenonPresentation.range()), bus, Priority.AMBIENCE);
    }

    private void spirit(FractureAssets.Rig rig, Vec3 pos, Vec3 heading, double scale, double alpha, int rgb) {
        spirit(rig, pos, heading, scale, alpha, rgb, "", 0);
    }

    private void spirit(FractureAssets.Rig rig, Vec3 pos, Vec3 heading, double scale, double alpha, int rgb,
                        String action, double progress) {
        if (alpha * gain > .012 && ChunkAvailability.hasChunk(level, BlockPos.containing(pos)))
            spirits.add(new Spirit(rig, pos, heading, scale, alpha * gain, rgb, action, progress));
    }

    boolean render(ClientLevel current, PoseStack pose, double partial) {
        for (var spirit : spirits) {
            double yaw = Math.atan2(spirit.heading.x, spirit.heading.z);
            int light = LevelRenderer.getLightColor(current, BlockPos.containing(spirit.pos));
            FractureAssets.apparition(pose, spirit.rig, spirit.pos, spirit.scale, yaw, 0, age + partial,
                    spirit.alpha, spirit.rgb, .63, light, spirit.action, spirit.progress);
        }
        return !spirits.isEmpty();
    }

    void stop() {
        SpatialSoundController.cancel(voice);
    }

    private void tremor() {
        var tracks = event.phenomenon().tracks();
        double front = tremorFront(age);
        for (int i = 0; i < tracks.size(); i++) {
            var tr = tracks.get(i);
            Vec3 ground = tr.hazardous() ? tr.to() : tr.from();
            double reach = 1 - smooth(horizontal(ground, event.origin()) - front, -1.8, .3);
            point(preset, i, ground.add(0, .055, 0), 1.1 + .13 * stage, reach * .76);
            if (detail > 0 && reach > .15)
                point("dust", 40 + i, ground.add(0, .45 + .26 * reach, 0), .72, reach * .47);
            if (tr.hazardous() && age < impact(tr))
                point("warning", i, ground.add(0, .065, 0), CONTACT / .87, smooth(age, impact(tr) - 24, impact(tr)) * .66);
        }
    }

    private void weather(Vec3 eye) {
        Kind kind = event.kind();
        Vec3 center = event.origin();
        boolean rain = kind == Kind.BLACK_RAIN;
        if (kind == Kind.VOID_THUNDERSTORM) {
            Vec3 air = center.add(0, 25 + stage * 2, 0);
            point(preset, 0, air, 13 + stage * 4, .73);
            if (detail > 0) point(preset, 1, air.add(wind(seed, age, air).scale(7)), 8, .49);
            if (open(level, eye)) bed("wind_bed", air, .32, .78, Bus.ENVIRONMENT);
            return;
        }
        if (age >= nextColumns) {
            nextColumns = age + 10;
            columns.clear();
            int count = 2 + detail + (stage >= 2 ? 1 : 0);
            double limit = weatherRadius(stage);
            for (int i = 0; i < count * 2 && columns.size() < count; i++) {
                double angle = i * GOLDEN + noise(seed, 18) * Math.TAU;
                double radius = 2.1 + Math.sqrt(i) * 3.5;
                Vec3 sample = eye.lerp(center, .18).add(Math.cos(angle) * radius, 1, Math.sin(angle) * radius);
                if (horizontal(center, sample) > limit) continue;
                double surface = floor(level, sample, 12);
                if (!Double.isFinite(surface)) continue;
                var ground = new Vec3(sample.x, surface + .05, sample.z);
                if (rain && !open(level, ground.add(0, .6, 0))) continue;
                if (kind == Kind.VOID_FOG && !fogColumn(level, center, ground, surface, stage)) continue;
                if (kind == Kind.DUST && !clear(level, eye, ground.add(0, .65, 0))) continue;
                var roof = ground.add(0, rain ? 12 : 3.5, 0);
                if (loaded(level, ground, roof)) columns.add(new Column(ground, clip(level, ground, roof)));
            }
        }
        for (int i = 0; i < columns.size(); i++) {
            var column = columns.get(i);
            if (rain) {
                link(preset, i, column.air, column.ground, 2.3 + .31 * stage, .63);
                double splash = Math.pow(.5 + .5 * Math.sin(age * .44 + i * 4.7), 4);
                point("rain_contact", i, column.ground, .86, .30 + .48 * splash);
            } else {
                Vec3 air = column.ground.lerp(column.air, .39);
                double size = kind == Kind.VOID_FOG ? fogHeight(stage, age, seed, air.x, air.z) * .77 : 2.1 + .48 * stage;
                Vec3 drift = wind(seed, age, air).scale(.82);
                point(preset, i, air.add(drift), size, .65);
                if (kind == Kind.VOID_FOG && detail > 0)
                    point(preset, 18 + i, air.subtract(drift).add(0, -.85, 0), size * 1.37, .38);
            }
        }
        if (!columns.isEmpty()) bed(rain ? "rain_bed" : "wind_bed", columns.getFirst().air, .28, rain ? .83 : .70, Bus.ENVIRONMENT);
    }

    private void resonance() {
        if (!(level.getEntity(event.actorId()) instanceof Player holder)) return;
        if (!holder.getMainHandItem().is(ModItems.SKYFRACTURE_RELIC.get())
                && !holder.getOffhandItem().is(ModItems.SKYFRACTURE_RELIC.get())) return;
        Vec3 hand = RelicHand.destination(holder, RelicHand.offHand(holder), null, 0);
        double beat = .58 + .29 * Math.sin(age * .18);
        for (int i = 0; i < RELIC_COLORS.length; i++)
            if ((event.energyMask() & (1 << i)) != 0)
                lease(preset, i, hand, null, .22 + i * .07, beat * .71, false, RELIC_COLORS[i]);
        point("omen_heart", 7, hand, .29, beat);
        if (mark(19) || mark(77)) sound("heart", hand, .45, .88, Bus.RELIC, Priority.INTERACTION);
    }

    private void spirits(Vec3 eye) {
        var tracks = event.phenomenon().tracks();
        Kind kind = event.kind();
        for (int i = 0; i < tracks.size(); i++) {
            var tr = tracks.get(i);
            int time = age - tr.delay();
            int end = kind == Kind.SOUL_ESCAPE ? 105 : kind == Kind.WHISPER ? 57 : 98;
            if (time < -12 || time > end || eye.distanceToSqr(tr.from()) > 76 * 76) continue;
            double alpha = smooth(time, 0, 17) * (1 - smooth(time, end - 20, end));
            Vec3 from = tr.from();
            if (kind == Kind.WHISPER && !clear(level, eye, from.add(0, 1.1, 0))) continue;
            Vec3 body = kind == Kind.WHISPER ? from.add(0, .6 + .17 * Math.sin(time * .13), 0)
                    : ghost(level, kind, tr, seed, i, age);
            if (body == null) continue;
            switch (kind) {
                case SHADOW_INVASION -> {
                    point(preset, i, from.add(0, -.29, 0), 1.12, .81 * (1 - smooth(time, 10, 34)));
                    String action = time < 21 ? "emerge" : time > end - 20 ? "dissolve"
                            : hostile(kind, i) && ghostContact(kind, tr, age) ? "attack" : "";
                    double progress = switch (action) {
                        case "emerge" -> smooth(time, 0, 21);
                        case "dissolve" -> smooth(time, end - 20, end);
                        case "attack" -> time < 65 ? smooth(time, 44, 55) : smooth(time, 86, 97);
                        default -> 0;
                    };
                    spirit(FractureAssets.SHADE, body, tr.to().subtract(from), .94, alpha, 0xc88acd, action, progress);
                }
                case SOUL_ESCAPE -> {
                    spirit(FractureAssets.SOUL, body, tr.to().subtract(from), .63, alpha, 0xa0efde);
                    point(preset, i, body, .66, alpha * .79);
                }
                case WHISPER -> {
                    point(preset, i, body, .68, alpha);
                    if (detail > 0) spirit(FractureAssets.WHISPER, body, eye.subtract(body), .63, alpha * .65, 0xaeebdf);
                }
                default -> {}
            }
            if (mark(tr.delay() + 9)) sound(kind == Kind.SHADOW_INVASION ? "other_side" : "whisper", from,
                    .54, .79 + noise(seed, i) * .23, Bus.WHISPERS, Priority.MOVING);
        }
    }

    private void terrain() {
        var tracks = event.phenomenon().tracks();
        Kind kind = event.kind();
        for (int i = 0; i < tracks.size(); i++) {
            var tr = tracks.get(i);
            int time = age - impact(tr);
            Vec3 from = tr.from(), to = tr.to();
            if (kind == Kind.NETHER_CEILING_FRACTURE) {
                if (!ceilingSource(level, from)) continue;
                link(preset, i, from.add(0, -.035, 0), from.add(0, -.09, 0), 1.6, .80 * smooth(time, -40, -7));
                if (tr.hazardous() && time < 0)
                    point("warning", i, to.add(0, .06, 0), CONTACT, .66 * smooth(time, -23, 0));
            } else {
                if (!lavaSource(level, from)) continue;
                point("warning", i, from.add(0, .085, 0), 1.25 + .18 * stage,
                        .82 * smooth(time, -36, -9) * (1 - smooth(time, 1, 9)));
                boolean reverse = kind == Kind.LAVA_REVERSAL;
                double force = reverse ? smooth(time, 0, 25) * (1 - smooth(time, 31, 58))
                        : smooth(time, 0, 8) * (1 - smooth(time, 22, 36));
                Vec3 tip = from.lerp(clip(level, from.add(0, .045, 0), to), force);
                if (kind == Kind.LAVA_REVERSAL) link(preset, i, tip, from, 1.16, force);
                else link(preset, i, from, tip, 1.36, force);
                if (mark(impact(tr) - 25)) sound("hiss", from, .44, .84, Bus.ENVIRONMENT, Priority.MOVING);
                if (mark(impact(tr))) sound("vent", from, .77, kind == Kind.LAVA_REVERSAL ? .72 : .96, Bus.ENVIRONMENT, Priority.IMPACT);
            }
        }
    }

    private void hellfire() {
        Vec3 at = event.origin();
        double height = funnelExtent(level, at, seed, age);
        if (height < 3) return;
        int layers = detail + 2;
        for (int i = 0; i < layers; i++) {
            double h = height * i / layers, next = height * (i + 1) / layers;
            Vec3 a = funnelAxis(level, at, seed, age, h), b = funnelAxis(level, at, seed, age, next);
            if (loaded(level, a, b)) link(preset, i, a, b, funnelRadius(stage, h, height), .77);
        }
        bed("wind_bed", at.add(0, 4, 0), .42, .66, Bus.ENVIRONMENT);
    }

    private void heartbeatWaves(Vec3 eye, double power) {
        Vec3 at = event.origin();
        int first = pulse(event.kind(), event.duration());
        double charge = smooth(age, first - 25, first - 5) * (1 - smooth(age, first, first + 12));
        if (charge > .01) point("omen_heart", 7, at.add(0, .68, 0), .82 + .2 * stage, charge * .56);
        for (int i = 0; i < 2; i++) {
            int onset = first + i * SECOND_BEAT;
            double pressure = power * (1 - i * .18);
            wave("void_heartbeat", i, at, onset, pressure * .73);
            groundFront(eye, at, onset, i, pressure);
            int arrive = onset + (int)(horizontal(at, eye) / SPEED);
            if (mark(arrive) && horizontal(at, eye) <= MAX_WAVE)
                sound("pulse", at.lerp(eye, .35), .82, i == 0 ? .92 : .74, Bus.ENVIRONMENT, Priority.IMPACT);
        }
    }

    private void groundFront(Vec3 eye, Vec3 center, int onset, int lane, double power) {
        double radius = waveRadius(age, onset);
        double distance = horizontal(center, eye);
        if (radius < 5 || radius > MAX_WAVE || Math.abs(distance - radius) > 34) return;
        double heading = Math.atan2(eye.z - center.z, eye.x - center.x);
        for (int i = -detail - 1; i <= detail + 1; i++) {
            double angle = heading + i * 5 / radius;
            var sample = center.add(radius * Math.cos(angle), Math.clamp(eye.y - center.y + 3, -15, 20), radius * Math.sin(angle));
            double surface = floor(level, sample, 12);
            if (!Double.isFinite(surface) || Math.abs(surface - center.y) > 18) continue;
            var point = new Vec3(sample.x, surface + .38, sample.z);
            if (!clear(level, center.add(0, 1.3, 0), point)) continue;
            link("wave_front", lane * 8 + i + 3, point, point.add(Math.cos(angle) * .08, 0, Math.sin(angle) * .08),
                    2.6, power * .52 * (1 - smooth(Math.abs(distance - radius), 12, 34)));
        }
    }

    private void wave(String preset, int lane, Vec3 at, int onset, double power) {
        double radius = waveRadius(age, onset);
        if (radius > .5 && radius <= MAX_WAVE)
            point(preset, lane, at.add(0, .14, 0), radius / .87, power * (1 - smooth(radius, 94, MAX_WAVE + 8)));
    }

    private void motes(Vec3 at, double radius, boolean intake) {
        int count = 2 + stage + detail;
        for (int i = 0; i < count; i++) {
            double angle = i * GOLDEN + age * (intake ? .092 : .047) + noise(seed, i) * .6;
            double phase = i * .618 + age * (intake ? -.021 : .017);
            phase -= Math.floor(phase);
            double r = radius * (.18 + .82 * phase);
            var mote = at.add(Math.cos(angle) * r, (noise(seed, i + 39) - .5) * r * .8, Math.sin(angle) * r);
            double opacity = .23 + .29 * Math.sin(Math.PI * phase);
            point("rift_intake", 30 + i, mote, .36 + .16 * phase, opacity);
            if (intake && detail > 0 && i < stage) point("debris", 120 + i, mote, .18 + .1 * phase, opacity * .72);
        }
    }

    private static Vec3 dragonPoint(Vec3 at, double phase) {
        double angle = .42 + phase * 4.6;
        return at.add(24 * Math.cos(angle), 6 + 8 * Math.sin(phase * Math.PI), 19 * Math.sin(angle));
    }

    private void strikes(Vec3 eye) {
        var data = event.phenomenon();
        int range = PhenomenonPresentation.range();
        int quality = switch (CovenantClientConfig.REALITY_LIGHTNING.get()) {
            case LOW -> 0;
            case MEDIUM, DEFAULT -> 1;
            case HIGH -> 2;
            case ULTRA -> 3;
        };
        for (int i = 0; i < data.tracks().size(); i++) {
            var tr = data.tracks().get(i);
            if (Math.min(eye.distanceToSqr(tr.to()), eye.distanceToSqr(tr.from())) > range * range) continue;
            int beat = impact(tr), time = age - beat;
            boolean fired = data.fired(i);
            if (fired && !data.preview() && strikeClocks[i] < 0 && event.elapsed() == beat && time >= 0)
                strikeClocks[i] = age;
            if (strikeClocks[i] >= 0) time = age - strikeClocks[i];
            Vec3 ground = tr.to().add(0, .06, 0);
            if (tr.hazardous() && time < 0) {
                double radius = switch (event.kind()) {
                    case ABYSSAL_WATCHER -> GAZE;
                    case CRACK -> RIP;
                    case VOID_THUNDERSTORM -> SPLASH;
                    default -> BOLT;
                };
                point("warning", i, ground, radius / .87, .65 * smooth(time, -40, -5));
                if (mark(beat - 30)) sound("charge", ground, .30, 1.07, Bus.THUNDER, Priority.INTERACTION);
            }
            if (time < 0 || time >= 32 || !fired) continue;
            double lightning = 1 - smooth(time, 2, 13);
            if (CovenantClientConfig.REALITY_REDUCED_FLASH.get()) lightning *= .52;
            if (!tr.hazardous()) lightning *= .59;
            if (event.kind() == Kind.ABYSSAL_WATCHER) {
                link("abyss_lightning", i * 12, tr.from(), tr.to(), .44, lightning);
            } else if (tr.from().distanceToSqr(tr.to()) > 1 && lightning > .04) {
                if (channels[i] == null) channels[i] = channel(tr, seed, i, stage);
                Vec3[] points = channels[i];
                int segments = Math.min(points.length - 1, 2 + detail + quality);
                for (int j = 0; j < segments; j++) {
                    Vec3 from = points[j * (points.length - 1) / segments];
                    Vec3 to = points[(j + 1) * (points.length - 1) / segments];
                    link(tr.hazardous() ? "abyss_lightning" : "ambient_arc", i * 12 + j,
                            from, to, tr.hazardous() ? .41 : .24, lightning);
                }
            }
            if (tr.hazardous())
                point("contact", i, ground, event.kind() == Kind.CRACK ? 1.8 : 2.18, (1 - smooth(time, 3, 26)) * .87);
            int bit = 1 << i;
            int delay = Math.min(12, (int)(eye.distanceTo(tr.to()) / 17));
            if ((heardStrikes & bit) == 0 && time >= delay && time <= delay + 3) {
                heardStrikes |= bit;
                sound(event.kind() == Kind.CRACK ? "rupture" : "thunder", tr.to(),
                        tr.hazardous() ? .84 : .42, tr.hazardous() ? .91 : 1.09, Bus.THUNDER, Priority.IMPACT);
            }
        }
    }

    private void debris(Vec3 eye) {
        boolean hot = molten(event.kind());
        long contacts = 0;
        for (var receipt : event.phenomenon().contacts())
            if (receipt.age() <= age) contacts |= 1L << receipt.lane();
        int detailed = 0;
        for (int i = 0; i < flights.length; i++) {
            if ((contacts & (1L << i)) != 0) continue;
            Flight flight = flights[i];
            flight.advance(level, age);
            if (flight.launch > age || flight.stopped <= age || flight.cancelled
                    || detailed >= 4 + detail * 4 || eye.distanceToSqr(flight.point) > 65 * 65) continue;
            point(hot ? "ember" : "debris", i, flight.point, .19 + flight.radius * .53, .86);
            if (detail > 0) point(hot ? "cinder_trail" : "dust", 80 + i, flight.point, .50, .37);
            detailed++;
        }
        for (var receipt : event.phenomenon().contacts()) {
            int time = age - receipt.age();
            if (time < 0 || time > 32 || eye.distanceToSqr(receipt.position()) > 70 * 70) continue;
            var face = receipt.face();
            Vec3 normal = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
            Vec3 pos = receipt.position().add(normal.scale(.075));
            double decay = 1 - smooth(time, 5, 32);
            if (face == Direction.UP) {
                point(hot ? "hot_contact" : "tremor", 160 + receipt.lane(), pos, .78, decay);
            } else {
                lease("surface_contact", receipt.lane(), pos, pos.add(normal.scale(.08)),
                        .76, decay, false, hot ? 0xfda16d : 0xd6c0ce);
            }
            long bit = 1L << receipt.lane();
            if ((heardContacts & bit) == 0 && time <= 4) {
                heardContacts |= bit;
                sound(hot ? "hiss" : "minecraft:block.stone.break", pos, .31, .78, Bus.ENVIRONMENT, Priority.MOVING);
            }
        }
    }

    private void returns(Vec3 eye) {
        Vec3 origin = event.origin();
        Vec3 breach = origin.add(-3, 11, -6);
        if (age >= HEART && age < ECLIPSE) {
            double beat = heartbeat(age);
            if (beat > .01) point("omen_heart", 1, eye.add(0, -.63, 0), .30 + .6 * beat, beat * .73);
            wave("void_heartbeat", 3, origin, 899, .35);
            if (mark(706) || mark(805) || mark(899))
                sound("heart", eye.add(0, -.6, 0), .82, .83 + .15 * smooth(age, HEART, ECLIPSE), Bus.RITUAL, Priority.INTERACTION);
        }
        if (mark(ECLIPSE)) sound("weight", origin.add(0, 8, 0), .56, 1, Bus.RITUAL, Priority.INTERACTION);
        if (mark(BREACH)) sound("split", breach, .94, .89, Bus.RITUAL, Priority.IMPACT);
        if (mark(ROAR)) sound("other_side", breach, 1, .90, Bus.RITUAL, Priority.IMPACT);
        if (mark(CLOSE)) sound("rupture", breach, .67, .71, Bus.RITUAL, Priority.IMPACT);
        if (mark(TRUTH)) sound("glass", origin, .61, .92, Bus.RITUAL, Priority.INTERACTION);
        if (!open(level, eye)) return;
        double seam = smooth(age, BREACH, BREACH + 48) * (1 - smooth(age, CLOSE, TRUTH));
        if (seam > .01) {
            point(preset, 0, breach, 12 * seam, .78 * seam);
            motes(breach, 9 * seam, true);
            bed("wind_bed", breach, .30 * seam, .63, Bus.RITUAL);
            double presence = smooth(age, ROAR - 42, ROAR) * (1 - smooth(age, ROAR + 40, CLOSE));
            spirit(FractureAssets.WATCHER, breach.add(0, -1, 0), eye.subtract(breach), 3.8, presence * .65, 0xd5baff);
        }
        if (age >= TRUTH) wave("sky_pulse", 4, origin, TRUTH, .47);
    }
}

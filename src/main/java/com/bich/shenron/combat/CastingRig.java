package com.bich.shenron.combat;

import com.bich.shenron.combat.CastingSockets.Frame;
import com.bich.shenron.combat.CastingSockets.Socket;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4d;
import org.joml.Vector3d;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;

/** Dedicated-server evaluator for the authored, numeric casting tracks. */
final class CastingRig {
    static final class Shenron {
        private static final Set<String> CLIPS = clips();
        static final CastingRig RIG = rig("shenron_phase1");

        private static Set<String> clips() {
            Set<String> names = new HashSet<>();
            for (var cast : CastingSockets.ShenronCast.values()) {
                String clip = cast.rigClip();
                if (clip != null) names.add(clip);
            }
            return Set.copyOf(names);
        }

        private static CastingRig rig(String model) { return new CastingRig(false, model, "shenron", CLIPS); }
        private static final class Armored { static final CastingRig RIG = rig("shenron_day19_phase2"); }
        private static final class Sovereign { static final CastingRig RIG = rig("shenron_sovereign"); }
        static CastingRig forForm(int form) {
            return form == 5 ? Sovereign.RIG : form >= 2 ? Armored.RIG : RIG;
        }
    }
    static final class Lindver {
        static final CastingRig RIG = new CastingRig(true, "lindver", "lindver", Set.of(
                "spear_attack", "air_slash", "dragon_charge", "dragon_release", "shadow_vanish",
                "barrage_rise", "barrage_hover", "aerial_shot", "ultimate_charge", "ultimate_fire",
                "impale_hold", "impale_rush", "impale_throw", "frenzy_one", "frenzy_two", "frenzy_three"));
    }

    private record Bone(String name, Bone parent, Vec3 pivot, Vec3 rotation) {}
    private record Track(Key[] keys, Vec3 fallback) {
        Vec3 sample(double tick) {
            if (keys.length == 0) return fallback;
            if (tick <= keys[0].tick) return keys[0].value;
            if (tick >= keys[keys.length - 1].tick) return keys[keys.length - 1].value;
            int low = 0, high = keys.length - 1;
            while (high - low > 1) {
                int mid = (low + high) >>> 1;
                if (tick <= keys[mid].tick) high = mid;
                else low = mid;
            }
            var previous = keys[low];
            var next = keys[high];
            double t = (tick - previous.tick) / (next.tick - previous.tick);
            return previous.value.lerp(next.value, next.curve.apply(t));
        }
    }
    private record Key(double tick, Vec3 value, Curve curve) {}
    private record Motion(Track position, Track rotation, Track scale) {}
    private record Locator(Bone[] chain, Vec3 point, CastingSockets.Attachment attachment) {}
    private record Clip(double duration, Map<String, Motion> tracks) {}
    private record SocketClip(String clip, Socket socket) {}

    private enum Curve {
        LINEAR, EASEINOUTSINE, EASEINQUAD, EASEOUTQUAD, EASEOUTCUBIC;
        double apply(double t) {
            return switch (this) {
                case LINEAR -> t;
                case EASEINOUTSINE -> (1 - Math.cos(Math.PI * t)) * .5;
                case EASEINQUAD -> t * t;
                case EASEOUTQUAD -> t * (2 - t);
                case EASEOUTCUBIC -> 1 - (1 - t) * (1 - t) * (1 - t);
            };
        }
    }

    private static final Vec3 ONE = new Vec3(1, 1, 1);
    private static final Motion REST = new Motion(new Track(new Key[0], Vec3.ZERO),
            new Track(new Key[0], Vec3.ZERO), new Track(new Key[0], ONE));
    private Bone[] poseBones;
    private final Map<String, Vec3> namedPoints = new HashMap<>();
    private final Map<Socket, Locator> locators = new EnumMap<>(Socket.class);
    // Projectile origins and collision queries retain their authored server tracks.
    private final Map<String, Clip> socketTracks = new HashMap<>();
    private final Map<String, Clip> clips = new HashMap<>();
    private final Map<SocketClip, Motion[]> compiled = new java.util.concurrent.ConcurrentHashMap<>();

    private CastingRig(boolean lindver, String resource, String animationPrefix, Set<String> supported) {
        Map<String, Bone> bones = new HashMap<>();
        for (var entry : json("geo/entity/" + resource + ".geo.json")
                .getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones")) {
            var data = entry.getAsJsonObject();
            String name = data.get("name").getAsString();
            Bone parent = data.has("parent") ? java.util.Objects.requireNonNull(
                    bones.get(data.get("parent").getAsString()), name) : null;
            Vec3 pivot = vector(data.get("pivot"), Vec3.ZERO).multiply(-1, 1, 1);
            Vec3 rotation = radians(vector(data.get("rotation"), Vec3.ZERO));
            bones.put(name, new Bone(name, parent, pivot, rotation));
            if (!lindver && data.has("locators")) {
                for (var marker : data.getAsJsonObject("locators").entrySet())
                    namedPoints.put(marker.getKey(), vector(marker.getValue(), Vec3.ZERO).multiply(-1, 1, 1));
            }
        }
        for (Socket socket : Socket.values()) {
            if (socket == Socket.DUAL_PALM || socket == Socket.DUAL_CAST || socket == Socket.GROUND
                    || socket == Socket.SKY || socket == Socket.TARGET || lindver && CastingSockets.shenronOnly(socket)
                    || !lindver && (socket == Socket.WEAPON_EDGE || socket == Socket.WEAPON_TIP)) continue;
            var attachment = lindver ? CastingSockets.attachment(true, socket) : shenronAttachment(socket, bones);
            Bone bone = java.util.Objects.requireNonNull(bones.get(attachment.bone()), attachment.bone());
            List<Bone> chain = new ArrayList<>();
            for (Bone joint = bone; joint != null; joint = joint.parent) chain.addFirst(joint);
            locators.put(socket, new Locator(chain.toArray(Bone[]::new), bone.pivot.add(attachment.offset()), attachment));
        }
        Set<String> joints = new HashSet<>();
        locators.values().forEach(locator -> {
            for (Bone bone : locator.chain) joints.add(bone.name);
        });
        poseBones = bones.values().stream().filter(b -> joints.contains(b.name)).toArray(Bone[]::new);
        namedPoints.clear();
        String prefix = "animation." + animationPrefix + ".";
        loadClips((lindver ? resource : "shenron_phase1") + ".animation.json", prefix, supported, joints, clips);
        if (!lindver) loadClips("shenron_sockets.json", prefix, supported, joints, socketTracks);
    }

    private CastingSockets.Attachment shenronAttachment(Socket socket, Map<String, Bone> bones) {
        Socket marker = socket == Socket.FIST ? Socket.FIST_R : socket == Socket.FINGER ? Socket.FINGER_R : socket;
        String joint = switch (marker) {
            case PALM_L, FIST_L, FINGER_L -> "left_hand";
            case PALM_R, FIST_R, FINGER_R, WEAPON_GRIP -> "right_hand";
            case MOUTH -> "head";
            case CHEST -> "chest";
            case BODY -> "body";
            default -> throw new IllegalArgumentException(marker.name());
        };
        var point = java.util.Objects.requireNonNull(namedPoints.get("cast_" + marker.name().toLowerCase(Locale.ROOT)), marker.name());
        return new CastingSockets.Attachment(joint, point.subtract(bones.get(joint).pivot));
    }

    CastingSockets.Attachment attachment(Socket socket) { return locators.get(socket).attachment; }

    boolean canSample(String name, Socket socket) {
        return clips.containsKey(name)
                && (locators.containsKey(socket) || socket == Socket.DUAL_PALM || socket == Socket.DUAL_CAST);
    }

    void pose(String name, double age, CastingSockets.PoseConsumer consumer) {
        Clip clip = clips.get(name);
        if (clip == null) return;
        double tick = Math.clamp(age, 0, clip.duration);
        // Ease into the server pose only around release. The beam stays locked throughout firing.
        Clip locked = socketTracks.get(name);
        double weightAtRelease = 0;
        if (locked != null) {
            double distance = switch (name) {
                case "void_pulse" -> Math.abs(tick - CastingSockets.BULLET_RELEASE);
                case "abyss_strike" -> Math.abs(tick - InheritedSlashCut.RELEASE);
                case "giant_arrow" -> Math.abs(tick - CastingSockets.ARROW_RELEASE);
                case "phase3_beam" -> Math.max(0, Phase3BeamPacket.DURATION - Phase3BeamPacket.FIRE_TICKS - tick);
                case "air_slash_barrage" -> CastingSockets.distanceToBarrageRelease(tick);
                default -> Double.POSITIVE_INFINITY;
            };
            double mix = Math.clamp(1 - distance / 3, 0, 1);
            weightAtRelease = mix * mix * (3 - 2 * mix);
        }
        var grab = "throat_grab".equals(name) ? ThroatGrabPose.sample(tick) : null;
        for (Bone bone : poseBones) {
            var motion = clip.tracks.getOrDefault(bone.name, REST);
            var p = motion.position.sample(tick);
            var r = rotation(bone, motion, tick, grab, name);
            var scale = motion.scale.sample(tick);
            if (weightAtRelease > 0) {
                var target = locked.tracks.getOrDefault(bone.name, REST);
                p = p.lerp(target.position.sample(tick), weightAtRelease);
                Vec3 aim = rotation(bone, target, tick, grab, name);
                r = new Vec3(blendAngle(r.x, aim.x, weightAtRelease), blendAngle(r.y, aim.y, weightAtRelease),
                        blendAngle(r.z, aim.z, weightAtRelease));
                scale = scale.lerp(target.scale.sample(tick), weightAtRelease);
            }
            double weight = grabWeight(bone, grab);
            consumer.accept(bone.name, weight == 0 ? p : p.scale(1 - weight),
                    r, weight == 0 ? scale : scale.lerp(ONE, weight));
        }
    }

    private static double grabWeight(Bone bone, ThroatGrabPose.Frame grab) {
        if (grab != null) for (var joint : grab.joints())
            if (joint.name().equals(bone.name)) return grab.weight();
        return 0;
    }

    private static Vec3 rotation(Bone bone, Motion motion, double tick, ThroatGrabPose.Frame grab, String name) {
        Vec3 r = motion.rotation.sample(tick).add(bone.rotation);
        if (grab != null) for (var joint : grab.joints()) {
            if (!joint.name().equals(bone.name)) continue;
            return new Vec3(blendAngle(r.x, joint.pitch(), grab.weight()),
                    blendAngle(r.y, joint.yaw(), grab.weight()), blendAngle(r.z, joint.roll(), grab.weight()));
        }
        if ("absolute_annihilation".equals(name)) return annihilationRotation(bone.name, tick, r);
        return r;
    }

    private void loadClips(String resource, String prefix, Set<String> supported, Set<String> joints, Map<String, Clip> output) {
        String path = "animations/entity/" + resource;
        try (var reader = new JsonReader(open(path))) {
            reader.beginObject();
            while (reader.hasNext()) {
                if (!"animations".equals(reader.nextName())) {
                    reader.skipValue();
                    continue;
                }
                reader.beginObject();
                while (reader.hasNext()) {
                    String key = reader.nextName();
                    String name = key.startsWith(prefix) ? key.substring(prefix.length()) : key;
                    if (supported.contains(name)) output.put(name, readClip(reader, joints));
                    else reader.skipValue();
                }
                reader.endObject();
            }
            reader.endObject();
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot read casting asset " + path, exception);
        }
    }

    private static Clip readClip(JsonReader reader, Set<String> joints) throws IOException {
        double duration = Double.POSITIVE_INFINITY;
        Map<String, Motion> motions = new HashMap<>();
        reader.beginObject();
        while (reader.hasNext()) {
            switch (reader.nextName()) {
                case "animation_length" -> duration = reader.nextDouble() * 20;
                case "bones" -> {
                    reader.beginObject();
                    while (reader.hasNext()) {
                        String bone = reader.nextName();
                        if (joints.contains(bone)) {
                            var tracks = JsonParser.parseReader(reader).getAsJsonObject();
                            motions.put(bone, new Motion(track(tracks, "position", Vec3.ZERO),
                                    track(tracks, "rotation", Vec3.ZERO), track(tracks, "scale", ONE)));
                        } else reader.skipValue();
                    }
                    reader.endObject();
                }
                default -> reader.skipValue();
            }
        }
        reader.endObject();
        return new Clip(duration, Map.copyOf(motions));
    }

    Frame sample(String name, double tick, Socket socket, float pitch, float roll, float recoil) {
        return sample(name, tick, socket, pitch, roll, recoil, 1);
    }

    Frame sample(String name, double tick, Socket socket, float pitch, float roll, float recoil, double clawScale) {
        if (socket == Socket.DUAL_PALM) {
            var left = sample(name, tick, Socket.PALM_L, pitch, roll, recoil);
            var right = sample(name, tick, Socket.PALM_R, pitch, roll, recoil);
            return new Frame(left.point().lerp(right.point(), .5), left.axis().add(right.axis()).normalize());
        }
        Locator locator = locators.get(socket);
        Clip clip = java.util.Objects.requireNonNull(socketTracks.getOrDefault(name, clips.get(name)), name);
        var motions = compiled.computeIfAbsent(new SocketClip(name, socket), key -> compile(locator, clip));
        var grab = "throat_grab".equals(name) ? ThroatGrabPose.sample(tick) : null;
        tick = Math.clamp(tick, 0, clip.duration);
        var matrix = new Matrix4d();
        for (int i = 0; i < locator.chain.length; i++) {
            Bone bone = locator.chain[i];
            Motion motion = motions[i];
            Vec3 p = motion.position.sample(tick), r = rotation(bone, motion, tick, grab, name);
            Vec3 s = motion.scale.sample(tick), o = bone.pivot;
            double weight = grabWeight(bone, grab);
            if (weight != 0) {
                p = p.scale(1 - weight);
                s = s.lerp(ONE, weight);
            }
            if ("Root_Molang".equals(bone.name)) {
                if (name.startsWith("ultimate_")) r = new Vec3(pitch, r.y, r.z);
                else r = r.add(pitch, 0, roll);
                p = p.add(0, 0, recoil);
            }
            if (clawScale != 1 && "LeftClaw_Root".equals(bone.name)) s = ONE.scale(clawScale);
            matrix.translate(-p.x, p.y, p.z).translate(o.x, o.y, o.z)
                    .rotateZYX(r.z, r.y, r.x).scale(s.x, s.y, s.z)
                    .translate(-o.x, -o.y, -o.z);
        }
        Vec3 point = locator.point;
        Vec3 axis = CastingSockets.axis(socket);
        var result = matrix.transformPosition(new Vector3d(point.x, point.y, point.z));
        var direction = matrix.transformDirection(new Vector3d(axis.x, axis.y, axis.z));
        return new Frame(new Vec3(result.x, result.y, result.z).scale(1.0 / 16),
                new Vec3(direction.x, direction.y, direction.z).normalize());
    }

    private static Vec3 annihilationRotation(String joint, double age, Vec3 authored) {
        float tick = (float) age;
        float lift = ShenronPhase5Rules.between(tick, 0.0F, 23.0F);
        float pressure = ShenronPhase5Rules.between(tick, 30.0F, 210.0F);
        float breathing = (float) Math.sin(tick * 0.085F) * 0.035F;
        float gather = ShenronPhase5Rules.between(tick, 55, 125);
        float resolve = ShenronPhase5Rules.between(tick, 180, 238);
        // Baked Gecko rotations negate Bedrock X/Y. Keep the raised hand in
        // front of the body; the old negative pitch bent the arm behind it.
        return switch (joint) {
            case "right_shoulder" -> new Vec3(0.16F * lift, -0.13F * lift, -0.22F * lift);
            case "right_arm" -> new Vec3((2.20F + 0.12F * pressure + breathing) * lift,
                (0.08F + 0.07F * gather - 0.06F * resolve) * lift, -0.18F * lift);
            case "right_elbow" -> new Vec3(-0.19F * lift, 0.0F, 0.0F);
            case "right_forearm" -> new Vec3(-0.15F * lift, 0.0F, -0.03F * lift);
            case "right_wrist" -> new Vec3(0.28F * lift, 0.0F, 0.0F);
            case "right_hand" -> new Vec3(-0.08F * lift, 0.0F, 0.0F);
            case "left_shoulder" -> new Vec3(0.10F * lift, 0.0F, 0.20F * lift);
            case "left_arm" -> new Vec3((-0.31F - 0.26F * gather + 0.18F * resolve - breathing) * lift,
                -0.10F * lift, (0.18F + 0.12F * gather) * lift);
            case "left_elbow" -> new Vec3((-0.18F - 0.48F * gather + 0.24F * resolve) * lift, 0, 0);
            case "chest" -> new Vec3((-0.08F - 0.075F * pressure + breathing * 0.35F) * lift,
                0.05F * gather * (1-resolve), -0.025F * gather);
            case "head" -> new Vec3((-0.20F - 0.16F * pressure) * lift, -0.05F * gather, 0.0F);
            case "body" -> new Vec3(-0.045F * lift, 0.0F, 0.0F);
            default -> authored;
        };
    }

    private static double blendAngle(double from, double to, double weight) {
        return from + Math.IEEEremainder(to - from, Math.TAU) * weight;
    }

    private static Motion[] compile(Locator locator, Clip clip) {
        var motions = new Motion[locator.chain.length];
        for (int i = 0; i < motions.length; i++)
            motions[i] = clip.tracks.getOrDefault(locator.chain[i].name, REST);
        return motions;
    }

    private static Track track(JsonObject tracks, String name, Vec3 fallback) {
        JsonElement channel = tracks == null ? null : tracks.get(name);
        if (channel == null) return new Track(new Key[0], fallback);
        boolean rotation = "rotation".equals(name);
        if (!channel.isJsonObject()) return new Track(new Key[]{key(0, channel, fallback, rotation)}, fallback);
        Key[] frames = channel.getAsJsonObject().entrySet().stream()
                .map(e -> key(Double.parseDouble(e.getKey()) * 20, e.getValue(), fallback, rotation))
                .sorted(java.util.Comparator.comparingDouble(Key::tick)).toArray(Key[]::new);
        return new Track(frames, fallback);
    }

    private static Key key(double tick, JsonElement frame, Vec3 fallback, boolean rotation) {
        Curve curve = Curve.LINEAR;
        if (frame.isJsonObject()) {
            var object = frame.getAsJsonObject();
            if (object.has("easing"))
                curve = Curve.valueOf(object.get("easing").getAsString().toUpperCase(Locale.ROOT));
            frame = object.get("vector");
        }
        Vec3 value = vector(frame, fallback);
        return new Key(tick, rotation ? radians(value) : value, curve);
    }

    private static Vec3 vector(JsonElement element, Vec3 fallback) {
        if (element == null) return fallback;
        if (element.isJsonPrimitive()) {
            double value = element.getAsDouble();
            return new Vec3(value, value, value);
        }
        var values = element.getAsJsonArray();
        return new Vec3(values.get(0).getAsDouble(), values.get(1).getAsDouble(), values.get(2).getAsDouble());
    }

    private static Vec3 radians(Vec3 value) {
        return value.multiply(-1, -1, 1).scale(Math.PI / 180);
    }

    private static InputStreamReader open(String path) {
        var stream = CastingRig.class.getResourceAsStream("/assets/shenronvoid/" + path);
        if (stream == null) throw new IllegalStateException("Missing casting asset " + path);
        return new InputStreamReader(stream, StandardCharsets.UTF_8);
    }

    private static JsonObject json(String path) {
        try (var reader = open(path)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot read casting asset " + path, exception);
        }
    }
}

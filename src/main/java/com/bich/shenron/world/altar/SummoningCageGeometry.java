package com.bich.shenron.world.altar;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.ArrayVoxelShape;
import net.minecraft.world.phys.shapes.BitSetDiscreteVoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import software.bernie.geckolib.animation.Animation;
import software.bernie.geckolib.animation.EasingType;
import software.bernie.geckolib.animation.keyframe.AnimationPoint;
import software.bernie.geckolib.animation.keyframe.BoneAnimation;
import software.bernie.geckolib.animation.keyframe.Keyframe;
import software.bernie.geckolib.animation.keyframe.KeyframeStack;
import software.bernie.geckolib.loading.json.typeadapter.BakedAnimationsAdapter;
import software.bernie.geckolib.loading.math.MathValue;
import software.bernie.geckolib.loading.object.BakedAnimations;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** The metal structure, in the same local coordinates and clips used by GeckoLib. */
public final class SummoningCageGeometry {
    private static final String MODEL = "/assets/shenronvoid/geo/block/shattered_void_altar.geo.json";
    private static final String ANIMATION = "/assets/shenronvoid/animations/block/shattered_void_altar.animation.json";
    private static final String CLIP = "animation.shattered_void_altar.";
    private static final int STEPS = 16;
    private static final float CELL = 1F / STEPS;

    private SummoningCageGeometry() {}

    public static boolean structural(String name) {
        return name.equals("base") || name.startsWith("claw_") || name.startsWith("seal_ring_")
                || name.startsWith("ring_");
    }

    public static Pose pose(AltarSigilPacket.Stage stage, long since, double now, double strength, double flow) {
        String clip = switch (stage) {
            case DORMANT -> "idle";
            case INSERTED -> "inserted";
            case CHARGING -> "charging";
            case SHATTERING -> "shattering";
            case SUMMONING -> "reset";
        };
        var base = Assets.CLIPS.get(clip);
        double age = since < 0 ? 0 : Math.max(0, now - since);
        double frame = switch (stage) {
            case DORMANT -> 0; // The idle clip only animates lights, loose shards and the central energy core.
            case CHARGING -> age / CovenantTimeline.CHANNEL * base.length;
            default -> age;
        };
        var accent = Assets.CLIPS.get("resonating");
        double blend = stage == AltarSigilPacket.Stage.DORMANT ? strength : 0;
        return new Pose(base.tracks, Math.clamp(frame, 0, base.length), accent.tracks,
                blend > 0 ? accent.length * (.65 + .35 * Math.sin(flow * .085)) : 0, blend);
    }

    public record Motion(Vec3 offset, Vec3 rotation) {}

    public record Pose(Map<String, BoneAnimation> base, double frame, Map<String, BoneAnimation> accent,
                       double accentFrame, double strength) {
        public Pose withoutResonance() {
            return strength == 0 ? this : new Pose(base, frame, accent, 0, 0);
        }

        public Motion motion(String name) {
            var track = base.get(name);
            var accentTrack = strength > 0 ? accent.get(name) : null;
            var offset = track == null ? Vec3.ZERO : sample(track.positionKeyFrames(), frame);
            var rotation = track == null ? Vec3.ZERO : sample(track.rotationKeyFrames(), frame);
            if (accentTrack != null) {
                offset = offset.lerp(sample(accentTrack.positionKeyFrames(), accentFrame), strength);
                rotation = rotation.lerp(sample(accentTrack.rotationKeyFrames(), accentFrame), strength);
            }
            return new Motion(offset, rotation);
        }
    }

    public static VoxelShape base(float yaw, float scale) {
        return shape(Assets.BASE, null, yaw, scale);
    }

    public static List<VoxelShape> claws(Pose pose, float yaw, float scale) {
        return Assets.CLAWS.stream().map(bone -> shape(bone, pose, yaw, scale)).toList();
    }

    public static List<VoxelShape> rings(Pose pose, float yaw, float scale) {
        return Assets.RINGS.stream().map(bone -> shape(bone, pose, yaw, scale)).toList();
    }

    private record Clip(double length, Map<String, BoneAnimation> tracks) {}
    private record Bone(String name, Vec3 pivot, Vec3 rotation, List<Cube> cubes, List<Bone> children) {}
    private record Cube(Vec3 min, Vec3 max, Vec3 pivot, Vec3 rotation) {}
    private record PlacedCube(Matrix4f inverse, AABB bounds, Vec3 min, Vec3 max, Vector3f padding) {}

    private static final class Assets {
        static final Map<String, Clip> CLIPS = animations();
        static final Bone ROOT = geometry();
        static final Bone BASE = ROOT.children.stream().filter(bone -> bone.name.equals("base")).findFirst().orElseThrow();
        static final List<Bone> CLAWS = ROOT.children.stream().filter(bone -> bone.name.startsWith("claw_")).toList();
        static final List<Bone> RINGS = ROOT.children.stream().filter(bone -> bone.name.startsWith("seal_ring_")).toList();
    }

    private static JsonObject asset(String name) {
        try (var reader = new InputStreamReader(Objects.requireNonNull(SummoningCageGeometry.class.getResourceAsStream(name)),
                StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot read summoning cage asset " + name, exception);
        }
    }

    private static Map<String, Clip> animations() {
        var gson = new GsonBuilder().registerTypeAdapter(BakedAnimations.class, new BakedAnimationsAdapter()).create();
        var baked = gson.fromJson(asset(ANIMATION).get("animations"), BakedAnimations.class);
        var clips = new LinkedHashMap<String, Clip>();
        for (String name : List.of("idle", "inserted", "charging", "shattering", "reset", "resonating")) {
            Animation animation = baked.getAnimation(CLIP + name);
            var tracks = new LinkedHashMap<String, BoneAnimation>();
            for (BoneAnimation track : animation.boneAnimations()) tracks.put(track.boneName(), track);
            clips.put(name, new Clip(animation.length(), Map.copyOf(tracks)));
        }
        return Map.copyOf(clips);
    }

    private static Vec3 sample(KeyframeStack<Keyframe<MathValue>> keys, double tick) {
        return new Vec3(sample(keys.xKeyframes(), tick), sample(keys.yKeyframes(), tick), sample(keys.zKeyframes(), tick));
    }

    private static double sample(List<Keyframe<MathValue>> keys, double tick) {
        for (var key : keys) {
            if (tick <= key.length()) {
                if (key.length() <= 0) return key.endValue().get();
                return EasingType.lerpWithOverride(
                        new AnimationPoint(key, tick, key.length(), key.startValue().get(), key.endValue().get()), null);
            }
            tick -= key.length();
        }
        return keys.isEmpty() ? 0 : keys.getLast().endValue().get();
    }

    private static Bone geometry() {
        var bones = asset(MODEL).getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones");
        return readBone("root", bones);
    }

    private static Bone readBone(String name, JsonArray bones) {
        var children = new ArrayList<Bone>();
        JsonObject source = null;
        for (var entry : bones) {
            var bone = entry.getAsJsonObject();
            String candidate = bone.get("name").getAsString();
            if (candidate.equals(name)) source = bone;
            if (structural(candidate) && bone.has("parent") && name.equals(bone.get("parent").getAsString()))
                children.add(readBone(candidate, bones));
        }
        var cubes = new ArrayList<Cube>();
        if (source != null && source.has("cubes")) for (var entry : source.getAsJsonArray("cubes")) {
            var cube = entry.getAsJsonObject();
            Vec3 size = vector(cube, "size");
            // Decorative raised trim and thin rune/texture plates do not carry collision.
            if (Math.min(size.x, Math.min(size.y, size.z)) < .30) continue;
            Vec3 origin = vector(cube, "origin");
            double inflate = cube.has("inflate") ? cube.get("inflate").getAsDouble() : 0;
            var min = new Vec3(-origin.x - size.x - inflate, origin.y - inflate, origin.z - inflate).scale(1.0 / 16);
            var max = new Vec3(-origin.x + inflate, origin.y + size.y + inflate, origin.z + size.z + inflate).scale(1.0 / 16);
            cubes.add(new Cube(min, max, pivot(cube), rotation(cube)));
        }
        Objects.requireNonNull(source, name);
        return new Bone(name, pivot(source), rotation(source), List.copyOf(cubes), List.copyOf(children));
    }

    private static Vec3 vector(JsonObject object, String name) {
        if (!object.has(name)) return Vec3.ZERO;
        var values = object.getAsJsonArray(name);
        return new Vec3(values.get(0).getAsDouble(), values.get(1).getAsDouble(), values.get(2).getAsDouble());
    }

    private static Vec3 pivot(JsonObject object) {
        return vector(object, "pivot").multiply(-1, 1, 1).scale(1.0 / 16);
    }

    private static Vec3 rotation(JsonObject object) {
        return vector(object, "rotation").multiply(-1, -1, 1).scale(Math.PI / 180);
    }

    private static void pivotRotation(Matrix4f matrix, Vec3 pivot, Vec3 rotation) {
        matrix.translate((float) pivot.x, (float) pivot.y, (float) pivot.z)
                .rotateZYX((float) rotation.z, (float) rotation.y, (float) rotation.x)
                .translate(-(float) pivot.x, -(float) pivot.y, -(float) pivot.z);
    }

    private static void place(Bone bone, Pose pose, Matrix4f parent, List<PlacedCube> placed) {
        var matrix = new Matrix4f(parent);
        Motion motion = pose == null ? null : pose.motion(bone.name);
        Vec3 rotation = bone.rotation;
        if (motion != null) {
            Vec3 offset = motion.offset;
            matrix.translate(-(float) offset.x / 16, (float) offset.y / 16, (float) offset.z / 16);
            rotation = rotation.add(motion.rotation);
        }
        pivotRotation(matrix, bone.pivot, rotation);
        for (Cube cube : bone.cubes) {
            var transform = new Matrix4f(matrix);
            pivotRotation(transform, cube.pivot, cube.rotation);
            var min = new Vector3f((float) cube.min.x, (float) cube.min.y, (float) cube.min.z);
            var max = new Vector3f((float) cube.max.x, (float) cube.max.y, (float) cube.max.z);
            transform.transformAab(min, max, min, max);
            var inverse = transform.invert();
            // A voxel touching a rotated thin plate must still be solid.
            var padding = new Vector3f(
                    Math.abs(inverse.m00()) + Math.abs(inverse.m10()) + Math.abs(inverse.m20()),
                    Math.abs(inverse.m01()) + Math.abs(inverse.m11()) + Math.abs(inverse.m21()),
                    Math.abs(inverse.m02()) + Math.abs(inverse.m12()) + Math.abs(inverse.m22())).mul(CELL * .5F - 1e-6F);
            placed.add(new PlacedCube(inverse, new AABB(min.x, min.y, min.z, max.x, max.y, max.z),
                    cube.min, cube.max, padding));
        }
        for (Bone child : bone.children) place(child, pose, matrix, placed);
    }

    private static VoxelShape shape(Bone bone, Pose pose, float yaw, float scale) {
        var placed = new ArrayList<PlacedCube>();
        place(bone, pose, new Matrix4f().rotateY((float) Math.toRadians(-yaw)).scale(scale), placed);
        if (placed.isEmpty()) return Shapes.empty();
        var bounds = placed.getFirst().bounds;
        for (PlacedCube cube : placed) bounds = bounds.minmax(cube.bounds);
        int x0 = Mth.floor(bounds.minX * STEPS), x1 = Mth.ceil(bounds.maxX * STEPS);
        int y0 = Math.max(0, Mth.floor(bounds.minY * STEPS)), y1 = Mth.ceil(bounds.maxY * STEPS);
        int z0 = Mth.floor(bounds.minZ * STEPS), z1 = Mth.ceil(bounds.maxZ * STEPS);
        if (y1 <= y0) return Shapes.empty();
        var voxels = new BitSetDiscreteVoxelShape(x1 - x0, y1 - y0, z1 - z0);
        var center = new Vector3f();
        for (var cube : placed) {
            for (int x = Mth.floor(cube.bounds.minX * STEPS); x < Mth.ceil(cube.bounds.maxX * STEPS); x++) {
                for (int y = Math.max(y0, Mth.floor(cube.bounds.minY * STEPS)); y < Mth.ceil(cube.bounds.maxY * STEPS); y++) {
                    for (int z = Mth.floor(cube.bounds.minZ * STEPS); z < Mth.ceil(cube.bounds.maxZ * STEPS); z++) {
                        cube.inverse.transformPosition(center.set((x + .5F) * CELL, (y + .5F) * CELL, (z + .5F) * CELL));
                        if (center.x > cube.min.x - cube.padding.x && center.x < cube.max.x + cube.padding.x
                                && center.y > cube.min.y - cube.padding.y && center.y < cube.max.y + cube.padding.y
                                && center.z > cube.min.z - cube.padding.z && center.z < cube.max.z + cube.padding.z)
                            voxels.fill(x - x0, y - y0, z - z0);
                    }
                }
            }
        }
        return new CageVoxelShape(voxels, x0, y0, z0, x1, y1, z1);
    }

    private static final class CageVoxelShape extends ArrayVoxelShape {
        CageVoxelShape(BitSetDiscreteVoxelShape voxels, int x0, int y0, int z0, int x1, int y1, int z1) {
            super(voxels, coordinates(x0, x1), coordinates(y0, y1), coordinates(z0, z1));
        }

        private static double[] coordinates(int from, int to) {
            double[] result = new double[to - from + 1];
            for (int i = 0; i < result.length; i++) result[i] = (from + i) * CELL;
            return result;
        }
    }
}

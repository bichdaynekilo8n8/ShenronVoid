package com.bich.shenron.client.model;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.animation.AnimationChannel;
import net.minecraft.client.animation.AnimationDefinition;
import net.minecraft.client.animation.Keyframe;
import net.minecraft.client.animation.KeyframeAnimations;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Bakes the exact ModelPart definitions and native keyframes from the local resource pack. */
public final class GuardianRig<T extends LivingEntity> extends HierarchicalModel<T> {
    public record Loaded<T extends LivingEntity>(GuardianRig<T> base, GuardianRig<T> armor) { }

    private final ModelPart root;
    private final Map<String, ModelPart> bones = new HashMap<>();
    private final Map<ModelPart, ModelPart> boneParents = new HashMap<>();
    private final Map<String, AnimationDefinition> animations;
    private final List<ModelPart> parts;
    private final Vector3f scratch = new Vector3f();

    private GuardianRig(JsonObject geometry, Map<String, AnimationDefinition> animations) {
        this.animations = animations;
        var mesh = new MeshDefinition();
        var definitions = geometry.getAsJsonArray("parts");
        var parents = new PartDefinition[definitions.size()];
        for (int i = 0; i < definitions.size(); i++) {
            var part = definitions.get(i).getAsJsonArray();
            int parent = part.get(0).getAsInt();
            var cubes = CubeListBuilder.create();
            for (var value : part.get(3).getAsJsonArray()) {
                var box = value.getAsJsonArray();
                cubes.texOffs(box.get(0).getAsInt(), box.get(1).getAsInt()).mirror(box.get(2).getAsBoolean())
                        .addBox(f(box, 3), f(box, 4), f(box, 5), f(box, 6), f(box, 7), f(box, 8),
                                new CubeDeformation(f(box, 9), f(box, 10), f(box, 11)));
            }
            var pose = part.get(2).getAsJsonArray();
            var offset = pose.size() == 3 ? PartPose.offset(f(pose, 0), f(pose, 1), f(pose, 2))
                    : PartPose.offsetAndRotation(f(pose, 0), f(pose, 1), f(pose, 2), f(pose, 3), f(pose, 4), f(pose, 5));
            parents[i] = (parent == -1 ? mesh.getRoot() : parents[parent]).addOrReplaceChild(part.get(1).getAsString(), cubes, offset);
        }
        var size = geometry.getAsJsonArray("size");
        root = LayerDefinition.create(mesh, size.get(0).getAsInt(), size.get(1).getAsInt()).bakeRoot();
        var baked = new ModelPart[definitions.size()];
        bones.put("root", root);
        for (int i = 0; i < definitions.size(); i++) {
            var part = definitions.get(i).getAsJsonArray();
            int parent = part.get(0).getAsInt();
            String name = part.get(1).getAsString();
            ModelPart parentBone = parent == -1 ? root : baked[parent];
            baked[i] = parentBone.getChild(name);
            boneParents.put(baked[i], parentBone);
            if (bones.putIfAbsent(name, baked[i]) != null) throw new IllegalArgumentException("Duplicate guardian bone " + name);
        }
        parts = root.getAllParts().toList();
    }

    public static <T extends LivingEntity> Loaded<T> load(JsonObject data) {
        var clips = new HashMap<String, AnimationDefinition>();
        for (var entry : data.getAsJsonObject("animations").entrySet()) {
            var clip = entry.getValue().getAsJsonArray();
            var builder = AnimationDefinition.Builder.withLength(f(clip, 0));
            if (clip.get(1).getAsBoolean()) builder.looping();
            for (var value : clip.get(2).getAsJsonArray()) {
                var channel = value.getAsJsonArray();
                String property = channel.get(1).getAsString();
                var target = switch (property) {
                    case "POSITION" -> AnimationChannel.Targets.POSITION;
                    case "ROTATION" -> AnimationChannel.Targets.ROTATION;
                    case "SCALE" -> AnimationChannel.Targets.SCALE;
                    default -> throw new IllegalArgumentException(property);
                };
                var frames = channel.get(2).getAsJsonArray();
                var keys = new Keyframe[frames.size()];
                for (int i = 0; i < keys.length; i++) {
                    var key = frames.get(i).getAsJsonArray();
                    float x = f(key, 2), y = f(key, 3), z = f(key, 4);
                    Vector3f vector = switch (property) {
                        case "POSITION" -> KeyframeAnimations.posVec(x, y, z);
                        case "ROTATION" -> KeyframeAnimations.degreeVec(x, y, z);
                        default -> KeyframeAnimations.scaleVec(x, y, z);
                    };
                    var interpolation = switch (key.get(1).getAsString()) {
                        case "LINEAR" -> AnimationChannel.Interpolations.LINEAR;
                        case "CATMULLROM" -> AnimationChannel.Interpolations.CATMULLROM;
                        default -> throw new IllegalArgumentException("Unknown guardian interpolation " + key.get(1));
                    };
                    keys[i] = new Keyframe(f(key, 0), vector, interpolation);
                }
                builder.addAnimation(channel.get(0).getAsString(), new AnimationChannel(target, keys));
            }
            clips.put(entry.getKey(), builder.build());
        }
        var base = new GuardianRig<T>(data, Map.copyOf(clips));
        for (var definition : clips.values()) {
            if (!base.bones.keySet().containsAll(definition.boneAnimations().keySet()))
                throw new IllegalArgumentException("Animation references an unknown guardian bone");
        }
        var armor = data.has("armor") ? new GuardianRig<T>(data.getAsJsonObject("armor"), Map.of()) : null;
        if (armor != null && !armor.bones.keySet().equals(base.bones.keySet()))
            throw new IllegalArgumentException("The guardian armor must match the base skeleton");
        return new Loaded<>(base, armor);
    }

    private static float f(JsonArray array, int index) {
        return array.get(index).getAsFloat();
    }

    @Override public ModelPart root() { return root; }

    @Override public Optional<ModelPart> getAnyDescendantWithName(String name) {
        return Optional.ofNullable(bones.get(name));
    }

    public ModelPart bone(String name) { return bones.get(name); }

    public void transformBone(PoseStack pose, ModelPart part) {
        var parent = boneParents.get(part);
        if (parent != null) transformBone(pose, parent);
        part.translateAndRotate(pose);
    }

    public void reset() {
        for (var part : parts) part.resetPose();
    }

    public void copyPose(GuardianRig<T> source) {
        bones.forEach((name, part) -> part.copyFrom(source.bones.get(name)));
    }

    public void sample(String name, float ticks, float weight) {
        var clip = animations.get(name);
        if (weight > 0 && clip != null)
            KeyframeAnimations.animate(this, clip, (long)(Math.max(0, ticks) * 50), weight, scratch);
    }

    public float duration(String name) {
        var clip = animations.get(name);
        return clip == null ? 0 : clip.lengthInSeconds() * 20;
    }

    @Override public void setupAnim(T entity, float swing, float amount, float age, float yaw, float pitch) { }
}

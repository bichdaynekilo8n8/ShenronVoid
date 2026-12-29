package com.bich.shenron.entity;

import com.bich.shenron.combat.CastingSockets;
import com.google.gson.JsonParser;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Authoritative XP socket at the final, stationary pose of the Sovereign rig. */
public final class ShenronDeathHeadSocket {
    public static final float BODY_PITCH = 2;
    public static final float HEAD_PITCH = 1;
    private static final String LOCATOR = "death_xp_origin";
    private static final Vec3 MODEL_SOCKET = load();

    private ShenronDeathHeadSocket() {}

    public static Vec3 world(Vec3 feet, float bodyYaw, float scale) {
        float rendererScale = CastingSockets.SHENRON_SCALE * scale;
        return feet.add(MODEL_SOCKET.add(0, CastingSockets.MODEL_LIFT, 0)
                .scale(rendererScale).yRot((float) Math.toRadians(180 - bodyYaw)));
    }

    public static Vec3 velocity(UUID boss, int wave, int index) {
        var random = RandomSource.create(boss.getMostSignificantBits()
                ^ Long.rotateLeft(boss.getLeastSignificantBits(), 19) ^ ((long) index * 0x9e3779b97f4a7c15L));
        int slot = index % 16;
        double angle = wave * 2.399963229728653 + (slot + (random.nextDouble() - .5) * .72) * Math.TAU / 16;
        double impact = wave == 0 ? 1 : wave == ShenronDeathCinematic.XP_WAVES - 1 ? .92 : .65;
        double outward = (.18 + random.nextDouble() * .43) * impact;
        double up = (.08 + random.nextDouble() * .35) * impact;
        return new Vec3(Math.cos(angle) * outward, up, Math.sin(angle) * outward);
    }

    private record Joint(String parent, Vector3f pivot) {}

    private static Vec3 load() {
        String path = "/assets/shenronvoid/geo/entity/shenron_sovereign.geo.json";
        try (var reader = new InputStreamReader(Objects.requireNonNull(
                ShenronDeathHeadSocket.class.getResourceAsStream(path)), StandardCharsets.UTF_8)) {
            var geometry = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("minecraft:geometry")
                    .get(0).getAsJsonObject();
            Map<String, Joint> rig = new HashMap<>();
            for (var element : geometry.getAsJsonArray("bones")) {
                var bone = element.getAsJsonObject();
                if (!bone.has("pivot")) continue;
                var pivot = bone.getAsJsonArray("pivot");
                rig.put(bone.get("name").getAsString(), new Joint(bone.has("parent") ? bone.get("parent").getAsString() : null,
                        new Vector3f(-pivot.get(0).getAsFloat() / 16, pivot.get(1).getAsFloat() / 16,
                                pivot.get(2).getAsFloat() / 16)));
            }
            var result = new Matrix4f();
            applyParentPose(rig, rig.get(LOCATOR).parent, result);
            return new Vec3(result.transformPosition(new Vector3f(rig.get(LOCATOR).pivot)));
        } catch (java.io.IOException failure) {
            throw new IllegalStateException("Unable to load Sovereign reward socket", failure);
        }
    }

    private static void applyParentPose(Map<String, Joint> rig, String joint, Matrix4f pose) {
        if (joint == null) return;
        var bone = Objects.requireNonNull(rig.get(joint), joint);
        applyParentPose(rig, bone.parent, pose);
        float pitch = switch (joint) {
            case "body" -> BODY_PITCH;
            case "head" -> HEAD_PITCH;
            default -> 0;
        };
        if (pitch != 0)
            pose.translate(bone.pivot).rotateX((float) Math.toRadians(pitch)).translate(new Vector3f(bone.pivot).negate());
    }
}

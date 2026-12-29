package com.bich.shenron.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.cache.object.GeoQuad;
import software.bernie.geckolib.cache.object.GeoVertex;
import software.bernie.geckolib.util.RenderUtil;

/** Deforms the existing UV-mapped quads by sharing edge vertices across the finger joints. */
final class LindverWingMembranes {
    private static final float JOIN_DISTANCE_SQUARED = .008F * .008F;
    private final Map<GeoBone, Patch> byBone = new IdentityHashMap<>();
    private final Vector3f normal = new Vector3f();
    private final Vector3f edge = new Vector3f();
    private BakedGeoModel baked;
    private Patch[] patches = {};
    private Corner[][] seams = {};

    void begin(BakedGeoModel model) {
        if (baked != model) rebuild(model);
        for (Patch patch : patches) patch.visible = false;
    }

    private void rebuild(BakedGeoModel model) {
        baked = model;
        byBone.clear();
        Map<String, Patch> named = new HashMap<>();
        PoseStack bindPose = new PoseStack();
        for (GeoBone bone : model.topLevelBones()) addPatches(bone, named, bindPose);
        patches = named.values().toArray(Patch[]::new);
        for (String side : new String[]{"Left_Wing_", "Right_Wing_"}) {
            join(named.get(side + "Root_mo_1"), named.get(side + "mo_1_1"));
            join(named.get(side + "mo_2_1"), named.get(side + "mo_2_1_1"));
            for (int finger = 3; finger <= 5; finger++) {
                String name = side + "mo_" + finger;
                Patch innerLeading = named.get(name + "_1");
                Patch innerTrailing = named.get(name + "_2");
                Patch outerLeading = named.get(name + "_1_1");
                Patch outerTrailing = named.get(name + "_1_2");
                join(innerLeading, outerLeading);
                join(innerTrailing, outerTrailing);
                join(innerLeading, innerTrailing);
                join(outerLeading, outerTrailing);
            }
        }
        Map<Corner, ArrayList<Corner>> groups = new IdentityHashMap<>();
        for (Patch patch : patches) {
            for (Corner corner : patch.corners) {
                groups.computeIfAbsent(corner.root(), key -> new ArrayList<>(4)).add(corner);
            }
        }
        seams = groups.values().stream().filter(group -> group.size() > 1)
                .map(group -> group.toArray(Corner[]::new)).toArray(Corner[][]::new);
    }

    private void addPatches(GeoBone bone, Map<String, Patch> patches, PoseStack pose) {
        String name = bone.getName();
        if ((name.startsWith("Left_Wing_") || name.startsWith("Right_Wing_"))
                && name.contains("_mo_") && bone.getCubes().size() == 1) {
            GeoCube cube = bone.getCubes().getFirst();
            GeoQuad face = null;
            for (GeoQuad quad : cube.quads()) {
                if (quad == null) continue;
                if (face != null) {
                    face = null;
                    break;
                }
                face = quad;
            }
            if (face != null) {
                Patch patch = new Patch(cube, face, pose);
                byBone.put(bone, patch);
                patches.put(name, patch);
            }
        }
        for (GeoBone child : bone.getChildBones()) addPatches(child, patches, pose);
    }

    private static void join(Patch a, Patch b) {
        if (a == null || b == null) return;
        for (Corner first : a.corners) {
            for (Corner second : b.corners) {
                if (first.bind.distanceSquared(second.bind) <= JOIN_DISTANCE_SQUARED)
                    first.root().parent = second.root();
            }
        }
    }

    boolean capture(PoseStack pose, GeoBone bone) {
        Patch patch = byBone.get(bone);
        if (patch == null) return false;
        if (!bone.isHidden()) {
            patch.visible = true;
            Matrix4f matrix = pose.last().pose();
            for (Corner corner : patch.corners) matrix.transformPosition(corner.bind, corner.position);
        }
        return true;
    }

    void draw(VertexConsumer buffer, int light, int overlay, int color) {
        for (Corner[] seam : seams) {
            float x = 0, y = 0, z = 0;
            int count = 0;
            for (Corner corner : seam) {
                if (!corner.patch.visible) continue;
                x += corner.position.x;
                y += corner.position.y;
                z += corner.position.z;
                count++;
            }
            if (count < 2) continue;
            for (Corner corner : seam) {
                if (corner.patch.visible) corner.position.set(x / count, y / count, z / count);
            }
        }
        for (Patch patch : patches) {
            if (!patch.visible) continue;
            Corner[] c = patch.corners;
            triangle(buffer, c[0], c[1], c[2], light, overlay, color);
            triangle(buffer, c[0], c[2], c[3], light, overlay, color);
        }
    }

    private void triangle(VertexConsumer buffer, Corner a, Corner b, Corner c, int light, int overlay, int color) {
        b.position.sub(a.position, normal).cross(c.position.sub(a.position, edge));
        if (normal.lengthSquared() < 1e-10F) return;
        normal.normalize();
        vertex(buffer, a, light, overlay, color);
        vertex(buffer, b, light, overlay, color);
        vertex(buffer, c, light, overlay, color);
        vertex(buffer, c, light, overlay, color); // Entity materials use quad buffers.
    }

    private void vertex(VertexConsumer buffer, Corner c, int light, int overlay, int color) {
        buffer.addVertex(c.position.x, c.position.y, c.position.z, color, c.u, c.v,
                overlay, light, normal.x, normal.y, normal.z);
    }

    private static final class Patch {
        private final Corner[] corners = new Corner[4];
        private boolean visible;

        private Patch(GeoCube cube, GeoQuad face, PoseStack pose) {
            pose.pushPose();
            RenderUtil.translateToPivotPoint(pose, cube);
            RenderUtil.rotateMatrixAroundCube(pose, cube);
            RenderUtil.translateAwayFromPivotPoint(pose, cube);
            for (int i = 0; i < corners.length; i++) corners[i] = new Corner(this, face.vertices()[i], pose.last().pose());
            pose.popPose();
        }
    }

    private static final class Corner {
        private final Patch patch;
        private final Vector3f bind = new Vector3f();
        private final Vector3f position = new Vector3f();
        private final float u, v;
        private Corner parent = this;

        private Corner(Patch patch, GeoVertex vertex, Matrix4f transform) {
            this.patch = patch;
            transform.transformPosition(vertex.position(), bind);
            u = vertex.texU();
            v = vertex.texV();
        }

        private Corner root() {
            if (parent != this) parent = parent.root();
            return parent;
        }
    }
}

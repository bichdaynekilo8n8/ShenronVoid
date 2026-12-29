package com.bich.shenron.client.renderer;

import com.bich.shenron.world.fracture.GuardianAwakening;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.IOException;
import java.util.Arrays;
import java.util.Locale;

/** Projects the order of reconstruction onto the UV islands of the actual model. */
final class GuardianMorphAtlas {
    private final int width, height;
    private final float[] arrival;
    private int uSize, vSize;

    private GuardianMorphAtlas(int width, int height) {
        this.width = width;
        this.height = height;
        this.arrival = new float[width * height];
        Arrays.fill(arrival, .52F);
    }

    static float[] bake(GuardianAwakening profile, boolean awakened, ResourceManager resources, int w, int h) throws IOException {
        var atlas = new GuardianMorphAtlas(w, h);
        if (awakened) atlas.readRig(profile, resources);
        else atlas.vanilla(profile);
        return atlas.arrival;
    }

    private void size(int u, int v) {
        uSize = u;
        vSize = v;
    }

    private void face(double u, double v, double du, double dv, double rank, double falloff, boolean alongU) {
        if (du == 0 || dv == 0) return;
        int x0 = Math.max(0, (int)Math.floor(Math.min(u, u + du) * width / uSize));
        int x1 = Math.min(width, (int)Math.ceil(Math.max(u, u + du) * width / uSize));
        int y0 = Math.max(0, (int)Math.floor(Math.min(v, v + dv) * height / vSize));
        int y1 = Math.min(height, (int)Math.ceil(Math.max(v, v + dv) * height / vSize));
        for (int y = y0; y < y1; y++) for (int x = x0; x < x1; x++) {
            double local = alongU ? ((x + .5) * uSize / width - u) / du : ((y + .5) * vSize / height - v) / dv;
            arrival[y * width + x] = (float)(rank + falloff * Math.clamp(local, 0, 1));
        }
    }

    private void box(double u, double v, double x, double y, double z, double rank, double falloff, boolean alongU) {
        face(u + z, v, 2 * x, z, rank, falloff * .31, alongU);
        face(u, v + z, y == 0 ? 0 : z, y, rank, falloff, alongU);
        face(u + z, v + z, x, y, rank, falloff, alongU);
        face(u + z + x, v + z, z, y, rank, falloff, alongU);
        face(u + 2 * z + x, v + z, x, y, rank, falloff, alongU);
    }

    private void readRig(GuardianAwakening profile, ResourceManager resources) throws IOException {
        if (profile == GuardianAwakening.VOID) return;
        String path = profile == GuardianAwakening.SCULK ? "geo/entity/abyssal_warden.geo.json" : "guardians/wither.json";
        var resource = resources.getResource(GuardianModels.id(path));
        if (resource.isEmpty()) return;
        JsonObject model;
        try (var reader = resource.get().openAsReader()) {
            model = JsonParser.parseReader(reader).getAsJsonObject();
        }
        if (profile == GuardianAwakening.SCULK) {
            var geo = model.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
            var description = geo.getAsJsonObject("description");
            size(description.get("texture_width").getAsInt(), description.get("texture_height").getAsInt());
            for (var entry : geo.getAsJsonArray("bones")) {
                var bone = entry.getAsJsonObject();
                if (!bone.has("cubes")) continue;
                double rank = sculk(bone.get("name").getAsString());
                for (var cube : bone.getAsJsonArray("cubes")) {
                    var uv = cube.getAsJsonObject().get("uv");
                    if (uv == null) continue;
                    if (uv.isJsonArray()) {
                        var t = uv.getAsJsonArray();
                        var extent = cube.getAsJsonObject().getAsJsonArray("size");
                        box(t.get(0).getAsDouble(), t.get(1).getAsDouble(), extent.get(0).getAsDouble(),
                                extent.get(1).getAsDouble(), extent.get(2).getAsDouble(), rank, .18, false);
                    } else for (var side : uv.getAsJsonObject().entrySet()) {
                        var uvFace = side.getValue().getAsJsonObject();
                        var t = uvFace.getAsJsonArray("uv");
                        var extent = uvFace.getAsJsonArray("uv_size");
                        if (t != null && extent != null) face(t.get(0).getAsDouble(), t.get(1).getAsDouble(),
                                extent.get(0).getAsDouble(), extent.get(1).getAsDouble(), rank, .18, false);
                    }
                }
            }
            return;
        }
        var size = model.getAsJsonArray("size");
        size(size.get(0).getAsInt(), size.get(1).getAsInt());
        var parts = model.getAsJsonArray("parts");
        for (int i = 0; i < parts.size(); i++) {
            var part = parts.get(i).getAsJsonArray();
            String bone = part.get(1).getAsString().toLowerCase(Locale.ROOT);
            double rank = switch (bone) {
                case "body", "everything", "netherstar" -> .10;
                case "mhead" -> .33;
                case "lhead", "rhead" -> .53;
                case "tail" -> .36;
                default -> .71;
            };
            for (var entry : part.get(3).getAsJsonArray()) {
                var cube = entry.getAsJsonArray();
                box(cube.get(0).getAsDouble(), cube.get(1).getAsDouble(), cube.get(6).getAsDouble(),
                        cube.get(7).getAsDouble(), cube.get(8).getAsDouble(), rank, .17, false);
            }
        }
    }

    private static double sculk(String bone) {
        if (bone.equals("heart")) return .04;
        if (bone.startsWith("ribs") || bone.equals("torso") || bone.equals("hips")) return .15;
        if (bone.startsWith("arm") || bone.equals("head") || bone.startsWith("back_spine")) return .32;
        if (bone.startsWith("forearm") || bone.startsWith("leg") || bone.equals("jaw")) return .51;
        if (bone.startsWith("shin") || bone.startsWith("tendril")) return .64;
        return .76;
    }

    private void vanilla(GuardianAwakening profile) {
        switch (profile) {
            case SCULK -> {
                size(128, 128);
                box(0, 0, 18, 21, 11, .09, .23, false);
                box(90, 11, 9, 21, 0, .12, .15, false);
                box(0, 32, 16, 16, 10, .33, .17, false);
                box(52, 32, 16, 16, 0, .64, .23, true);
                box(58, 0, 16, 16, 0, .68, .22, true);
                box(44, 50, 8, 28, 8, .33, .48, false);
                box(0, 58, 8, 28, 8, .38, .47, false);
                box(76, 48, 6, 13, 6, .53, .30, false);
                box(76, 76, 6, 13, 6, .55, .30, false);
            }
            case SOUL -> {
                size(64, 64);
                box(0, 16, 20, 3, 3, .10, .35, true);
                box(0, 22, 3, 10, 3, .13, .40, false);
                box(24, 22, 11, 2, 2, .19, .22, true);
                box(12, 22, 3, 6, 3, .37, .38, false);
                box(0, 0, 8, 8, 8, .36, .18, false);
                box(32, 0, 6, 6, 6, .58, .25, false);
            }
            case VOID -> { }
        }
    }
}

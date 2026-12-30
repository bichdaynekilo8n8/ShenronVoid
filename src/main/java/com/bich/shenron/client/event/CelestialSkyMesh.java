package com.bich.shenron.client.event;

import java.util.ArrayList;
import java.util.List;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.EnumMap;
import java.util.zip.GZIPInputStream;
import net.minecraft.world.phys.Vec3;

/**
 * Static sky geometry. The nebula placements, horizon wrap and star atlas are
 * adapted from BetterEndSkyRenderer (MIT, see textures/sky/betterend/LICENSE).
 */
final class CelestialSkyMesh {
    enum Layer {
        VOID, HORIZON, NEBULA, FILAMENTS, DUST, STARS, GLINTS, FRACTURES,
        HALO, ACCRETION, CORE, FOREGROUND, METEOR, ECHO, PHASE5_VEIL, DEATH_VEIL;

        boolean textured() {
            return this == HORIZON || this == NEBULA || this == FILAMENTS || this == GLINTS;
        }
    }

    static final double[][] FRACTURES = {
            {1.96, .49, -.24}, {3.45, -.37, .55}, {4.94, .51, -.49}, {6.03, -.31, -.34}
    };
    private CelestialSkyMesh() {}

    record Vertex(float x, float y, float z, float u, float v, int tint) { }

    static void load(EnumMap<Layer, List<Vertex>> meshes, UnknownRealmAtmosphereConfig.Quality quality) {
        if (quality == UnknownRealmAtmosphereConfig.Quality.OFF) return;
        String file = "/assets/shenronvoid/models/vfx/sky_" + quality.name().toLowerCase(java.util.Locale.ROOT) + ".bin.gz";
        try (var stream = CelestialSkyMesh.class.getResourceAsStream(file)) {
            if (stream == null) throw new IOException("Missing " + file);
            try (var in = new DataInputStream(new GZIPInputStream(stream))) {
                for (var layer : Layer.values()) {
                    if (!layer.name().equals(in.readUTF())) throw new IOException("Unexpected sky layer");
                    int count = in.readInt();
                    if (count <= 0 || count > 100_000 || count % (layer.textured() ? 4 : 3) != 0)
                        throw new IOException("Invalid sky vertex count for " + layer);
                    var vertices = new ArrayList<Vertex>(count);
                    for (int i = 0; i < count; i++)
                        vertices.add(new Vertex(in.readFloat(), in.readFloat(), in.readFloat(),
                                in.readFloat(), in.readFloat(), in.readInt()));
                    meshes.put(layer, List.copyOf(vertices));
                }
                if (in.read() != -1) throw new IOException("Unexpected trailing sky data");
            }
        } catch (IOException failure) {
            meshes.clear();
            com.bich.shenron.ShenronMod.LOGGER.error("Invalid sky resource {}", file, failure);
        }
    }

    static Vec3 direction(double azimuth, double elevation) {
        double horizontal = Math.cos(elevation);
        return new Vec3(Math.cos(azimuth) * horizontal, Math.sin(elevation), Math.sin(azimuth) * horizontal);
    }
}

package com.bich.shenron.client.event;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.util.RandomSource;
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
    private static final double[][] CLOUDS = {
            {.16, .35, 25, 19, -.28}, {1.00, -.28, 30, 21, .41}, {1.98, .16, 32, 24, -.64},
            {2.96, -.52, 35, 25, .33}, {3.99, .34, 27, 22, .56}, {5.32, -.35, 29, 26, -.35},
            {5.47, .62, 19, 15, .37}, {2.74, .84, 22, 18, -.16},
            {.17, -.88, 21, 16, .24}, {3.78, -1.16, 26, 19, .86}
    };
    private static final int[] STAR_COLORS = {0xd3c4ff, 0xd8e7ff, 0x9fd9eb, 0xf6ebff, 0xaaabfc};
    private static final double CORE_RADIUS = 7.25;
    private static final double[] DISK_RADII = {7.45, 8.30, 9.80, 11.65, 13.50, 16.9, 20.5};
    private static final int[] DISK_COLORS = {0x00532c83, 0xaa8763cb, 0xe1d2b6ff, 0xb6685eb4,
            0x8c6d9fca, 0x562d214f, 0x00352c68};

    private CelestialSkyMesh() {}

    record Vertex(float x, float y, float z, float u, float v, int tint) { }

    static List<Vertex> build(Layer layer, UnknownRealmAtmosphereConfig.Quality quality) {
        boolean low = quality == UnknownRealmAtmosphereConfig.Quality.LOW;
        boolean high = quality == UnknownRealmAtmosphereConfig.Quality.HIGH;
        var mesh = new ArrayList<Vertex>();
        switch (layer) {
            case VOID -> dome(mesh, low ? 32 : 56, low ? 20 : 32);
            case HORIZON -> horizon(mesh, low ? 32 : 64);
            case NEBULA -> clouds(mesh, false, low ? 6 : CLOUDS.length, low ? 4 : high ? 9 : 6);
            case FILAMENTS -> clouds(mesh, true, CLOUDS.length, high ? 9 : 6);
            case DUST -> stars(mesh, low ? 430 : high ? 1700 : 1120, 0x614cebL, true);
            case STARS -> stars(mesh, low ? 170 : high ? 480 : 320, 0xbe36d8L, false);
            case GLINTS -> atlasStars(mesh, low ? 36 : high ? 180 : 96);
            case FRACTURES -> fractures(mesh, low);
            case HALO -> halo(mesh, low ? 54 : 100);
            case ACCRETION -> disk(mesh, low ? 70 : 144, false);
            case CORE -> core(mesh, low ? 64 : 124);
            case FOREGROUND -> disk(mesh, low ? 42 : 80, true);
            case METEOR -> meteor(mesh);
            case ECHO -> annulus(mesh, 50, .70, 1.0, 0x006f9bcf, 0x99c09bef);
            case PHASE5_VEIL -> upperVeil(mesh, false);
            case DEATH_VEIL -> upperVeil(mesh, true);
        }
        return List.copyOf(mesh);
    }

    private static void dome(List<Vertex> out, int sectors, int bands) {
        for (int row = 0; row < bands; row++) {
            double lo = Math.PI * (row / (double) bands - .5);
            double hi = Math.PI * ((row + 1.0) / bands - .5);
            for (int col = 0; col < sectors; col++) {
                double a = Math.TAU * col / sectors, b = Math.TAU * (col + 1.0) / sectors;
                Vec3 p = direction(a, lo), q = direction(b, lo);
                Vec3 r = direction(b, hi), s = direction(a, hi);
                skyPoint(out, p); skyPoint(out, q); skyPoint(out, r);
                skyPoint(out, p); skyPoint(out, r); skyPoint(out, s);
            }
        }
    }

    private static void skyPoint(List<Vertex> out, Vec3 d) {
        double horizon = Math.exp(-Math.pow(d.y / .31, 2));
        double band = Math.exp(-Math.pow((d.y * .91 + d.x * .33 - d.z * .25) / .38, 2));
        double wave = .52 + .25 * Math.sin(d.z * 7.6 + d.x * 4 - d.y * 9)
                + .20 * Math.cos(d.x * 12 - d.z * 6 + d.y * 5);
        double abyss = .5 + .5 * Math.cos(d.y * 9 + d.x * 2);
        int red = (int) (13 + 11 * horizon + 22 * band * wave + 5 * abyss);
        int green = (int) (9 + 11 * horizon + 11 * band * (1 - wave) + 5 * abyss);
        int blue = (int) (28 + 20 * horizon + 29 * band * wave + 9 * abyss);
        point(out, d.scale(88), 0xff000000 | red << 16 | green << 8 | blue);
    }

    private static void horizon(List<Vertex> out, int sectors) {
        // BetterEnd's horizon texture wraps once and feathers into both hemispheres.
        for (int col = 0; col < sectors; col++) {
            double a = Math.TAU * col / sectors, b = Math.TAU * (col + 1.0) / sectors;
            float left = col / (float) sectors, right = (col + 1F) / sectors;
            double leftFade = feather(left, .05), rightFade = feather(right, .05);
            for (int band = 0; band < 8; band++) {
                float t = band / 8F, u = (band + 1) / 8F;
                double lo = -.42 + .78 * t, hi = -.42 + .78 * u;
                double lower = feather(t, .25), upper = feather(u, .25);
                tex(out, direction(a, lo).scale(84), left, 1 - t, alpha(0xffffff, lower * leftFade));
                tex(out, direction(b, lo).scale(84), right, 1 - t, alpha(0xffffff, lower * rightFade));
                tex(out, direction(b, hi).scale(84), right, 1 - u, alpha(0xffffff, upper * rightFade));
                tex(out, direction(a, hi).scale(84), left, 1 - u, alpha(0xffffff, upper * leftFade));
            }
        }
    }

    private static void clouds(List<Vertex> out, boolean fine, int count, int cells) {
        for (int i = 0; i < count; i++) {
            double[] cloud = CLOUDS[i];
            Vec3 dir = direction(cloud[0] + (fine ? .24 : 0), cloud[1] + (fine ? -.09 : 0));
            Vec3 horizontal = right(dir);
            Vec3 vertical = horizontal.cross(dir);
            double turn = cloud[4] + (fine ? .82 : 0);
            Vec3 x = horizontal.scale(Math.cos(turn)).add(vertical.scale(Math.sin(turn)))
                    .scale(cloud[2] * (fine ? .78 : 1));
            Vec3 y = vertical.scale(Math.cos(turn)).subtract(horizontal.scale(Math.sin(turn)))
                    .scale(cloud[3] * (fine ? .80 : 1));
            Vec3 center = dir.scale(fine ? 77 : 81);
            for (int v = 0; v < cells; v++) for (int u = 0; u < cells; u++) {
                float left = u / (float) cells, right = (u + 1F) / cells;
                float top = v / (float) cells, bottom = (v + 1F) / cells;
                cloudPoint(out, center, x, y, left, top);
                cloudPoint(out, center, x, y, left, bottom);
                cloudPoint(out, center, x, y, right, bottom);
                cloudPoint(out, center, x, y, right, top);
            }
        }
    }

    private static void cloudPoint(List<Vertex> out, Vec3 center, Vec3 x, Vec3 y, float u, float v) {
        Vec3 p = center.add(x.scale(2 * u - 1)).add(y.scale(1 - 2 * v)).normalize().scale(81);
        tex(out, p, u, v, alpha(0xffffff, feather(u, .22) * feather(v, .22)));
    }

    private static double feather(double t, double width) {
        double edge = Math.min(1, Math.min(t, 1 - t) / width);
        return edge * edge * (3 - 2 * edge);
    }

    private static void upperVeil(List<Vertex> out, boolean death) {
        int bands = death ? 3 : 4;
        for (int row = 0; row < bands; row++) for (int col = 0; col < 16; col++) {
            double lo = Math.PI * .5 * (1 - row / (double) bands);
            double hi = Math.PI * .5 * (1 - (row + 1.0) / bands);
            double a = col * Math.TAU / 16, b = (col + 1) * Math.TAU / 16;
            int tint = 0xff000000 | (death ? row == 0 ? 0xe9e5ff : 0x806499 : 0x190b30);
            int edge = row == bands - 1 ? tint & 0xffffff : tint;
            quad(out, direction(a, lo).scale(96), direction(b, lo).scale(96),
                    direction(b, hi).scale(96), direction(a, hi).scale(96), tint, tint, edge, edge);
        }
    }

    private static void stars(List<Vertex> out, int count, long seed, boolean dust) {
        RandomSource random = RandomSource.create(seed);
        for (int i = 0; i < count; i++) {
            Vec3 dir = randomDirection(random, dust && i < count * .53);
            Vec3 x = right(dir);
            Vec3 y = x.cross(dir);
            double size = dust ? .046 + .128 * Math.pow(random.nextFloat(), 2)
                    : .072 + .220 * Math.pow(random.nextFloat(), 2);
            Vec3 center = dir.scale(dust ? 79 : 76);
            int tint = alpha(STAR_COLORS[random.nextInt(STAR_COLORS.length)],
                    (dust ? .19 : .30) + random.nextFloat() * (dust ? .52 : .62));
            diamond(out, center, x.scale(size), y.scale(size), tint);
        }
    }

    private static void atlasStars(List<Vertex> out, int count) {
        RandomSource random = RandomSource.create(0x8bc37f31);
        for (int i = 0; i < count; i++) {
            Vec3 dir = randomDirection(random, i % 3 == 0);
            Vec3 x = right(dir);
            double size = .14 + .78 * Math.pow(random.nextFloat(), 2.6);
            int row = random.nextInt(4);
            texturedCard(out, dir.scale(75), x.scale(size), x.cross(dir).scale(size),
                    .5F / 16, (row * 16 + .5F) / 64, 15.5F / 16, (row * 16 + 15.5F) / 64);
        }
    }

    private static Vec3 randomDirection(RandomSource random, boolean band) {
        double azimuth = random.nextDouble() * Math.TAU;
        double y = band ? (random.nextDouble() + random.nextDouble() - 1) * .51
                + .27 * Math.sin(azimuth + .7) : random.nextDouble() * 2 - 1;
        return direction(azimuth, Math.asin(y));
    }

    private static void fractures(List<Vertex> out, boolean low) {
        RandomSource random = RandomSource.create(0xf3917abL);
        for (int i = 0; i < FRACTURES.length; i++) {
            double[] config = FRACTURES[i];
            Vec3 dir = direction(config[0], config[1]);
            Vec3 horizontal = right(dir), vertical = horizontal.cross(dir);
            Vec3 forward = horizontal.scale(Math.cos(config[2])).add(vertical.scale(Math.sin(config[2])));
            Vec3 side = vertical.scale(Math.cos(config[2])).subtract(horizontal.scale(Math.sin(config[2])));
            Vec3 center = dir.scale(72);
            int n = low ? 7 : 11;
            Vec3 last = center.add(forward.scale(-7.2));
            for (int j = 1; j <= n; j++) {
                double t = j / (double) n;
                double crooked = (random.nextDouble() * 2 - 1) * 1.2 * Math.sin(Math.PI * t);
                Vec3 next = center.add(forward.scale(-7.2 + t * 14.4)).add(side.scale(crooked));
                double width = .12 + .47 * Math.sin(Math.PI * t);
                if (j != n / 2) crack(out, last, next, side, width, .53);
                if (j % 3 == 1 && j != 1) {
                    Vec3 bend = next.add(forward.scale(.72)).add(side.scale(j % 2 == 0 ? 1.45 : -1.25));
                    Vec3 tip = bend.add(forward.scale(.47)).add(side.scale(j % 2 == 0 ? .65 : -1.36));
                    crack(out, next, bend, forward, width * .46, .37);
                    crack(out, bend, tip, forward, width * .22, .27);
                    diamond(out, tip.add(side.scale(.35)), forward.scale(.17), side.scale(.11), 0x7793daef);
                }
                last = next;
            }
        }
    }

    private static void crack(List<Vertex> out, Vec3 a, Vec3 b, Vec3 side, double width, double strength) {
        Vec3 w = side.scale(width);
        gradient(out, a, b, b.add(w), a.add(w), alpha(0x814fbc, strength * .52), 0x00814fbc);
        gradient(out, a, b, b.subtract(w), a.subtract(w), alpha(0x6563b3, strength * .47), 0x006563b3);
        Vec3 edge = side.scale(width * .23);
        gradient(out, a, b, b.add(edge), a.add(edge), alpha(0xd3bcff, strength), alpha(0x8fa7df, strength * .40));
    }

    private static void halo(List<Vertex> out, int n) {
        annulus(out, n, 6.9, 9.6, 0xba804cad, 0x82543d8c);
        annulus(out, n, 9.6, 12.8, 0x82543d8c, 0x414d3d7d);
        annulus(out, n, 12.8, 17.3, 0x414d3d7d, 0x006362a8);
        arc(out, n / 2, -.01, 3.13, 8.6, 10.5, -.33, 0x7cb7a4ed, 0x008471b8);
        arc(out, n / 2, 3.23, 6.15, 8.7, 10.4, .18, 0x5e81a8d5, 0x004c4b98);
    }

    private static void core(List<Vertex> out, int n) {
        for (int i = 0; i < n; i++) {
            double a = i * Math.TAU / n, b = (i + 1.0) * Math.TAU / n;
            triangle(out, Vec3.ZERO, polar(CORE_RADIUS, a), polar(CORE_RADIUS, b), 0xff000000);
        }
        annulus(out, n, CORE_RADIUS, CORE_RADIUS + .13, 0xff160d20, 0xffeadbff);
        annulus(out, n, CORE_RADIUS + .13, CORE_RADIUS + .33, 0xffeadbff, 0x83b896f4);
        annulus(out, n, CORE_RADIUS + .33, CORE_RADIUS + .82, 0x83b896f4, 0x0085a1ff);
    }

    private static void disk(List<Vertex> out, int n, boolean front) {
        double start = front ? 3.20 : 0, end = front ? 6.23 : Math.TAU;
        for (int i = 0; i < n; i++) {
            double a = start + (end - start) * i / n, b = start + (end - start) * (i + 1) / n;
            for (int ring = 0; ring < DISK_RADII.length - 1; ring++) {
                if (front && ring > 2) break;
                double inner = DISK_RADII[ring], outer = DISK_RADII[ring + 1];
                double wa = .15 * Math.sin(a * 6 + ring), wb = .15 * Math.sin(b * 6 + ring);
                quad(out, polar(inner + wa, a), polar(inner + wb, b),
                        polar(outer + wb, b), polar(outer + wa, a),
                        diskColor(a, ring, front), diskColor(b, ring, front),
                        diskColor(b, ring + 1, front), diskColor(a, ring + 1, front));
            }
        }
        if (front) return;
        for (int stream = 0; stream < 12; stream++) {
            double startAngle = stream * Math.TAU / 12;
            Vec3 last = polar(8.6 + stream % 3, startAngle);
            for (int i = 1; i <= 24; i++) {
                double u = i / 24.0;
                Vec3 next = polar(8.6 + stream % 3 + 10.5 * u, startAngle + u * 1.42);
                Vec3 widen = next.normalize().scale(.095 + .17 * u);
                int tint = alpha(stream % 3 == 0 ? 0xeaddff : 0xb0abff, .65 * Math.sin(Math.PI * u));
                gradient(out, last, next, next.add(widen), last.add(widen), tint, tint & 0xffffff);
                last = next;
            }
        }
    }

    private static int diskColor(double angle, int ring, boolean front) {
        double speed = .72 + .16 * Math.cos(angle * 5 + ring * 1.18) + .11 * Math.sin(angle * 17 - ring * 1.24);
        int tint = DISK_COLORS[ring];
        return alpha(tint, (tint >>> 24) / 255.0 * speed * (front ? .58 : .96));
    }

    private static void meteor(List<Vertex> out) {
        Vec3 head = Vec3.ZERO, tail = new Vec3(-9, -.23, 0);
        quad(out, tail, tail.add(0, .032, 0), head.add(0, .22, 0), head.add(0, -.22, 0),
                0x003573bd, 0x003573bd, 0xbba9e1fc, 0xbbdabdf9);
        triangle(out, new Vec3(-6, -.094, 0), new Vec3(-.02, .079, 0), new Vec3(.28, 0, 0), 0xcce6dcff);
        diamond(out, head, new Vec3(.36, 0, 0), new Vec3(0, .39, 0), 0xfff2eeff);
    }

    private static void annulus(List<Vertex> out, int n, double a, double b, int inner, int outer) {
        arc(out, n, 0, Math.TAU, a, b, 0, inner, outer);
    }

    private static void arc(List<Vertex> out, int n, double a, double b, double in,
                            double outer, double shift, int near, int far) {
        for (int i = 0; i < n; i++) {
            double t = a + (b - a) * i / n, u = a + (b - a) * (i + 1) / n;
            gradient(out, polar(in, t).add(0, shift, 0), polar(in, u).add(0, shift, 0),
                    polar(outer, u).add(0, shift, 0), polar(outer, t).add(0, shift, 0), near, far);
        }
    }

    static Vec3 direction(double azimuth, double elevation) {
        double horizontal = Math.cos(elevation);
        return new Vec3(Math.cos(azimuth) * horizontal, Math.sin(elevation), Math.sin(azimuth) * horizontal);
    }

    private static Vec3 right(Vec3 d) { return new Vec3(-d.z, 0, d.x).normalize(); }
    private static Vec3 polar(double r, double a) { return new Vec3(r * Math.cos(a), r * Math.sin(a), 0); }
    private static int alpha(int rgb, double a) { return ((int) Math.round(a * 255) << 24) | (rgb & 0xffffff); }

    private static void texturedCard(List<Vertex> out, Vec3 center, Vec3 x, Vec3 y,
                                     float u0, float v0, float u1, float v1) {
        tex(out, center.subtract(x).add(y), u0, v0);
        tex(out, center.subtract(x).subtract(y), u0, v1);
        tex(out, center.add(x).subtract(y), u1, v1);
        tex(out, center.add(x).add(y), u1, v0);
    }

    private static void diamond(List<Vertex> out, Vec3 center, Vec3 x, Vec3 y, int tint) {
        Vec3 a = center.add(x), b = center.add(y), c = center.subtract(x), d = center.subtract(y);
        int edge = tint & 0xffffff;
        for (int i = 0; i < 4; i++) {
            point(out, center, tint);
            point(out, i == 0 ? a : i == 1 ? b : i == 2 ? c : d, edge);
            point(out, i == 0 ? b : i == 1 ? c : i == 2 ? d : a, edge);
        }
    }

    private static void gradient(List<Vertex> out, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int near, int far) {
        quad(out, a, b, c, d, near, near, far, far);
    }

    private static void quad(List<Vertex> out, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int ca, int cb, int cc, int cd) {
        point(out, a, ca); point(out, b, cb); point(out, c, cc);
        point(out, a, ca); point(out, c, cc); point(out, d, cd);
    }

    private static void triangle(List<Vertex> out, Vec3 a, Vec3 b, Vec3 c, int tint) {
        point(out, a, tint); point(out, b, tint); point(out, c, tint);
    }

    private static void point(List<Vertex> out, Vec3 p, int tint) {
        tex(out, p, .5F, .5F, tint);
    }

    private static void tex(List<Vertex> out, Vec3 p, float u, float v) {
        tex(out, p, u, v, 0xffffffff);
    }

    private static void tex(List<Vertex> out, Vec3 p, float u, float v, int tint) {
        out.add(new Vertex((float) p.x, (float) p.y, (float) p.z, u, v, tint));
    }
}

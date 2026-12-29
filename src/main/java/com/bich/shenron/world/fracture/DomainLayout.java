package com.bich.shenron.world.fracture;

/** Encoded dimensions keep the permanent shell stable across config changes. */
record DomainLayout(boolean ruin, int radius, int height, int slot, int x, int floor, int z) {
    // The cell codec is retained only for old vault saves and their generator.
    DomainLayout(boolean ruin, int radius, int height, int slot) {
        this(ruin,radius,height,slot,(slot*128+radius-(ruin?RUIN_RADIUS:ABYSS_RADIUS))*CELL,
                FLOOR,(height-(ruin?RUIN_HEIGHT:ABYSS_HEIGHT))*CELL);
    }
    static int floor(boolean ruin, int originY, int height, int min, int max) {
        int thickness = ruin ? 8 : 6;
        int low = min + 5 + thickness;
        int high = (ruin ? Math.min(max,123) : max) - height + thickness;
        if (low > high) throw new IllegalArgumentException("Domain exceeds safe build height");
        return Math.clamp(originY - (ruin ? 7 : 0),low,high);
    }
    boolean contains(int bx, int by, int bz) {
        if (by < floor-thickness() || by >= floor+top()+thickness()
                || Math.abs(bx-x)>radius || Math.abs(bz-z)>radius) return false;
        double d = Math.hypot(bx+.5-x,bz+.5-z);
        return d <= radius && by < floor+outerRoof(d);
    }
    static final int FLOOR = 64, CELL = 512, MAX_SLOTS = 64;
    static final int MIN_RADIUS = 40, MAX_RADIUS = 112, MIN_HEIGHT = 36, MAX_HEIGHT = 144;
    static final int ABYSS_RADIUS = 64, RUIN_RADIUS = 80, ABYSS_HEIGHT = 48, RUIN_HEIGHT = 96;
    enum Tile {
        VEIN, SCULK, GLOW, CATALYST, SENSOR, CALIBRATED, SHRIEKER,
        OBSIDIAN, CRYING, BASALT, BLACKSTONE, BRICK, CRACK, SAND, SOIL, ROSE, FLAME, EMBER
    }
    interface Brush { void put(int beat, int x, int y, int z, Tile tile); }

    DomainLayout {
        if (slot < -1 || slot >= MAX_SLOTS || radius < MIN_RADIUS || radius > MAX_RADIUS
                || height < MIN_HEIGHT || height > MAX_HEIGHT) throw new IllegalArgumentException("Invalid arena cell");
    }

    static int cell(int coordinate) { return Math.floorDiv(coordinate + CELL / 2, CELL); }
    static DomainLayout at(boolean ruin, int x, int z) {
        int encoded = cell(x) + (ruin ? RUIN_RADIUS : ABYSS_RADIUS);
        int h = cell(z) + (ruin ? RUIN_HEIGHT : ABYSS_HEIGHT);
        int r = Math.floorMod(encoded, 128), slot = Math.floorDiv(encoded, 128);
        return r < MIN_RADIUS || r > MAX_RADIUS || slot < 0 || slot >= MAX_SLOTS || h < MIN_HEIGHT || h > MAX_HEIGHT
                ? null : new DomainLayout(ruin, r, h, slot);
    }

    int thickness() { return ruin ? 8 : 6; }
    int inner() { return radius - thickness(); }
    int top() { return height - 2 * thickness(); }
    // A flat combat floor under a ribbed vault. All columns have a continuous roof.
    int roof(double distance) {
        double u = Math.min(1, distance / inner());
        double curve = ruin ? .33 * u * u * u : .68 * (1 - Math.sqrt(Math.max(0, 1 - u * u)));
        return (int)Math.round(top() * (1 - curve));
    }

    // Offset the roof along the local normal. A vertical-only offset can leave a
    // horizontal hole between two adjacent columns on a steep, high vault.
    int outerRoof(double distance) {
        int shell = thickness();
        int high = roof(distance) + shell;
        for (int inset = 1; inset <= shell; inset++)
            high = Math.max(high, roof(Math.max(0, distance - inset))
                    + (int)Math.ceil(Math.sqrt(shell * shell - inset * inset)));
        return high;
    }
    boolean inside(double x0, double y0, double z0, double x1, double y1, double z1) {
        double dx = Math.max(Math.abs(x0), Math.abs(x1));
        double dz = Math.max(Math.abs(z0), Math.abs(z1));
        double d2 = dx * dx + dz * dz;
        if (!(y0 >= -1e-5 && d2 <= (double)inner() * inner())) return false;
        // Use the outermost overlapping voxel centre as well as the mathematical dome.
        double vx = Math.ceil(dx - 1e-7) - .5, vz = Math.ceil(dz - 1e-7) - .5;
        double edge = Math.sqrt(Math.max(d2, vx * vx + vz * vz));
        return edge <= inner() && y1 <= roof(edge) + 1e-5;
    }

    static int hash(int x, int z) {
        int n = x * 0x1f1f1f1f ^ z * 0x51e61379;
        n ^= n >>> 16;
        n *= 0x7feb352d;
        return (n ^ n >>> 15) & 0x7fffffff;
    }

    int catalyst(int x, int z) {
        int ring = inner() / 2;
        if (z == 0 && x == ring) return 1;
        if (z == 0 && x == -ring) return 2;
        return x == 0 && z == ring ? 4 : 0;
    }

    // Exactly one protected floor tile in each decorated chunk is placed last.
    // Its presence lets recovery distinguish a finished chunk from an interrupted save.
    static boolean marker(int x, int z) {
        return ((x >= 0 ? x : ~x) & 15) == 0 && ((z >= 0 ? z : ~z) & 15) == 0;
    }
    // A sparse, reproducible second skin. Beats are canonical cinematic ticks.
    // No floor or obstacle is ever written into the two spawn lanes.
    void paint(int x, int z, Brush brush) {
        double d = Math.hypot(x + .5, z + .5);
        if (d > inner()) return;
        int ceiling = roof(d), noise = hash(x, z);
        double u = d / inner(), a = Math.atan2(z + .5, x + .5);
        if (ruin) palace(x, z, d, u, a, ceiling, noise, brush);
        else cavern(x, z, d, u, a, ceiling, noise, brush);
    }

    private void cavern(int x, int z, double d, double u, double a, int ceiling, int n, Brush b) {
        boolean fault = Math.abs(Math.sin(a * 4 + .11 * d + .24 * Math.cos(z * .53))) * d < 1.3;
        if (fault || n % 11 == 0 || marker(x, z))
            b.put(marker(x, z) ? 239 : 40 + (int)(u * 55), x, -1, z, fault ? Tile.GLOW : Tile.SCULK);
        if (catalyst(x, z) != 0) {
            b.put(91, x, 0, z, Tile.CATALYST);
            return;
        }
        if (u < .36 || Math.abs(x) < 3 || Math.abs(z) < 3 || Math.abs(x) <= 7 && z >= -22 && z <= -11) return;
        double root = Math.abs(Math.sin(6 * a + .078 * d + .38 * Math.sin(x * .16))) * d / 6;
        int spike = n % 157 == 0 ? 3 + n % 7 : 0;
        int foot = Math.max(spike, (int)Math.max(0, (2.6 - root) * (u * 2.8 - .55)));
        // Offset opposing arches leave a broad path down the middle of the rib cage.
        boolean rib = Math.floorMod(z + (x > 0 ? 0 : 2), 11) <= 1 && Math.abs(z) < inner() * .76;
        double vein = Math.sin(a * 9 + .18 * Math.cos(z * .12));
        boolean pillar = u > .71 && u < .79 && Math.abs(vein) < .165;
        int crown = Math.min(ceiling - 5, n % 13 == 0 ? 2 + n % 6 : 0);
        if (u > .93) foot = Math.max(foot, (int)(ceiling * (.15 + .08 * Math.cos(9 * a))));
        if (foot == 0 && !pillar && !rib && u < .93) {
            Tile bud = n % 179 == 0 ? Tile.SHRIEKER : n % 137 == 0 ? Tile.CALIBRATED
                    : n % 73 == 0 ? Tile.SENSOR : n % 17 == 0 ? Tile.VEIN : null;
            if (bud != null) b.put(89, x, 0, z, bud);
        }
        for (int y = 0; y < ceiling; y++) {
            double t = (double)y / ceiling;
            boolean arch = rib && Math.abs(Math.abs(x) - inner() * (.76 - .51 * t * t)) < 1.36;
            boolean wall = u > .969 + .018 * Math.sin(a * 13 + y * .21);
            if (y < foot || pillar || arch || wall || y >= ceiling - crown) {
                int beat = y < foot && u < .93 ? 47 + (int)(u * 23) + y * 2
                        : y >= ceiling - crown ? 181 + n % 36 : 100 + (int)(t * 78);
                b.put(beat, x, y, z, (arch && (y + z) % 7 == 0 || (n + y * 31) % 71 == 0) ? Tile.GLOW : Tile.SCULK);
            }
        }
    }

    private void palace(int x, int z, double d, double u, double a, int ceiling, int n, Brush b) {
        int ax = Math.abs(x), az = Math.abs(z);
        boolean fissure = d * Math.abs(Math.sin(5 * a + .045 * d + .15 * Math.sin(z * .37))) < 1.24;
        boolean aisle = ax <= 5 || az <= 5;
        boolean rim = Math.abs(d - inner() * .67) < .8;
        boolean pyre = !aisle && u > .64 && n % 109 == 0;
        if (marker(x, z) || pyre || fissure || rim || aisle && (ax == 5 || az == 5))
            b.put(marker(x, z) ? 279 : 120 + (int)(u * 31), x, -1, z, pyre ? Tile.SOIL
                    : fissure ? Tile.EMBER : rim ? Tile.CRYING : Tile.OBSIDIAN);
        if (ax <= 7 && z >= -22 && z <= -11) return;
        // Broad stepped dais, flared arms, seven spires and a recessed seat.
        int throne = 0;
        if (ax <= 12 && az <= 10) {
            throne = Math.max(1, Math.min(4, Math.min(13 - ax, 11 - az)));
            if (ax <= 8 && z >= -4 && z <= 7) throne = 6;
            if (ax >= 6 && ax <= 8 && z >= -5 && z <= 7) throne = 10 - Math.max(0, -z - 2);
            if (ax <= 9 && z >= 5 && z <= 7)
                throne = 17 - ax / 2 + (ax % 3 == 0 ? 6 : 0);
        }
        double arc = Math.abs(Math.sin(a * 8)) * d / 8;
        double column = Math.hypot(d - inner() * .72, arc);
        boolean outer = u > .95 && Math.cos(16 * a) > .09;
        boolean fossil = u > .55 && Math.floorMod(z, 13) < 2 && az < inner() * .6;
        if (throne == 0 && column > 4 && !outer && !fossil && !pyre && u < .89) return;
        for (int y = 0; y < ceiling; y++) {
            int gap = ceiling - y;
            boolean rib = fossil && y < 16 && Math.abs(ax - inner() * .81 + .043 * y * y) < 1.12;
            boolean pillar = column < (y < 3 || gap < 5 ? 4 : 2.25);
            Tile tile;
            if (y < throne) tile = y == throne - 1 || ax == 6 && y > 6 ? Tile.CRYING
                    : ax % 3 == 0 && z == 5 && y > 7 ? Tile.EMBER : y < 4 ? Tile.BRICK : Tile.OBSIDIAN;
            else if (pillar) tile = y % 12 < 2 ? Tile.CRYING : column < 1 ? Tile.OBSIDIAN : Tile.BASALT;
            else if (rib) tile = Tile.BASALT;
            else if (outer || u > .89 && gap <= 2) tile = (y + n) % 19 == 0 ? Tile.CRACK
                    : y % 9 == 0 ? Tile.OBSIDIAN : (n & 1) == 0 ? Tile.BRICK : Tile.BLACKSTONE;
            // Soul sand has a lowered collision surface. Place it above a full supporting floor.
            else if (pyre && y == 0) tile = n % 2 == 0 ? Tile.FLAME : Tile.SAND;
            else if (pyre && y == 1 && n % 2 != 0) tile = Tile.ROSE;
            else continue;
            int beat = gap < 6 ? 201 + n % 50 : 134 + (int)(60.0 * y / ceiling);
            b.put(beat, x, y, z, tile);
        }
    }
}

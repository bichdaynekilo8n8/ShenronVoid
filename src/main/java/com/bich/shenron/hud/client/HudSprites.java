package com.bich.shenron.hud.client;

/** Pixel rectangles in boss_fx.png, with two transparent guard texels per side. */
public final class HudSprites {
    private HudSprites() {}
    public record Sprite(int x, int y, int w, int h) {}
    public static final Sprite BASE = new Sprite(2, 2, 1024, 200);
    public static final Sprite FRAME = new Sprite(2, 206, 1024, 200);
    public static final Sprite HP = new Sprite(2, 2026, 835, 15);
    public static final Sprite DEPLETED = new Sprite(626, 1452, 729, 27);
    public static final Sprite SHARD = new Sprite(1937, 434, 16, 16);
    public static final Sprite SPARK = new Sprite(1957, 434, 16, 16);
    public static final Sprite[] RUNE = {
            new Sprite(1070, 1038, 16, 16),
            new Sprite(1070, 1058, 16, 16),
            new Sprite(2, 1044, 16, 16),
            new Sprite(22, 1044, 16, 16)
    };
    public static final Sprite IRIS = new Sprite(922, 984, 80, 50);
    public static final Sprite IRIS_LIGHT = new Sprite(1006, 984, 80, 50);
    public static final Sprite PUPIL = new Sprite(150, 1426, 8, 34);
    public static final Sprite REFLEX = new Sprite(2031, 218, 13, 4);
    public static final Sprite[] LID = {
            new Sprite(1943, 218, 80, 50),
            new Sprite(1943, 272, 80, 50),
            new Sprite(626, 1529, 80, 50),
            new Sprite(710, 1529, 80, 50),
            new Sprite(794, 1529, 80, 50),
            new Sprite(878, 1529, 80, 50),
            new Sprite(1937, 326, 80, 50),
            new Sprite(1937, 380, 80, 50)
    };
    public static final Sprite BODY = new Sprite(2, 614, 1085, 164);
    public static final Sprite[] WING = {
            new Sprite(1030, 118, 179, 164),
            new Sprite(1762, 118, 177, 164)
    };
    public static final Sprite[] VEIN = {
            new Sprite(1030, 286, 179, 164),
            new Sprite(1213, 118, 179, 164),
            new Sprite(1396, 118, 179, 164),
            new Sprite(1579, 118, 179, 164),
            new Sprite(1213, 286, 177, 164),
            new Sprite(1394, 286, 177, 164),
            new Sprite(1575, 286, 177, 164),
            new Sprite(1756, 286, 177, 164)
    };
    public static final Sprite FRACTURE = new Sprite(2, 782, 1085, 164);
    public static final Sprite[] HORN = {
            new Sprite(1091, 454, 144, 200),
            new Sprite(1683, 658, 144, 200)
    };
    public static final Sprite[] GILT = {
            new Sprite(1239, 454, 144, 200),
            new Sprite(1831, 658, 144, 200)
    };
    public static final Sprite[] CRACK = {
            new Sprite(1387, 454, 144, 200),
            new Sprite(1535, 454, 144, 200),
            new Sprite(1683, 454, 144, 200),
            new Sprite(1831, 454, 144, 200),
            new Sprite(1091, 658, 144, 200),
            new Sprite(1239, 658, 144, 200),
            new Sprite(1387, 658, 144, 200),
            new Sprite(1535, 658, 144, 200),
            new Sprite(1091, 862, 144, 200),
            new Sprite(1239, 862, 144, 200),
            new Sprite(1387, 862, 144, 200),
            new Sprite(1535, 862, 144, 200),
            new Sprite(1683, 862, 144, 200),
            new Sprite(1831, 862, 144, 200),
            new Sprite(2, 1066, 144, 200),
            new Sprite(2, 1270, 144, 200)
    };
    public static final Sprite RIM = new Sprite(2, 410, 1024, 200);
    public static final Sprite[] RAIL = {
            new Sprite(841, 2026, 840, 6),
            new Sprite(841, 2036, 840, 6),
            new Sprite(626, 1519, 840, 6)
    };
    public static final Sprite FLOW = new Sprite(2, 1998, 1024, 24);
    public static final Sprite SWEEP = new Sprite(626, 1483, 192, 32);
    public static final Sprite GLOW = new Sprite(462, 1666, 128, 128);
    public static final Sprite STAR = new Sprite(1943, 118, 96, 96);
    public static final Sprite RING = new Sprite(2, 1474, 160, 160);
    public static final Sprite WAVE = new Sprite(1091, 2, 920, 112);
    public static final Sprite SEGMENTS = new Sprite(150, 950, 900, 30);
    public static final Sprite[] GEM = {
            new Sprite(1030, 2, 48, 64),
            new Sprite(1030, 454, 48, 64),
            new Sprite(1030, 522, 48, 64),
            new Sprite(1979, 434, 48, 64)
    };
    public static final Sprite CROWN = new Sprite(626, 1404, 480, 44);
    public static final Sprite[] ARC = {
            new Sprite(2, 984, 456, 56),
            new Sprite(462, 984, 456, 56),
            new Sprite(150, 1066, 456, 56),
            new Sprite(610, 1044, 456, 56),
            new Sprite(150, 1126, 456, 56),
            new Sprite(150, 1186, 456, 56),
            new Sprite(150, 1246, 456, 56),
            new Sprite(150, 1306, 456, 56),
            new Sprite(150, 1366, 456, 56),
            new Sprite(2, 1638, 456, 56),
            new Sprite(166, 1426, 456, 56),
            new Sprite(166, 1486, 456, 56),
            new Sprite(166, 1546, 456, 56),
            new Sprite(610, 1104, 456, 56),
            new Sprite(610, 1164, 456, 56),
            new Sprite(610, 1224, 456, 56),
            new Sprite(610, 1284, 456, 56),
            new Sprite(610, 1344, 456, 56),
            new Sprite(2, 1698, 456, 56),
            new Sprite(2, 1758, 456, 56),
            new Sprite(2, 1818, 456, 56),
            new Sprite(2, 1878, 456, 56),
            new Sprite(2, 1938, 456, 56),
            new Sprite(462, 1606, 456, 56)
    };
}

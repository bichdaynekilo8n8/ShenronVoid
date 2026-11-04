package com.bich.shenron.hud.client;

import net.minecraft.client.gui.GuiGraphics;
import java.util.ArrayList;
import java.util.List;

/** Hand-drawn 7px slender inscription lettering, at native GUI resolution without texture scaling. */
public final class LindverTitleRenderer {
    private static final int GLYPH_HEIGHT = 7;
    public static final int HEIGHT = GLYPH_HEIGHT + 2;
    private static final String[][] LETTERS = {
            {"10000", "10000", "10000", "10000", "10000", "10000", "11111"}, // L
            {"111", "010", "010", "010", "010", "010", "111"}, // I
            {"10001", "11001", "11001", "10101", "10011", "10011", "10001"}, // N
            {"11100", "10010", "10001", "10001", "10001", "10010", "11100"}, // D
            {"10001", "10001", "10001", "10001", "01010", "01010", "00100"}, // V
            {"11111", "10000", "10000", "11110", "10000", "10000", "11111"}, // E
            {"11110", "10001", "10001", "11110", "10100", "10010", "10001"} // R
    };
    private record Pixel(int x, int y, boolean edge) {}
    private record Run(int x, int y, int width) {}
    private static final List<Pixel> FACE = new ArrayList<>();
    private static final List<Run> OUTLINE = new ArrayList<>();
    private static final int WIDTH;

    static {
        int width = -1;
        for (String[] glyph : LETTERS) width += glyph[0].length() + 1;
        WIDTH = width;
        boolean[][] ink = new boolean[HEIGHT][WIDTH + 2];
        int pen = 1;
        for (String[] glyph : LETTERS) {
            for (int y = 0; y < GLYPH_HEIGHT; y++)
                for (int x = 0; x < glyph[y].length(); x++)
                    ink[y + 1][pen + x] = glyph[y].charAt(x) == '1';
            pen += glyph[0].length() + 1;
        }
        for (int y = 0; y < HEIGHT; y++) {
            int runStart = -1;
            for (int x = 0; x <= WIDTH + 2; x++) {
                boolean border = false;
                if (x < WIDTH + 2) {
                    if (ink[y][x]) {
                        boolean edge = y == 0 || !ink[y - 1][x];
                        FACE.add(new Pixel(x, y, edge));
                    } else {
                        border = (x > 0 && ink[y][x - 1])
                                || (x < WIDTH + 1 && ink[y][x + 1])
                                || (y > 0 && ink[y - 1][x])
                                || (y < HEIGHT - 1 && ink[y + 1][x]);
                    }
                }
                if (border && runStart < 0) runStart = x;
                if (!border && runStart >= 0) {
                    OUTLINE.add(new Run(runStart, y, x - runStart));
                    runStart = -1;
                }
            }
        }
    }
    private LindverTitleRenderer() {}

    public static void render(GuiGraphics g, int top, double seconds, int laserPhase) {
        double time = Double.isFinite(seconds) ? Math.max(0, seconds) : 0;
        int left = (g.guiWidth() - WIDTH - 2) / 2;
        double reveal = Math.min(1, time / .28);
        reveal = reveal * reveal * (3 - 2 * reveal);
        double breathe = .5 + .5 * Math.sin(time * 1.55);
        double charge = laserPhase > 0 ? .5 + .5 * Math.sin(time * 3.0) : 0;
        // Fixed 1px silhouette. Only color changes; geometry and glyph positions never jitter.
        int border = color(28 + (int) (12 * breathe + 9 * charge), 12,
                45 + (int) (14 * breathe), (int) (220 * reveal));
        for (Run run : OUTLINE)
            g.fill(left + run.x, top + run.y, left + run.x + run.width, top + run.y + 1, border);

        // The shine enters/exits beyond the glyph bounds, so the loop has no visible jump.
        double cycle = (time % 4.6) / 4.6;
        double shineX = -14 + cycle * (WIDTH + 30);
        double tint = .5 + .5 * Math.sin(time * .74);
        for (Pixel pixel : FACE) {
            double height = (pixel.y - 1) / (double) (GLYPH_HEIGHT - 1);
            double distance = (pixel.x + pixel.y * .36 - shineX) / 3.8;
            double sheen = Math.exp(-distance * distance * .5) * .78;
            // Gentle silver-to-amethyst bevel, with a slow rose tint in the lower facets.
            double r = 231 - height * 52 + tint * 10 + charge * 5;
            double green = 221 - height * 105 + tint * 6 + charge * 4;
            double blue = 255 - height * 15;
            if (pixel.edge) { r += 12; green += 19; }
            r += (255 - r) * sheen;
            green += (248 - green) * sheen;
            blue += (255 - blue) * sheen;
            // Highlights stay on the letters, with a gradual wave rather than sprite frames.
            double facet = .96 + .04 * Math.sin(time * 1.9 + pixel.x * .11);
            int ink = color((int) Math.round(r * facet), (int) Math.round(green * facet),
                    (int) Math.round(blue), (int) Math.round(255 * reveal));
            g.fill(left + pixel.x, top + pixel.y, left + pixel.x + 1, top + pixel.y + 1, ink);
        }
    }

    private static int color(int red, int green, int blue, int alpha) {
        return (clamp(alpha) << 24) | (clamp(red) << 16) | (clamp(green) << 8) | clamp(blue);
    }
    private static int clamp(int value) { return Math.max(0, Math.min(255, value)); }
}

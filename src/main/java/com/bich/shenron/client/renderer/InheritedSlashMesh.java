package com.bich.shenron.client.renderer;

/** Immutable section table for a closed, tapered crescent. No camera-dependent geometry. */
public final class InheritedSlashMesh {
    public static final int SEGMENTS = 24;
    private static final float[] POINTS = new float[(SEGMENTS + 1) * 12];
    private static final float[] ALPHA = new float[SEGMENTS + 1];
    static {
        for (int i = 0; i <= SEGMENTS; i++) {
            double u = i / (double)SEGMENTS;
            double angle = (u - .5) * 2.35;
            float taper = (float)Math.pow(Math.sin(Math.PI * u), .8);
            float x = (float)(1.22 * Math.sin(angle));
            float y = (float)(1.22 * (1 - Math.cos(angle)) - .30);
            // The centre line stays in one plane. Only the bevel gives it depth.
            float z = 0;
            float width = .13F * taper, depth = .065F * taper;
            // Diamond section: silver cutting ridge, electric bevel, void spine, dark bevel.
            float[] rails = {x,y-width,z, x,y,z+depth, x,y+width,z, x,y,z-depth};
            System.arraycopy(rails, 0, POINTS, i * 12, 12);
            ALPHA[i] = (float)Math.pow(Math.sin(Math.PI * u), .45);
        }
    }
    private InheritedSlashMesh() { }
    public static float coordinate(int section, int rail, int axis) { return POINTS[section*12+rail*3+axis]; }
    public static float opacity(int section) { return ALPHA[section]; }
}

package com.bich.shenron.client.renderer;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Local-only preferences for the additional terrain draws. */
public final class VerticalSeamConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue ENABLE_VERTICAL_RENDERING;
    public static final ModConfigSpec.IntValue PORTAL_RENDER_DISTANCE;
    public static final ModConfigSpec.EnumValue<Quality> QUALITY;
    public static final ModConfigSpec.BooleanValue ENABLE_ENTITY_RENDERING;
    public static final ModConfigSpec.BooleanValue PERFORMANCE_MODE;

    static {
        var builder = new ModConfigSpec.Builder();
        ENABLE_VERTICAL_RENDERING = builder.comment("Draw the opposite boundary in the Unknown Realm.")
                .define("enableVerticalRendering", true);
        PORTAL_RENDER_DISTANCE = builder.comment("Maximum horizontal range in chunks, also capped by vanilla render distance.")
                .defineInRange("portalRenderDistance", 7, 1, 16);
        QUALITY = builder.comment("Terrain and rebuild budgets. LOW omits translucent terrain.")
                .defineEnum("portalRenderQuality", Quality.BALANCED);
        ENABLE_ENTITY_RENDERING = builder.comment("Draw nearby entities and block entities through the seam.")
                .define("enableEntityRendering", true);
        PERFORMANCE_MODE = builder.comment("Reduce the extra draws temporarily when frame times are consistently high.")
                .define("performanceMode", true);
        SPEC = builder.build();
    }

    private VerticalSeamConfig() { }

    public enum Quality {
        OFF(0, 0, 0, 0, 0, false),
        LOW(40, 2, 2, 36, 8, false),
        BALANCED(72, 4, 4, 96, 24, true),
        HIGH(112, 6, 6, 180, 40, true);

        final int horizontalRange;
        final int depthSections;
        final int rebuildsPerFrame;
        final int drawsPerFrame;
        final int objectsPerFrame;
        final boolean translucent;

        Quality(int horizontalRange, int depthSections, int rebuildsPerFrame, int drawsPerFrame, int objectsPerFrame,
                boolean translucent) {
            this.horizontalRange = horizontalRange;
            this.depthSections = depthSections;
            this.rebuildsPerFrame = rebuildsPerFrame;
            this.drawsPerFrame = drawsPerFrame;
            this.objectsPerFrame = objectsPerFrame;
            this.translucent = translucent;
        }
    }
}

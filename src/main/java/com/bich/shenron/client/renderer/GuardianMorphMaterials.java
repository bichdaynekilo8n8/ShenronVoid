package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.world.fracture.GuardianAwakening;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** UV-space cutout frames keep both rigs in the normal entity depth and shadow passes. */
public final class GuardianMorphMaterials extends SimplePreparableReloadListener<GuardianMorphMaterials.Preparation> {
    public static final ResourceLocation OLD_WARDEN = vanilla("warden/warden");
    public static final ResourceLocation OLD_WITHER = vanilla("wither/wither");
    static final ResourceLocation NEW_WARDEN = GuardianModels.id("textures/entity/abyssal_warden.png");
    static final ResourceLocation NEW_WITHER = GuardianModels.texture("wither", "wither.png");
    private static final int STEPS = 36;
    private static final int CHARGE_STEPS = 8;

    private record Source(ResourceLocation texture, GuardianAwakening profile, boolean forming, boolean layer) { }
    record Prepared(ResourceLocation source, ResourceLocation[] frames, List<NativeImage> images,
                    ResourceLocation[] edges, List<NativeImage> edgeImages) { }
    private record Fog(ResourceLocation id, NativeImage image) { }
    record Preparation(List<Prepared> models, List<Fog> fog) { }
    private static final List<Source> SOURCES = List.of(
            new Source(OLD_WARDEN, GuardianAwakening.SCULK, false, false),
            new Source(OLD_WITHER, GuardianAwakening.SOUL, false, false),
            new Source(vanilla("warden/warden_bioluminescent_layer"), GuardianAwakening.SCULK, false, true),
            new Source(vanilla("warden/warden_heart"), GuardianAwakening.SCULK, false, true),
            new Source(vanilla("warden/warden_pulsating_spots_1"), GuardianAwakening.SCULK, false, true),
            new Source(vanilla("warden/warden_pulsating_spots_2"), GuardianAwakening.SCULK, false, true),
            new Source(NEW_WARDEN, GuardianAwakening.SCULK, true, false),
            new Source(NEW_WITHER, GuardianAwakening.SOUL, true, false));
    private static Map<ResourceLocation, ResourceLocation[]> baked = Map.of();
    private static Map<ResourceLocation, ResourceLocation[]> emissive = Map.of();
    private static List<ResourceLocation> fogTextures = List.of();

    private static ResourceLocation vanilla(String path) {
        return ResourceLocation.withDefaultNamespace("textures/entity/" + path + ".png");
    }

    static boolean available(ResourceLocation old, ResourceLocation incoming) {
        return baked.containsKey(old) && baked.containsKey(incoming);
    }

    static boolean denseMistAvailable() { return fogTextures.size() == 4; }

    public static ResourceLocation outgoing(ResourceLocation original, GuardianAwakening profile, double age) {
        var frames = baked.get(original);
        if (frames == null || age < profile.infusion) return original;
        return frames[outgoingIndex(profile, age)];
    }

    static ResourceLocation forming(ResourceLocation texture, double amount) {
        var frames = baked.get(texture);
        if (frames == null || amount >= 1) return texture;
        return frames[formingIndex(amount)];
    }

    public static ResourceLocation originalEdge(ResourceLocation texture, GuardianAwakening profile, double age) {
        var frames = emissive.get(texture);
        return frames == null || age < profile.infusion || profile.original(age) <= 0
                ? null : frames[outgoingIndex(profile, age)];
    }

    static ResourceLocation formingEdge(ResourceLocation texture, double amount) {
        var frames = emissive.get(texture);
        return frames == null || amount <= 0 || amount >= 1 ? null : frames[formingIndex(amount)];
    }

    private static int outgoingIndex(GuardianAwakening profile, double age) {
        double erosion = 1 - profile.original(age);
        if (erosion == 0) return Math.clamp((int)((age - profile.infusion) * CHARGE_STEPS
                / (profile.transform + 5 - profile.infusion)), 0, CHARGE_STEPS - 1);
        return CHARGE_STEPS + Math.clamp((int)Math.round(erosion * STEPS), 0, STEPS - 1);
    }

    private static int formingIndex(double amount) {
        return Math.clamp((int)Math.round(amount * STEPS) - 1, 0, STEPS - 1);
    }

    @Override
    protected Preparation prepare(ResourceManager manager, ProfilerFiller profiler) {
        List<Prepared> result = new ArrayList<>();
        for (var source : SOURCES) {
            var resource = manager.getResource(source.texture);
            if (resource.isEmpty()) continue;
            try (var stream = resource.get().open(); var base = NativeImage.read(stream)) {
                result.add(bake(source, base, manager));
            } catch (IOException | RuntimeException failure) {
                ShenronMod.LOGGER.warn("Could not prepare guardian dissolve for {}", source.texture, failure);
            }
        }
        var fog = new ArrayList<Fog>(4);
        prepareFog(manager, fog, "dust", 0, 5.2);
        prepareFog(manager, fog, "light", 1, 5.8);
        prepareFog(manager, fog, "ash", 2, 7.3);
        prepareFog(manager, fog, "vapor", 3, 9.5);
        return new Preparation(result, fog);
    }

    private static void prepareFog(ResourceManager manager, List<Fog> result, String name, int frame, double density) {
        var source = GuardianModels.id("textures/particle/abyss_mist_" + frame + ".png");
        NativeImage image = null;
        try (var stream = manager.open(source)) {
            image = NativeImage.read(stream);
            for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
                int pixel = image.getPixelRGBA(x, y);
                double alpha = (pixel >>> 24) / 255.0;
                // Broader optical density for the larger cloud, retaining the original soft outline.
                int opacity = (int)Math.round(255 * (1 - Math.pow(1 - alpha, density)));
                image.setPixelRGBA(x, y, pixel & 0x00ffffff | opacity << 24);
            }
            result.add(new Fog(GuardianModels.id("textures/dynamic/guardian_mist/" + name + ".png"), image));
            image = null;
        } catch (IOException | RuntimeException failure) {
            ShenronMod.LOGGER.warn("Could not prepare guardian mist {}", source, failure);
        } finally {
            if (image != null) image.close();
        }
    }

    private static Prepared bake(Source source, NativeImage base, ResourceManager resources) throws IOException {
        int width = base.getWidth(), height = base.getHeight();
        // Only temporary transition maps use this bound. The fully formed model uses its original texture.
        int step = Math.max(1, Math.ceilDiv(Math.max(width, height), 480));
        int w = Math.ceilDiv(width, step), h = Math.ceilDiv(height, step);
        var pixels = new int[w * h];
        var arrival = GuardianMorphAtlas.bake(source.profile, source.forming, resources, w, h);
        var fracture = new float[pixels.length];
        var seam = new float[pixels.length];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int index = y * w + x;
            pixels[index] = base.getPixelRGBA(x * step, y * step);
            if ((pixels[index] >>> 24) != 0)
                fracture(index, x / (double)w, y / (double)h, pixels[index], source.profile, arrival, fracture, seam);
        }
        int framesCount = STEPS + (source.forming ? 0 : CHARGE_STEPS);
        var frames = new ResourceLocation[framesCount];
        var images = new ArrayList<NativeImage>(framesCount);
        var edges = source.layer ? new ResourceLocation[0] : new ResourceLocation[framesCount];
        var edgeImages = new ArrayList<NativeImage>(edges.length);
        try {
            for (int i = 0; i < framesCount; i++) {
                frames[i] = GuardianModels.id("dynamic/guardian_dissolve/" + source.texture.getNamespace() + '/'
                        + source.texture.getPath().replace(".png", "") + "/" + i);
                var image = new NativeImage(w, h, true);
                images.add(image);
                NativeImage luminous = null;
                if (!source.layer) {
                    edges[i] = frames[i].withSuffix("_edge");
                    luminous = new NativeImage(Math.ceilDiv(w, 2), Math.ceilDiv(h, 2), true);
                    edgeImages.add(luminous);
                }
                boolean feeding = !source.forming && i < CHARGE_STEPS;
                float cutoff = (source.forming ? i + 1 : i - CHARGE_STEPS) / (float)STEPS;
                float charge = feeding ? (i + 1) / (float)CHARGE_STEPS : 1;
                for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                    int index = y * w + x;
                    int pixel = pixels[index];
                    if (pixel >>> 24 < 12) continue;
                    float distance = source.forming ? cutoff - fracture[index] : fracture[index] - cutoff;
                    // Thin semitransparent edge texels soften the silhouette without sorting full models.
                    float coverage = feeding ? 1 : Math.clamp((distance + .009F) * 74, 0, 1);
                    if (coverage <= .005F) continue;
                    if (!source.layer) {
                        float vein = seam[index];
                        float lit = feeding ? Math.clamp((charge - arrival[index]) * 4, 0, 1)
                                : Math.max(0, 1 - Math.abs(distance) * 12);
                        float crust = feeding ? vein * lit * .72F : Math.max(0, 1 - Math.abs(distance) * 21);
                        float glow = lit * (.12F + .62F * vein) * (feeding ? vein : crust) * coverage;
                        int ash = switch (source.profile) {
                            case SCULK -> 0x102b29;
                            case SOUL -> 0x39313f;
                            case VOID -> 0x28233d;
                        };
                        pixel = tint(tint(pixel, ash, crust * .62F), source.profile.color, glow * .48F);
                        if ((x & 1) == 0 && (y & 1) == 0 && glow > .05F) {
                            int alpha = (int)(glow * (pixel >>> 24));
                            luminous.setPixelRGBA(x / 2, y / 2, tint(alpha << 24 | 0xffffff, source.profile.color, .84F));
                        }
                    }
                    image.setPixelRGBA(x, y, pixel & 0x00ffffff | (int)((pixel >>> 24) * coverage) << 24);
                }
            }
            return new Prepared(source.texture, frames, images, edges, edgeImages);
        } catch (RuntimeException failure) {
            images.forEach(NativeImage::close);
            edgeImages.forEach(NativeImage::close);
            throw failure;
        }
    }

    private static void fracture(int index, double x, double y, int pixel, GuardianAwakening profile,
                                 float[] arrival, float[] field, float[] seam) {
        int salt = profile.ordinal() * 37;
        double u = x * (profile == GuardianAwakening.VOID ? 31 : 22);
        double v = y * (profile == GuardianAwakening.SOUL ? 16 : 27);
        u += (noise(u * .85, v * .85, salt + 9) - .5) * .38;
        v += (noise(v * .88, u * .88, salt + 3) - .5) * .30;
        int ix = (int)Math.floor(u), iy = (int)Math.floor(v);
        double closest = Double.POSITIVE_INFINITY, second = closest, plate = .5;
        for (int cy = iy - 1; cy <= iy + 1; cy++) for (int cx = ix - 1; cx <= ix + 1; cx++) {
            double dx = cx + hash(cx, cy, salt + 1) - u, dy = cy + hash(cx, cy, salt + 2) - v;
            double d = dx * dx + dy * dy;
            if (d < closest) {
                second = closest;
                closest = d;
                plate = hash(cx, cy, salt + 6);
            } else second = Math.min(second, d);
        }
        double luma = ((pixel & 255) * .25 + (pixel >> 8 & 255) * .60 + (pixel >> 16 & 255) * .15) / 255;
        double split = second - closest;
        seam[index] = (float)(1 - Math.clamp(split * (4 + luma * 6), 0, 1));
        double grain = noise(u * 2.1, v * 2.1, salt + 8);
        field[index] = (float)Math.clamp(.80 * arrival[index] + .16 * plate + .07 * grain + .05 * luma, .003, .992);
    }

    private static double noise(double x, double y, int salt) {
        int u = (int)x, v = (int)y;
        double s = x - u, t = y - v;
        s = s * s * (3 - 2 * s);
        t = t * t * (3 - 2 * t);
        double a = hash(u, v, salt), b = hash(u, v + 1, salt);
        double top = a + (hash(u + 1, v, salt) - a) * s;
        double bottom = b + (hash(u + 1, v + 1, salt) - b) * s;
        return top + (bottom - top) * t;
    }

    private static double hash(int x, int y, int salt) {
        int bits = x * 0x1f1f1f1f ^ y * 0x7feb352d ^ salt * 0x846ca68b;
        bits = (bits ^ bits >>> 16) * 0x45d9f3b;
        return ((bits ^ bits >>> 16) & 0xffff) / 65535.0;
    }

    private static int tint(int abgr, int rgb, float mix) {
        int r = (int)((abgr & 255) * (1 - mix) + (rgb >> 16 & 255) * mix);
        int g = (int)((abgr >> 8 & 255) * (1 - mix) + (rgb >> 8 & 255) * mix);
        int b = (int)((abgr >> 16 & 255) * (1 - mix) + (rgb & 255) * mix);
        return abgr & 0xff000000 | b << 16 | g << 8 | r;
    }

    @Override
    protected void apply(Preparation prepared, ResourceManager manager, ProfilerFiller profiler) {
        var textures = Minecraft.getInstance().getTextureManager();
        for (var frames : baked.values()) for (var id : frames) textures.release(id);
        for (var frames : emissive.values()) for (var id : frames) textures.release(id);
        for (var id : fogTextures) textures.release(id);
        var next = new HashMap<ResourceLocation, ResourceLocation[]>();
        var edgeNext = new HashMap<ResourceLocation, ResourceLocation[]>();
        for (var source : prepared.models) {
            for (int i = 0; i < source.frames.length; i++)
                textures.register(source.frames[i], new CutoutTexture(source.images.get(i)));
            next.put(source.source, source.frames);
            if (source.edges.length != 0) {
                for (int i = 0; i < source.edges.length; i++)
                    textures.register(source.edges[i], new CutoutTexture(source.edgeImages.get(i)));
                edgeNext.put(source.source, source.edges);
            }
        }
        baked = Map.copyOf(next);
        emissive = Map.copyOf(edgeNext);
        for (var fog : prepared.fog) textures.register(fog.id, new CutoutTexture(fog.image));
        fogTextures = prepared.fog.stream().map(Fog::id).toList();
    }

    private static final class CutoutTexture extends AbstractTexture {
        private NativeImage image;

        private CutoutTexture(NativeImage image) { this.image = image; }

        @Override
        public void load(ResourceManager manager) {
            if (image == null) return;
            try {
                TextureUtil.prepareImage(getId(), image.getWidth(), image.getHeight());
                bind();
                image.upload(0, 0, 0, false);
            } finally {
                close();
            }
        }

        @Override
        public void close() {
            if (image != null) image.close();
            image = null;
        }
    }
}

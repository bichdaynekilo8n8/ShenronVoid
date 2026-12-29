package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.animation.Sandstorm_Animation;
import com.bich.shenron.entity.ShenronSilverTornadoEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.WeakHashMap;

import static com.bich.shenron.client.renderer.ShenronVfxGeometry.SILVER;
import static com.bich.shenron.client.renderer.ShenronVfxGeometry.color;
import static com.bich.shenron.client.renderer.ShenronVfxGeometry.tri;
import static com.bich.shenron.combat.ShenronPhase3HazardRules.TORNADO_ABOVE_BASE;
import static com.bich.shenron.combat.ShenronPhase3HazardRules.TORNADO_BELOW_BASE;
import static com.bich.shenron.combat.ShenronPhase3HazardRules.TORNADO_DAMAGE_INTERVAL;
import static com.bich.shenron.combat.ShenronPhase3HazardRules.TORNADO_HALF_WIDTH;

/** Phase 3 tornado mesh. All trails and debris share the lifetime of the tracked entity. */
public final class Sandstorm_Renderer extends EntityRenderer<ShenronSilverTornadoEntity> {
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(
            ShenronMod.MODID, "textures/entity/sandstorm_silver.png");
    private static final int VOID = 0x140622;
    private static final int VIOLET = 0x6637ac;
    private static final int LILAC = 0xbd9bfa;
    private static final int EDGE_STEPS = 12;
    private static final double GOLDEN_ANGLE = 2.3999632297;
    private static final Band OUTER = new Band(3, 0.092, 9.6, 1.00, 2.03, 0.65, 0.68, 0x36194e);
    private static final Band MIDDLE = new Band(3, 0.185, 15.0, 0.74, 1.50, 0.49, 0.76, 0x693b9b);
    private static final Band INNER = new Band(2, 0.365, 17.4, 0.39, 0.90, 0.20, 0.83, 0xaa79ee);

    private record Band(int arms, double speed, double twist, double base, double flare,
                        double width, double opacity, int tint) {}
    private record Footprint(long tick, Vec3 base, Vec3[] edges) {}
    private final Map<ShenronSilverTornadoEntity, Footprint> footprints = new WeakHashMap<>();

    public Sandstorm_Renderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public boolean shouldRender(ShenronSilverTornadoEntity tornado, Frustum frustum,
                                double cameraX, double cameraY, double cameraZ) {
        double distanceSqr = tornado.distanceToSqr(cameraX, cameraY, cameraZ);
        Vec3 base = tornado.position();
        double width = TORNADO_HALF_WIDTH + 0.20;
        return tornado.shouldRenderAtSqrDistance(distanceSqr) && frustum.isVisible(new AABB(
                base.x - width, base.y - TORNADO_BELOW_BASE, base.z - width,
                base.x + width, base.y + TORNADO_ABOVE_BASE, base.z + width));
    }

    @Override
    public void render(ShenronSilverTornadoEntity tornado, float yaw, float partialTick,
                       PoseStack stack, MultiBufferSource buffers, int light) {
        float age = tornado.visualAge(partialTick);
        double visible = Sandstorm_Animation.visibility(age, ShenronSilverTornadoEntity.DURATION_TICKS);
        double distance = entityRenderDispatcher.distanceToSqr(tornado);
        boolean detailed = distance < 36 * 36;
        double seed = (tornado.getUUID().getLeastSignificantBits() & 1023) * Math.TAU / 1024;
        var out = buffers.getBuffer(SILVER);
        double pulse = Math.exp(-(age % TORNADO_DAMAGE_INTERVAL) * 0.55);
        ground(out, stack, footprint(tornado), age, 0.66 + 0.27 * pulse);
        if (visible > 0.003) {
            eye(out, stack, age, seed, visible, detailed);
            band(out, stack, OUTER, age, seed, visible, detailed ? 28 : 16);
            band(out, stack, MIDDLE, age, seed + 1.7, visible, detailed ? 34 : 19);
            band(out, stack, INNER, age, seed + 0.4, visible, detailed ? 33 : 19);
            boolean fullParticles = Minecraft.getInstance().options.particles().get().getId() == 0;
            debris(out, stack, age, seed, visible, detailed && fullParticles ? 48 : 19);
        }
        super.render(tornado, yaw, partialTick, stack, buffers, light);
    }

    private static void eye(VertexConsumer out, PoseStack stack, double age, double seed,
                            double visible, boolean detailed) {
        int sides = detailed ? 18 : 10;
        int levels = detailed ? 12 : 6;
        double height = TORNADO_ABOVE_BASE * (0.45 + 0.52 * visible);
        for (int row = 0; row < levels; row++) {
            double a = row / (double) levels, b = (row + 1.0) / levels;
            double ra = (0.42 + 0.70 * a) * visible, rb = (0.42 + 0.70 * b) * visible;
            int low = color(visible * (0.61 - 0.59 * a * a), VOID);
            int high = color(visible * (0.61 - 0.59 * b * b), VOID);
            double phase = seed + age * 0.29 - a * 11;
            for (int i = 0; i < sides; i++) {
                double theta = i * Math.TAU / sides, next = (i + 1.0) * Math.TAU / sides;
                Vec3 p = polar(ra * (0.92 + 0.08 * Math.sin(theta * 3 + phase)), a * height, theta);
                Vec3 q = polar(ra * (0.92 + 0.08 * Math.sin(next * 3 + phase)), a * height, next);
                Vec3 r = polar(rb * (0.92 + 0.08 * Math.sin(next * 3 + phase - 11.0 / levels)), b * height, next);
                Vec3 s = polar(rb * (0.92 + 0.08 * Math.sin(theta * 3 + phase - 11.0 / levels)), b * height, theta);
                quad(out, stack, p, q, r, s, low, low, high, high);
            }
        }
    }

    private static void band(VertexConsumer out, PoseStack stack, Band band, double age,
                             double seed, double visible, int steps) {
        for (int arm = 0; arm < band.arms(); arm++) {
            double phase = seed + Math.TAU * arm / band.arms() + age * band.speed();
            Vec3[] previous = new Vec3[3];
            Vec3[] next = new Vec3[3];
            int previousColor = 0;
            for (int i = 0; i <= steps; i++) {
                double h = i / (double) steps;
                double scroll = h * 9.8 - age * band.speed() * 1.25;
                double radius = (band.base() + band.flare() * Math.pow(h, 1.30)
                        + 0.12 * h * Math.sin(scroll + arm)) * (0.43 + 0.57 * visible);
                double theta = phase - band.twist() * h + 0.19 * Math.sin(h * 12 + phase * 0.6);
                double y = 0.12 + h * (TORNADO_ABOVE_BASE - 0.55) * (0.40 + visible * 0.60);
                double width = band.width() * (0.72 + 0.28 * Math.sin(Math.PI * h));
                next[0] = polar(radius * 0.90, y - h * 0.22, theta - width);
                next[1] = polar(radius, y, theta);
                next[2] = polar(radius * 1.035, y + h * 0.28, theta + width);
                double taper = Math.min(1, Math.min(h * 13, (1 - h) * 8));
                int bright = color(visible * taper * band.opacity() * (0.72 + 0.28 * Math.sin(scroll)), band.tint());
                int transparent = band.tint();
                if (i > 0) {
                    quad(out, stack, previous[0], next[0], next[1], previous[1],
                            transparent, transparent, bright, previousColor);
                    quad(out, stack, previous[1], next[1], next[2], previous[2],
                            previousColor, bright, transparent, transparent);
                }
                Vec3[] swap = previous;
                previous = next;
                next = swap;
                previousColor = bright;
            }
        }
    }

    private static void debris(VertexConsumer out, PoseStack stack, double age, double seed, double visible, int count) {
        for (int i = 0; i < count; i++) {
            double phase = seed + i * GOLDEN_ANGLE;
            double time = age / (22 + i % 11 * 2) + i * 0.381966;
            double rise = time - Math.floor(time);
            double radius = (0.49 + 1.65 * Math.pow((i % 13) / 12.0, 2.5) + rise * 0.69) * visible;
            double angle = phase + age * (0.32 - 0.066 * radius) + rise * 1.2;
            Vec3 center = polar(radius, 0.20 + rise * rise * 8.85 * visible, angle);
            Vec3 tangent = new Vec3(-Math.sin(angle), 0.55, Math.cos(angle));
            Vec3 radial = new Vec3(Math.cos(angle), 0, Math.sin(angle));
            double fade = visible * Math.min(1, Math.min(rise * 10, (1 - rise) * 7));
            int kind = i % 6;
            if (kind == 0) {
                double size = 0.12 + (i % 5) * 0.035;
                Vec3 tip = center.add(tangent.scale(size * 1.6));
                Vec3 a = center.subtract(tangent.scale(size)).add(radial.scale(size));
                Vec3 b = center.subtract(tangent.scale(size)).subtract(radial.scale(size * 0.7));
                Vec3 ridge = center.add(0, size * 0.84, 0);
                tri(out, stack, a, tip, ridge, color(fade * 0.95, 0x59495c));
                tri(out, stack, ridge, tip, b, color(fade, 0x302937));
                tri(out, stack, a, b, tip, color(fade * 0.86, 0x201a26));
                tri(out, stack, a, ridge, b, color(fade * 0.88, 0x463648));
            } else {
                boolean energy = kind == 1 || kind == 2;
                double length = energy ? 0.37 : 0.34 + 0.27 * rise;
                double width = energy ? 0.032 : 0.17 + rise * 0.09;
                int tint = energy ? (kind == 1 ? LILAC : VIOLET) : 0x382344;
                int head = color(fade * (energy ? 0.91 : 0.40), tint);
                Vec3 tail = center.subtract(tangent.scale(length));
                quad(out, stack, tail, center.subtract(radial.scale(width)), center.add(tangent.scale(length * 0.35)),
                        center.add(radial.scale(width)), tint, head, tint, head);
            }
        }
    }

    private Footprint footprint(ShenronSilverTornadoEntity tornado) {
        long now = tornado.level().getGameTime();
        Vec3 center = tornado.position();
        Footprint cached = footprints.get(tornado);
        if (cached != null && cached.base().equals(center) && Math.floorDiv(now + tornado.getId(), 20)
                == Math.floorDiv(cached.tick() + tornado.getId(), 20)) return cached;
        Vec3[] edges = new Vec3[EDGE_STEPS * 4];
        for (int i = 0; i < edges.length; i++) {
            double r = TORNADO_HALF_WIDTH;
            double u = 2 * r * (i % EDGE_STEPS) / EDGE_STEPS - r;
            Vec3 edge = switch (i / EDGE_STEPS) {
                case 0 -> new Vec3(u, 0, -r);
                case 1 -> new Vec3(r, 0, u);
                case 2 -> new Vec3(-u, 0, r);
                default -> new Vec3(-r, 0, -u);
            };
            Vec3 at = center.add(edge);
            if (!tornado.level().hasChunkAt(BlockPos.containing(at))) continue;
            var floor = tornado.level().clip(new ClipContext(at.add(0, 2, 0),
                    at.add(0, -TORNADO_BELOW_BASE - 0.05, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, tornado));
            if (floor.getType() == HitResult.Type.BLOCK && floor.getDirection() == Direction.UP && !floor.isInside())
                edges[i] = new Vec3(edge.x, floor.getLocation().y - center.y + 0.035, edge.z);
        }
        Footprint updated = new Footprint(now, center, edges);
        footprints.put(tornado, updated);
        return updated;
    }

    private static void ground(VertexConsumer out, PoseStack stack, Footprint footprint, double age, double pulse) {
        Vec3[] edges = footprint.edges();
        for (int i = 0; i < edges.length; i++) {
            Vec3 a = edges[i], b = edges[(i + 1) % edges.length];
            if (a == null || b == null) continue;
            double stream = 0.5 + 0.5 * Math.sin(i * Math.TAU / 12 - age * 0.33);
            int boundary = color(pulse * 0.74, LILAC);
            int wind = color(pulse * (0.36 + 0.63 * stream * stream), VIOLET);
            Vec3 ai = a.multiply(0.967, 1, 0.967), bi = b.multiply(0.967, 1, 0.967);
            quad(out, stack, a, b, bi, ai, boundary, boundary, wind, wind);
            quad(out, stack, ai, bi, b.multiply(0.909, 1, 0.909), a.multiply(0.909, 1, 0.909),
                    wind, wind, VIOLET, VIOLET);
        }
    }

    private static Vec3 polar(double radius, double y, double theta) {
        return new Vec3(Mth.cos((float) theta) * radius, y, Mth.sin((float) theta) * radius);
    }

    private static void quad(VertexConsumer out, PoseStack stack, Vec3 a, Vec3 b, Vec3 c, Vec3 d,
                             int ca, int cb, int cc, int cd) {
        var pose = stack.last();
        vertex(out, pose, a, ca);
        vertex(out, pose, b, cb);
        vertex(out, pose, c, cc);
        vertex(out, pose, c, cc);
        vertex(out, pose, d, cd);
        vertex(out, pose, a, ca);
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose pose, Vec3 point, int dye) {
        ShenronVfxGeometry.surface(out.addVertex(pose, (float) point.x, (float) point.y, (float) point.z).setColor(dye));
    }

    @Override
    public ResourceLocation getTextureLocation(ShenronSilverTornadoEntity tornado) {
        return TEXTURE;
    }
}

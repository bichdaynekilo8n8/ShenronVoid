package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
final class NativeRelicVfx extends RenderType {
    private static final int CAPACITY = 420;
    private static final List<Mote> MOTES = new ArrayList<>(CAPACITY);
    private static final ArrayDeque<Mote> FREE = new ArrayDeque<>(CAPACITY);
    private static final MultiBufferSource.BufferSource BUFFERS = MultiBufferSource.immediate(new ByteBufferBuilder(32768));
    static final RenderType DEPTH = material("depth", false, true);
    static final RenderType PLASMA = material("plasma", true, false);
    static final RenderType HAZE = material("haze", false, false);
    private static ClientLevel world;

    private static final class Mote {
        Vec3 previous, point, velocity, attraction;
        long started, expires;
        float width, gravity, drag;
        int color, fade;
        boolean smoke;
        Object owner;
    }

    private NativeRelicVfx() {
        super("native_relic", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 1024,
                false, false, () -> {}, () -> {});
    }

    private static RenderType material(String name, boolean additive, boolean opaque) {
        return create("shenron_relic_" + name, DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 4096,
                false, !opaque && !additive, CompositeState.builder().setShaderState(POSITION_COLOR_SHADER)
                        .setCullState(NO_CULL).setDepthTestState(LEQUAL_DEPTH_TEST)
                        .setTransparencyState(opaque ? NO_TRANSPARENCY : additive ? LIGHTNING_TRANSPARENCY : TRANSLUCENT_TRANSPARENCY)
                        .setWriteMaskState(opaque ? COLOR_DEPTH_WRITE : COLOR_WRITE).createCompositeState(false));
    }

    static VertexConsumer out(RenderType type) { return BUFFERS.getBuffer(type); }
    static void flush() { BUFFERS.endBatch(); }
    static void clear() {
        for (var mote : MOTES) recycle(mote);
        MOTES.clear();
        world = null;
    }

    private static void bind(ClientLevel level) {
        if (level != world) { clear(); world = level; }
    }

    private static void recycle(Mote mote) {
        mote.owner = null;
        mote.attraction = mote.previous = mote.point = mote.velocity = null;
        FREE.addLast(mote);
    }

    static Runnable burst(ClientLevel level, BurstEmitter.Style style, BurstEmitter.Preset preset, int count,
                          Vec3 at, Vec3 axis, long seed) {
        bind(level);
        var owner = new Object();
        var random = RandomSource.create(seed);
        Vec3 up = axis.lengthSqr() < .0001 ? new Vec3(0,1,0) : axis.normalize();
        Vec3 tangent = up.cross(Math.abs(up.y) > .9 ? new Vec3(1,0,0) : new Vec3(0,1,0)).normalize();
        Vec3 bitangent = up.cross(tangent);
        int available = Math.min(count, CAPACITY - MOTES.size());
        for (int i = 0; i < available; i++) {
            double angle = random.nextDouble() * Math.TAU;
            Vec3 radial = tangent.scale(Math.cos(angle)).add(bitangent.scale(Math.sin(angle)));
            Vec3 direction = switch (style.shape()) {
                case RING -> radial.add(up.scale(.12));
                case CONE -> up.add(radial.scale(.2 + random.nextDouble() * .94)).normalize();
                case SPHERE -> {
                    double height = 2 * random.nextDouble() - 1;
                    yield radial.scale(Math.sqrt(1-height*height)).add(up.scale(height));
                }
            };
            var mote = add(level, at.add(radial.scale(random.nextDouble() * style.radius())),
                    direction.scale(style.speed() * (.45 + .55 * random.nextDouble())), null,
                    style.size() * (.34f + .44f * random.nextFloat()), style.ttl(), style.color());
            if (mote == null) break;
            mote.fade = style.fadeColor();
            mote.gravity = style.gravity() * .04f;
            if (preset != null) {
                mote.smoke = preset.alpha();
                mote.drag = Math.clamp(.99f - preset.drag(), .65f, .995f);
            }
            mote.owner = owner;
        }
        return () -> {
            for (var mote : MOTES) if (mote.owner == owner) mote.expires = Long.MIN_VALUE;
        };
    }

    static void mote(ClientLevel level, Vec3 at, Vec3 velocity, Vec3 attraction, float size, int ticks, int rgb) {
        add(level, at, velocity, attraction, size, ticks, 0xff000000 | rgb);
    }

    private static Mote add(ClientLevel level, Vec3 at, Vec3 velocity, Vec3 attraction, float size, int ticks, int color) {
        bind(level);
        if (MOTES.size() >= Math.min(CAPACITY, GatewayVfx.quality().particles) || !Double.isFinite(at.lengthSqr())) return null;
        var mote = FREE.pollFirst();
        if (mote == null) mote = new Mote();
        mote.previous = mote.point = at;
        mote.velocity = velocity;
        mote.attraction = attraction;
        mote.width = Math.clamp(size, .012f, 1.25f);
        mote.started = level.getGameTime();
        mote.expires = mote.started + Math.clamp(ticks, 3, 64);
        mote.color = mote.fade = color;
        mote.drag = .94f;
        mote.gravity = 0;
        mote.smoke = false;
        MOTES.add(mote);
        return mote;
    }

    static void tick(ClientLevel level) {
        bind(level);
        if (level == null) return;
        long now = level.getGameTime();
        MOTES.removeIf(mote -> {
            if (now < mote.expires && now >= mote.started) return false;
            recycle(mote);
            return true;
        });
        for (var mote : MOTES) {
            mote.previous = mote.point;
            if (mote.attraction != null) {
                var offset = mote.attraction.subtract(mote.point);
                if (offset.lengthSqr() < .04) { mote.expires = now; continue; }
                mote.velocity = mote.velocity.add(offset.normalize().scale(Math.min(.16, .032 * offset.length())));
            }
            mote.velocity = mote.velocity.scale(mote.drag).add(0, -mote.gravity, 0);
            mote.point = mote.point.add(mote.velocity);
        }
    }

    @SubscribeEvent static void render(RenderLevelStageEvent event) {
        if (!CinematicRenderPipeline.translucent(event) || world == null || MOTES.isEmpty()) return;
        var context = CinematicRenderPipeline.context();
        if (context.level() != world || Minecraft.getInstance().player == null) return;
        var eye = event.getCamera().getPosition();
        var matrix = event.getPoseStack().last().pose();
        double time = world.getGameTime() + context.partialTick();
        Vec3 right = new Vec3(event.getCamera().getLeftVector()).scale(-1);
        Vec3 up = new Vec3(event.getCamera().getUpVector());
        for (boolean smoke : new boolean[]{true, false}) {
            var out = out(smoke ? HAZE : PLASMA);
            for (var mote : MOTES) {
                if (mote.smoke != smoke || time >= mote.expires || eye.distanceToSqr(mote.point) > 72 * 72) continue;
                double t = (time-mote.started)/(mote.expires-mote.started);
                double opacity = Math.sin(Math.PI * Math.clamp(t, 0, 1)) * (smoke ? .29 : .82);
                var point = mote.previous.lerp(mote.point, context.partialTick()).subtract(eye);
                double size = mote.width * (smoke ? 1 + 1.8 * t : 1 - .5 * t);
                var x = right.scale(size);
                var y = up.scale(size * (smoke ? 1 : 1.72));
                int color = color(mix(mote.color, mote.fade, t), opacity);
                diamond(out, matrix, point, x, y, color);
            }
            BUFFERS.endBatch(smoke ? HAZE : PLASMA);
        }
    }

    static void diamond(VertexConsumer out, Matrix4f matrix, Vec3 p, Vec3 side, Vec3 up, int color) {
        var a = p.subtract(side); var b = p.add(up); var c = p.add(side); var d = p.subtract(up);
        int rim = color & 0xffffff;
        quad(out,matrix,p,a,b,p,color,rim,rim,color);
        quad(out,matrix,p,b,c,p,color,rim,rim,color);
        quad(out,matrix,p,c,d,p,color,rim,rim,color);
        quad(out,matrix,p,d,a,p,color,rim,rim,color);
    }

    static void quad(VertexConsumer out, Matrix4f matrix, Vec3 a, Vec3 b, Vec3 c, Vec3 d,
                     int ca, int cb, int cc, int cd) {
        vertex(out, matrix, a, ca); vertex(out, matrix, b, cb);
        vertex(out, matrix, c, cc); vertex(out, matrix, d, cd);
    }

    static void vertex(VertexConsumer out, Matrix4f matrix, Vec3 p, int color) {
        out.addVertex(matrix, (float)p.x, (float)p.y, (float)p.z).setColor(color);
    }

    static int color(int rgb, double alpha) {
        return (int)(255 * Math.clamp(alpha, 0, 1)) << 24 | rgb & 0xffffff;
    }

    static int mix(int a, int b, double t) {
        t = Math.clamp(t, 0, 1);
        int result = 0;
        for (int shift = 0; shift < 24; shift += 8)
            result |= (int)Math.round((a >> shift & 255) * (1-t) + (b >> shift & 255) * t) << shift;
        return result;
    }
}

package com.bich.shenron.client.renderer;

import com.bich.shenron.world.fracture.GatewayGeometry;
import com.bich.shenron.world.fracture.GatewayRitualTimeline.Phase;
import com.bich.shenron.world.fracture.UnknownGatewayPacket;
import com.bich.shenron.world.fracture.UnknownGatewayPacket.Scene;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.EffectInstance;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.joml.Matrix4f;

import static com.bich.shenron.world.fracture.GatewayRitualTimeline.*;

final class GatewayEnvironment {
    private static final int RADIUS = 128;
    private static final Matrix4f INVERSE = new Matrix4f();
    private static int fogFallback = -1;

    record Field(Vec3 offset, float intensity, float height) {
        static final Field NONE = new Field(Vec3.ZERO, 0, 1);

        float atEye() {
            return intensity * (float) falloff(offset.length());
        }
    }

    private static double ritual(int duration,double age) {
        double clock=canonicalAge(duration,age);
        return .28*ease(clock,0,61)+.38*ease(clock,60,244)
                +.27*ease(clock,240,481)+.07*ease(clock,519,680);
    }

    static double envelope(Scene scene, double age) {
        return switch (scene.stage()) {
            case OPENING -> ritual(scene.duration(),age);
            case OPEN, RETURN -> 1;
            case CLOSING -> 1-ease(age,0,CLOSE);
            case FAILED, CANCELLED -> ritual(com.bich.shenron.world.fracture.UnknownGateway.DURATION,scene.collapseAt())
                    *(1-ease(age,0,FAILURE));
            default -> 0;
        };
    }

    static double falloff(double distance) {
        return ease(distance,8,24)*(1-ease(distance,64,RADIUS));
    }

    private static Field field(Scene scene, Vec3 eye, long offset, float partial) {
        if (scene == null) return Field.NONE;
        float height=scene.height();
        Vec3 relative = Vec3.atBottomCenterOf(scene.base()).subtract(eye);
        float intensity = (float) envelope(scene, scene.age(offset, partial));
        // A viewer beyond the server sync radius cannot contribute visible gateways.
        if (relative.lengthSqr() > 244 * 244 || intensity < .001f) return Field.NONE;
        return new Field(relative, intensity, height);
    }

    static void composite(Camera camera) {
        var context = CinematicRenderPipeline.context();
        ClientLevel level = context.level();
        var received = UnknownGatewayPacket.client(level);
        if (level == null || received == null || !PhenomenonPresentation.clearView(camera)) return;
        long offset = level.getGameTime() - received.receivedAt();
        float partial = context.partialTick();
        var first = field(received.packet().scene(), context.eye(), offset, partial);
        var second = field(received.packet().existing(), context.eye(), offset, partial);
        if (first.intensity == 0 && second.intensity == 0) return;
        if (!ShaderPackState.active() && CinematicMaterials.enhancements() && context.target().main()
                && context.target().depth()) {
            INVERSE.set(context.projection()).mul(context.view());
            float determinant = INVERSE.determinant();
            if (Float.isFinite(determinant) && Math.abs(determinant) > 1e-8f) {
                INVERSE.invert();
                if (CinematicPost.apply(CinematicPost.Film.ECLIPSE, effect -> {
                    effect.safeGetUniform("ClipToCamera").set(INVERSE);
                    uniforms(effect, "FieldA", first);
                    uniforms(effect, "FieldB", second);
                    effect.safeGetUniform("Height").set(first.height, second.height);
                })) {
                    fogFallback = -1;
                    return;
                }
            }
        }
        fogFallback = context.generation();
        float dim = Math.max(first.atEye(), second.atEye());
        if (dim > .002f) CinematicPost.apply(CinematicPost.Film.ECLIPSE_COLOR,
                effect -> effect.safeGetUniform("Density").set(dim));
    }

    private static void uniforms(EffectInstance effect, String name, Field field) {
        effect.safeGetUniform(name).set((float)field.offset.x, (float)field.offset.y,
                (float)field.offset.z, field.intensity);
    }

    static void fog(ViewportEvent.ComputeFogColor event) {
        if (!CinematicRenderPipeline.primaryCamera() || !PhenomenonPresentation.clearView(event.getCamera())) return;
        if (!ShaderPackState.active() && CinematicMaterials.enhancements()
                && fogFallback != CinematicRenderPipeline.generation()) return;
        var level = Minecraft.getInstance().level;
        var received = UnknownGatewayPacket.client(level);
        if (level == null || received == null) return;
        var eye = event.getCamera().getPosition();
        long offset = level.getGameTime() - received.receivedAt();
        float partial = (float)event.getPartialTick();
        var packet = received.packet();
        float density = Math.max(field(packet.scene(), eye, offset, partial).atEye(),
                field(packet.existing(), eye, offset, partial).atEye());
        float dim = density * .36f;
        if (dim <= .001f) return;
        event.setRed(event.getRed() * (1 - dim) + .047f * dim);
        event.setGreen(event.getGreen() * (1 - dim) + .028f * dim);
        event.setBlue(event.getBlue() * (1 - dim) + .076f * dim);
    }

    private GatewayEnvironment() {}
}

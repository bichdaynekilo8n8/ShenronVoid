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

public final class GatewayEnvironment {
    private static final int RADIUS = 128;
    private static final Matrix4f INVERSE = new Matrix4f();
    static final double OPEN_DARKNESS = .72;

    private record Sky(double weight, double time, double storm, double darkness, double falseDawn) {
        static final Sky CLEAR = new Sky(0,0,0,0,0);
    }

    private static Sky sky() {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        var camera = mc.gameRenderer.getMainCamera();
        if (level == null || !camera.isInitialized() || !CinematicRenderPipeline.primaryCamera()
                || !com.bich.shenron.world.altar.CovenantClientConfig.REALITY_EFFECTS.get()) return Sky.CLEAR;
        var received = UnknownGatewayPacket.client(level);
        if (received == null || received.packet().scene() == null) return Sky.CLEAR;
        var scene = received.packet().scene();
        if (scene.stage() == UnknownGatewayPacket.Stage.RETURN) return Sky.CLEAR;
        float partial = mc.getTimer().getGameTimeDeltaPartialTick(false);
        double age = received.age(level.getGameTime(), partial);
        double distance = camera.getPosition().distanceTo(scene.center());
        double local = 1 - ease(distance, 45, RADIUS);
        double weight = local * envelope(scene, age);
        double clock = scene.stage() == UnknownGatewayPacket.Stage.OPENING ? canonicalAge(scene.duration(),age) : 900;
        double dawn = scene.night() ? ease(clock,60,107)*(1-ease(clock,108,160)) : 0;
        double storm = local * ease(clock,151,214)*(1-ease(clock,794,900));
        return new Sky(weight, .5-.25*dawn, storm, weight, dawn*local);
    }

    public static float skyAngle(float original) {
        Sky sky=sky();
        double delta = sky.time - original;
        delta -= Math.floor(delta + .5);
        return (float)(original + delta * Math.min(1, sky.weight*1.37 + sky.falseDawn));
    }

    public static float stars(float original) {
        Sky sky=sky();
        return (float)Math.clamp(original*(1-.75*sky.falseDawn)+.78*sky.weight*(1-sky.storm),0,1);
    }

    public static Vec3 skyColor(Vec3 original) {
        Sky sky=sky();
        var dusk = new Vec3(.45,.18,.28).lerp(new Vec3(.024,.013,.064),Math.min(1,sky.darkness*1.6));
        return original.lerp(dusk,sky.weight).lerp(new Vec3(.66,.34,.42),sky.falseDawn*.7);
    }

    public static Vec3 cloudColor(Vec3 original) {
        Sky sky=sky();
        return original.lerp(new Vec3(.08,.06,.13),Math.min(.93,sky.storm*.67+sky.weight*.76));
    }

    public static float light(float original) {
        Sky sky=sky();
        return (float)Math.clamp(original*(1-.88*sky.darkness)+.38*sky.falseDawn,0,1);
    }

    record Field(Vec3 offset, float intensity, float height, float glow) {
        static final Field NONE = new Field(Vec3.ZERO, 0, 1,0);

        float atEye() {
            return intensity * (float) falloff(offset.length());
        }
    }

    private static double ritual(int duration,double age) {
        double clock=canonicalAge(duration,age);
        return .48*ease(clock,60,160)+.18*ease(clock,160,254)+.34*ease(clock,628,683)
                - .28*ease(clock,793,900);
    }

    static double envelope(Scene scene, double age) {
        return switch (scene.stage()) {
            case OPENING -> ritual(scene.duration(),age);
            case OPEN, RETURN -> OPEN_DARKNESS;
            case CLOSING -> OPEN_DARKNESS*(1-ease(age,0,CLOSE));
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
        float glow = com.bich.shenron.world.altar.CovenantClientConfig.GATEWAY_LIGHTS.get()
                ? (float)UnknownGatewayRenderer.aperture(scene, scene.age(offset, partial)) : 0;
        return new Field(relative, intensity, height, glow);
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
                    effect.safeGetUniform("PortalGlow").set(first.glow,second.glow);
                })) {
                    return;
                }
            }
        }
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
        var level = Minecraft.getInstance().level;
        var received = UnknownGatewayPacket.client(level);
        if (level == null || received == null) return;
        var eye = event.getCamera().getPosition();
        long offset = level.getGameTime() - received.receivedAt();
        float partial = (float)event.getPartialTick();
        var packet = received.packet();
        float density = Math.max(field(packet.scene(), eye, offset, partial).atEye(),
                field(packet.existing(), eye, offset, partial).atEye());
        float dim = density * (CinematicMaterials.enhancements() && !ShaderPackState.active() ? .18f : .36f);
        if (dim <= .001f) return;
        event.setRed(event.getRed() * (1 - dim) + .047f * dim);
        event.setGreen(event.getGreen() * (1 - dim) + .028f * dim);
        event.setBlue(event.getBlue() * (1 - dim) + .076f * dim);
    }

    private GatewayEnvironment() {}
}

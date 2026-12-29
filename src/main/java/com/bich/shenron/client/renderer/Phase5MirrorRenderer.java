package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.Phase5MirrorVisualPacket;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.particle.VoidTeleportOptions;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.LinkedHashMap;
import java.util.UUID;
import java.util.function.Function;


import static com.bich.shenron.combat.Phase5MirrorVisualPacket.Stage;

/** Mirror portal and fragmentation keyed to the native caster and clone receipts. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class Phase5MirrorRenderer {
    private static final int MAX_EVENTS = 64;
    private static final int CAST_LIFE = 42, ARRIVAL_LIFE = 22, SHATTER_LIFE = 30;
    private static final LinkedHashMap<UUID, Cue> CUES = new LinkedHashMap<>();
    private static final Function<ResourceLocation, RenderType> ECHO = Util.memoize(texture -> CinematicRenderPipeline.mesh(
            "shenron_mirror_echo", texture, VertexFormat.Mode.QUADS, true, false));
    private static ClientLevel level;

    private record Cue(Phase5MirrorVisualPacket packet, int life, Particle castParticle) {
        void clearCast() {
            if (castParticle != null) castParticle.remove();
        }
    }

    private Phase5MirrorRenderer() {}

    public static RenderType echoMaterial(ResourceLocation texture) { return ECHO.apply(texture); }

    public static Vec3 paneRight(Vec3 feet, Vec3 camera) {
        Vec3 normal = camera.subtract(feet).multiply(1, 0, 1).normalize();
        return normal.lengthSqr() < .01 ? new Vec3(1, 0, 0) : new Vec3(-normal.z, 0, normal.x);
    }

    public static Vec3 paneBase(Vec3 feet, Vec3 right, double scale) {
        return feet.add(right.scale(1.43 * scale)).add(right.cross(new Vec3(0, 1, 0)).scale(.28 * scale));
    }

    public static float materialization(ShenronBossEntity entity, float partial) {
        Cue cue = CUES.get(entity.getUUID());
        if (cue == null || entity.level() != level || cue.packet.stage() != Stage.ARRIVAL) return 1;
        float progress = (float) Math.clamp((level.getGameTime() + partial - cue.packet.tick()) / 13, 0, 1);
        return .14F + .86F * progress * progress * (3 - 2 * progress);
    }

    @SubscribeEvent
    public static void receive(Phase5MirrorVisualPacket.Received event) {
        resetLevel();
        Phase5MirrorVisualPacket packet = event.packet;
        if (level == null || !level.dimension().location().equals(packet.dimension())) return;
        Cue old = CUES.get(packet.actor());
        if (packet.stage() == Stage.CANCEL) {
            if (old != null && old.packet.stage() == Stage.CAST && old.packet.tick() == packet.tick()) {
                old.clearCast();
                CUES.remove(packet.actor());
            }
            return;
        }
        if (old != null && (old.packet.tick() > packet.tick()
                || old.packet.tick() == packet.tick() && old.packet.stage().ordinal() >= packet.stage().ordinal())) return;
        int life = switch (packet.stage()) {
            case CAST -> CAST_LIFE;
            case ARRIVAL -> ARRIVAL_LIFE;
            case SHATTER -> SHATTER_LIFE;
            default -> 0;
        };
        if (level.getGameTime() >= packet.tick() + life) return;
        if (old != null) old.clearCast();
        if (old == null && CUES.size() >= MAX_EVENTS) CUES.pollFirstEntry().getValue().clearCast();
        var at = packet.position();
        var options = new VoidTeleportOptions(switch (packet.stage()) {
            case CAST -> VoidTeleportOptions.RIBBON;
            case ARRIVAL -> VoidTeleportOptions.ARRIVAL_RING;
            case SHATTER -> VoidTeleportOptions.DEPARTURE;
            case CANCEL -> throw new IllegalStateException("Cancelled mirror cast");
        }, packet.scale(), 2.5F * packet.scale());
        Particle cast = null;
        if (packet.stage() == Stage.CAST) {
            cast = Minecraft.getInstance().particleEngine.createParticle(options, at.x, at.y, at.z, 0, 0, 0);
        } else {
            level.addParticle(options, at.x, at.y, at.z, 0, 0, 0);
        }
        CUES.put(packet.actor(), new Cue(packet, life, cast));
    }

    private static void resetLevel() {
        ClientLevel current = Minecraft.getInstance().level;
        if (current == level) return;
        CUES.values().forEach(Cue::clearCast);
        CUES.clear();
        level = current;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        resetLevel();
        if (level != null) CUES.values().removeIf(cue -> level.getGameTime() >= cue.packet.tick() + cue.life);
    }

}

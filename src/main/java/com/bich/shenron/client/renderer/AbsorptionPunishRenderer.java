package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.AbsorptionPunishPacket;
import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.LinkedHashMap;
import java.util.UUID;


@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class AbsorptionPunishRenderer {
    private static final int GOLD = 0xffaf35, GLINT = 0xffe8a2, VIOLET = 0xa842f2, VOID = 0x210932, LILAC = 0xe7aaff;
    private static final int MAX_HITS = 8, ARRIVAL = 20, LIFETIME = 34;
    private static final Vec3 UP = new Vec3(0, 1, 0), RIGHT = new Vec3(1, 0, 0);
    private static final LinkedHashMap<UUID, Hit> HITS = new LinkedHashMap<>();
    private static ClientLevel level;
    private static long clock;


    private static final class Hit {
        final AbsorptionPunishPacket packet;
        final long start;
        final double power, width, height;
        final int layers;
        boolean arrivalPlayed;

        Hit(AbsorptionPunishPacket packet, long start) {
            this.packet = packet;
            this.start = start;
            // Shields range from fractional hearts to modded bosses with hundreds of points.
            power = .20 + .80 * Math.min(1, Math.log1p(packet.removed()) / Math.log1p(40));
            width = Math.clamp(packet.width() * .56, .36, 3);
            height = Math.clamp(packet.height() * .55, .45, 4);
            layers = packet.removed() >= 16 ? 3 : 2;
        }

        Vec3 chest(float partial) {
            if (level.getEntity(packet.owner()) instanceof ShenronBossEntity boss && boss.isAlive()) {
                Vec3 chest = boss.getPosition(partial).add(0, boss.getBbHeight() * AbsorptionPunishPacket.CHEST_HEIGHT, 0);
                if (chest.distanceToSqr(packet.chest()) < 12 * 12)
                    return chest;
            }
            return packet.chest();
        }
    }

    private AbsorptionPunishRenderer() {}

    @SubscribeEvent
    public static void receive(AbsorptionPunishPacket.Received event) {
        reset(Minecraft.getInstance().level);
        var packet = event.packet;
        if (level == null || !Float.isFinite(packet.removed()) || packet.removed() <= 0
                || HITS.containsKey(packet.hit())) return;
        var hit = new Hit(packet, clock);
        if (HITS.size() >= MAX_HITS) HITS.pollFirstEntry();
        HITS.put(packet.hit(), hit);
        Vec3 at = packet.source();
        level.playLocalSound(at.x, at.y, at.z, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.HOSTILE,
                (float) (.65 + .7 * hit.power), (float) (1.2 - .36 * hit.power), false);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        reset(mc.level);
        if (level == null || mc.isPaused()) return;
        clock++;
        var iterator = HITS.values().iterator();
        while (iterator.hasNext()) {
            var hit = iterator.next();
            long age = clock - hit.start;
            if (age >= LIFETIME) {
                iterator.remove();
            } else if (age >= ARRIVAL && !hit.arrivalPlayed) {
                hit.arrivalPlayed = true;
                Vec3 at = hit.chest(1);
                level.playLocalSound(at.x, at.y, at.z, SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.HOSTILE,
                        (float) (.45 + .65 * hit.power), (float) (.82 + .16 * hit.power), false);
            }
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        reset(null);
    }

    private static void reset(ClientLevel current) {
        if (current == level) return;
        HITS.clear();
        level = current;
        clock = 0;
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (!CinematicRenderPipeline.translucent(event) || level == null || level != Minecraft.getInstance().level) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double now = clock + partial;
        var eye = event.getCamera().getPosition();
        var pose = event.getPoseStack();
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        var out = buffers.getBuffer(ShenronVfxGeometry.SILVER);
        for (Hit hit : HITS.values()) {
            double age = now - hit.start;
            float gain = ShenronVisualBudget.envelope(age - 2, ARRIVAL + 4, 3, 7);
            if (gain <= 0) continue;
            ShenronVfxGeometry.bolt(out, pose, hit.packet.source().subtract(eye), hit.chest(partial).subtract(eye),
                    hit.packet.hit().getLeastSignificantBits(), .07, ShenronVfxGeometry.color(gain * hit.power, 0xD6C3F7));
        }
        buffers.endBatch(ShenronVfxGeometry.SILVER);
    }
}

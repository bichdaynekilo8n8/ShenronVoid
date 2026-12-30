package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;

import java.util.Arrays;

/** Fixed camera-relative scene. Measures CPU time spent dispatching Photon leases. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
final class VfxBenchmark {
    private static final ResourceLocation EFFECT = ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "benchmark");
    private static final long SEED = 0x5348454E524F4E4CL;
    private static final int WARMUP = 30;
    private static final long[] TIMES = new long[120];
    private static VfxDirector.Key active;
    private static int visibleLayers;
    private static int frames = TIMES.length + WARMUP;
    private static long cast;

    @SubscribeEvent
    public static void commands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("shenvfx")
                .then(Commands.literal("benchmark")
                        .then(Commands.literal("photon").executes(ctx -> start()))
                        .then(Commands.literal("stop").executes(ctx -> stop()))));
    }

    private static int start() {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return 0;
        stop();
        var player = mc.player;
        var forward = player.getLookAngle().multiply(1, 0, 1).normalize();
        if (forward.lengthSqr() < .01) forward = new Vec3(0, 0, 1);
        float yaw = (float) Math.toDegrees(Math.atan2(-forward.x, forward.z));
        var origin = player.getEyePosition().add(forward.scale(9)).add(0, -.7, 0);
        var key = new VfxDirector.Key(EFFECT, player.getUUID(), ++cast);
        var attachment = new VfxAttachment.World(origin, yaw);
        if (!VfxDirector.update(mc.level, key, 0, mc.level.getGameTime(), SEED, attachment)) return 0;
        active = key;
        frames = 0;
        visibleLayers = 0;
        return 1;
    }

    private static int stop() {
        if (active != null) VfxDirector.stop(Minecraft.getInstance().level, active, 1, 0);
        reset();
        return 1;
    }

    static void reset() {
        active = null;
        frames = TIMES.length + WARMUP;
        visibleLayers = 0;
    }

    static boolean measuring() { return frames < TIMES.length + WARMUP; }

    static void sample(long nanos, int draws) {
        visibleLayers = Math.max(visibleLayers, draws);
        int index = frames++ - WARMUP;
        if (index >= 0) TIMES[index] = nanos;
        if (index != TIMES.length - 1) return;
        Arrays.sort(TIMES);
        String result = String.format(java.util.Locale.ROOT,
                "Photon VFX CPU dispatch p50 %.3f ms, p95 %.3f ms (%d ticks, up to %d submissions)",
                TIMES[TIMES.length / 2] / 1e6, TIMES[(int)(TIMES.length * .95) - 1] / 1e6,
                TIMES.length, visibleLayers);
        ShenronMod.LOGGER.info(result);
        Minecraft.getInstance().gui.getChat().addMessage(Component.literal(result));
    }

    private VfxBenchmark() {}
}

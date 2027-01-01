package com.bich.shenron.client.renderer;

import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.fracture.UnknownGatewayPacket.Received;
import com.bich.shenron.world.fracture.UnknownGatewayPacket.Scene;
import com.bich.shenron.world.fracture.UnknownGatewayPacket.Stage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

import static com.bich.shenron.client.renderer.SkillMeshes.*;

final class GatewayVfx {
    static final int ABYSSAL = 0x00e6c3, DESTRUCTION = 0xff2418, ETERNITY = 0x922bff, RIFT = 0xbc66ff;
    static final int[] COLORS = {ABYSSAL, DESTRUCTION, ETERNITY};
    static final Asset[] CORE = {Asset.GATEWAY_CORE_ABYSS, Asset.GATEWAY_CORE_RUIN, Asset.GATEWAY_CORE_ETERNITY};
    static final Asset[] AURA = {Asset.GATEWAY_AURA_ABYSS, Asset.GATEWAY_AURA_RUIN, Asset.GATEWAY_AURA_ETERNITY};
    static final CombatBursts.Cue[] IONS = {CombatBursts.Cue.GATEWAY_SOUL, CombatBursts.Cue.GATEWAY_CINDER,
            CombatBursts.Cue.GATEWAY_CRYSTAL};
    private record Spawn(Key key, CombatBursts.Cue cue, Stage stage, long beat, long until, int count) {}
    private static final ArrayDeque<Spawn> burstBudget = new ArrayDeque<>();
    private static final Map<Key, Long> lastBeat = new HashMap<>();
    private static int reserved;
    private static ClientLevel world;

    private GatewayVfx() {}

    static boolean model(Asset asset, Scene scene, int slot, Vec3 at, Vec3 axis,
                      double w, double h, double d, double alpha, double time) {
        if (alpha < .009 || w < .001 || h < .001 || d < .001 || !CinematicRenderPipeline.mainView()) return false;
        var mc = Minecraft.getInstance();
        if (mc.level == null) return false;
        var owner = key(scene, slot);
        return SovereignAssetRenderer.submit(asset, owner, at, axis, w, h, d, alpha, time,
                Priority.CUE, false, mc.gameRenderer.getMainCamera().getPosition().distanceTo(at));
    }

    static void clear() {
        for (var burst : burstBudget) VfxDirector.stopBurst(burst.cue, burst.key);
        burstBudget.clear();
        lastBeat.clear();
        reserved = 0;
        world = null;
    }

    static Key key(Scene scene, int slot) { return new Key(scene.base(), scene.seed(), slot); }

    static Vec3 ground(Minecraft mc, Vec3 point, double search) {
        var upper = point.add(0, search, 0);
        var lower = point.subtract(0, search, 0);
        var hit = mc.level.clip(new ClipContext(upper, lower, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        return hit.getType() == HitResult.Type.BLOCK ? hit.getLocation().add(0, .038, 0) : point.add(0, .04, 0);
    }

    static CombatBursts.Cue terrain(ClientLevel level,Vec3 surface) {
        var pos=net.minecraft.core.BlockPos.containing(surface.add(0,-.06,0));
        var block=level.getBlockState(pos);
        if (block.getFluidState().is(net.minecraft.tags.FluidTags.WATER)) return CombatBursts.Cue.GATEWAY_SURF;
        if (block.is(net.minecraft.tags.BlockTags.SNOW) || block.is(net.minecraft.tags.BlockTags.ICE)
                || level.getBlockState(pos.above()).is(net.minecraft.tags.BlockTags.SNOW)) return CombatBursts.Cue.GATEWAY_FROST;
        if (block.is(net.minecraft.tags.BlockTags.LEAVES) || block.is(net.minecraft.tags.BlockTags.DIRT))
            return CombatBursts.Cue.GATEWAY_FOLIAGE;
        return CombatBursts.Cue.GATEWAY_STONE_DUST;
    }

    static void burst(ClientLevel level, CombatBursts.Cue cue, Scene scene, int slot, long tick, Vec3 at, Vec3 axis) {
        long now = level.getGameTime();
        if (level != world) {
            clear();
            world = level;
        }
        while (!burstBudget.isEmpty() && burstBudget.getFirst().until <= now) {
            var expired = burstBudget.removeFirst();
            reserved -= expired.count;
            lastBeat.remove(expired.key, expired.beat);
        }
        var key = key(scene, slot);
        if (lastBeat.getOrDefault(key, Long.MIN_VALUE) == tick) return;
        int cost = 18;
        if (reserved + cost > quality().particles || !level.hasChunkAt(net.minecraft.core.BlockPos.containing(at))) return;
        if (CombatBursts.play(cue, key, tick, at, axis)) {
            lastBeat.put(key, tick);
            reserved += cost;
            burstBudget.addLast(new Spawn(key, cue, scene.stage(), tick, now + 54, cost));
        }
    }

    static void reconcile(Received received) {
        if (burstBudget.isEmpty()) return;
        var scene = received == null ? null : received.packet().scene();
        var existing = received == null ? null : received.packet().existing();
        var active = burstBudget.iterator();
        while (active.hasNext()) {
            var burst = active.next();
            if (matches(burst, scene) || matches(burst, existing)) continue;
            VfxDirector.stopBurst(burst.cue, burst.key);
            reserved -= burst.count;
            lastBeat.remove(burst.key, burst.beat);
            active.remove();
        }
    }

    private static boolean matches(Spawn burst, Scene scene) {
        return scene != null && !scene.paused() && scene.stage() == burst.stage
                && burst.key.equals(key(scene, burst.key.slot()));
    }

    static CovenantClientConfig.GatewayQuality quality() { return CovenantClientConfig.GATEWAY_QUALITY.get(); }

    static boolean reduced() {
        return CinematicMaterials.reduced() || CovenantClientConfig.REALITY_REDUCED_FLASH.get()
                || CovenantClientConfig.GATEWAY_REDUCED_FLASH.get();
    }
}

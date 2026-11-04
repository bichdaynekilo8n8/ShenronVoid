package com.bich.shenron.hud.client;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.event.ShenronHealthBarOverlay;
import com.bich.shenron.hud.LindverHudSyncPayload;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class LindverHudClientState {
    public static final class State {
        public final LindverTitleAnimation titleAnimation = new LindverTitleAnimation();
        public float armor;
        public int laserPhase;
        public long lastSeenTick;
        public long lastFrameNanos;
        public LindverHudMotion motion;
        public ShenronHealthBarOverlay.ShieldAnimationState shieldAnimation;
    }
    private static final Map<UUID, State> BARS = new HashMap<>();
    private static Object lastLevel;
    private LindverHudClientState() {}

    private static void checkLevel() {
        Object level = Minecraft.getInstance().level;
        if (level != lastLevel) {
            BARS.clear(); LindverHudParticles.clear(); lastLevel = level;
        }
    }

    public static void accept(LindverHudSyncPayload packet) {
        checkLevel();
        if (!packet.visible()) {
            BARS.remove(packet.barId()); LindverHudParticles.remove(packet.barId()); return;
        }
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        State state = BARS.computeIfAbsent(packet.barId(), ignored -> new State());
        float ratio = Float.isFinite(packet.armorMax()) && packet.armorMax() > 0
                ? LindverHudMotion.clamp(packet.armor() / packet.armorMax()) : 0;
        state.armor = ratio;
        state.laserPhase = Math.max(0, Math.min(2, packet.laserPhase()));
        state.lastSeenTick = level.getGameTime();
    }

    public static State get(UUID id) { checkLevel(); return BARS.get(id); }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        checkLevel();
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        long now = level.getGameTime();
        BARS.entrySet().removeIf(entry -> {
            boolean stale = now - entry.getValue().lastSeenTick > 160;
            if (stale) LindverHudParticles.remove(entry.getKey());
            return stale;
        });
    }
}

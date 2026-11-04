package com.bich.shenron.hud.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/** Bounded cosmetic shards; lifetimes use the same paused clock as the HUD. */
public final class LindverHudParticles {
    private static final ResourceLocation SHARD = ResourceLocation.fromNamespaceAndPath(
            "shenronvoid", "textures/gui/lindver/shard.png");
    private static final Map<UUID, List<Particle>> ACTIVE = new HashMap<>();
    private static final Random RNG = new Random();
    private record Particle(float x, float vx, float vy, float born, float life) {}
    private LindverHudParticles() {}
    public static void clear() { ACTIVE.clear(); }
    public static void remove(UUID id) { ACTIVE.remove(id); }

    public static void burst(UUID id, float age, boolean shattered) {
        List<Particle> list = ACTIVE.computeIfAbsent(id, unused -> new ArrayList<>());
        list.removeIf(p -> age - p.born >= p.life);
        for (int i = 0; i < (shattered ? 28 : 6) && list.size() < 48; i++) {
            float x = (RNG.nextBoolean() ? 190 : 618) + RNG.nextFloat() * 278;
            list.add(new Particle(x, (RNG.nextFloat() - .5f) * 95,
                    -25 - RNG.nextFloat() * 65, age, shattered ? .95f : .55f));
        }
    }

    public static void render(UUID id, GuiGraphics gui, float now) {
        List<Particle> list = ACTIVE.get(id);
        if (list == null) return;
        list.removeIf(p -> now - p.born >= p.life);
        for (Particle p : list) {
            float age = Math.max(0, now - p.born);
            float x = p.x + p.vx * age;
            float y = 73 + p.vy * age + 85 * age * age;
            if (x < 12 || x > 1060 || y < -68 || y > 150) continue;
            float alpha = Math.max(0, 1 - age / p.life);
            RenderSystem.setShaderColor(1, 1, 1, alpha);
            // Flush before changing shader color for the following particle.
            gui.blit(SHARD, Math.round(x), Math.round(y), 9, 9,
                    0f, 0f, 16, 16, 16, 16);
            gui.flush();
        }
        RenderSystem.setShaderColor(1, 1, 1, 1);
        if (list.isEmpty()) ACTIVE.remove(id);
    }
}

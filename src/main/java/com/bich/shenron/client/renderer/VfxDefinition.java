package com.bich.shenron.client.renderer;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Immutable visual timeline. Offsets are local to the attachment. Times are in client world ticks. */
record VfxDefinition(int duration, int fadeIn, int fadeOut, boolean portal, ResourceLocation sound, List<Layer> layers,
                     SharedVfx.Preset shared) {
    enum Shape { ORB, LASER, SMOKE, RIBBON, HALO }

    record Layer(Shape shape, VfxMaterialRegistry material, Vec3 offset, Vec3 span, double size, int tint,
                 int from, int until, SkillMeshes.Priority priority) {}

    float opacity(Layer layer, double age) {
        if (age < layer.from || age >= layer.until) return 0;
        double local = age - layer.from;
        int length = layer.until - layer.from;
        return ShenronVisualBudget.envelope(local, length, fadeIn, fadeOut)
                * layer.material.opacity(local / length);
    }
}

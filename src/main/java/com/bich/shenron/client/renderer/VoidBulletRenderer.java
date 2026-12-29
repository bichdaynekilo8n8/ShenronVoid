package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.VoidBulletPacket;
import com.bich.shenron.particle.VoidPulseOptions;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleTypes;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class VoidBulletRenderer {
    private VoidBulletRenderer() {}

    @SubscribeEvent
    public static void receive(VoidBulletPacket.Received event) {
        var level = Minecraft.getInstance().level;
        var shot = event.packet;
        if (level == null || !level.dimension().location().equals(shot.dimension())) return;
        var at = shot.to();
        if (shot.stage() == VoidBulletPacket.Stage.IMPACT) {
            level.addParticle(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 0, 0, 0);
        } else if (shot.stage() == VoidBulletPacket.Stage.FLIGHT) {
            if (shot.age() > 0 && shot.from().equals(at)) return;
            var direction = shot.velocity();
            var yaw = (float) Math.toDegrees(Math.atan2(direction.x, direction.z));
            var pitch = (float) -Math.toDegrees(Math.atan2(direction.y, direction.horizontalDistance()));
            level.addParticle(new VoidPulseOptions(yaw, pitch), at.x, at.y, at.z, 0, 0, 0);
        }
    }
}

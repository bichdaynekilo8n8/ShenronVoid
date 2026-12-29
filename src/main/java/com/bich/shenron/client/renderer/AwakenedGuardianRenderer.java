package com.bich.shenron.client.renderer;

import com.bich.shenron.world.fracture.FracturePacket.Effect;
import com.bich.shenron.world.fracture.FracturePacket.Kind;
import com.bich.shenron.world.fracture.GuardianAwakening;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import static com.bich.shenron.world.fracture.FractureTimeline.smooth;

final class AwakenedGuardianRenderer {
    private AwakenedGuardianRenderer() {}

    static Vec3 destination(Player holder,float partial) {
        return RelicHand.destination(holder,null,partial);
    }

    static double shake(Effect effect, double age, Vec3 camera) {
        if (effect.kind() == Kind.RELIC_CHANNEL) {
            var player = Minecraft.getInstance().player;
            if (player == null || player.getId() != effect.holderId()
                    || !com.bich.shenron.world.altar.CovenantClientConfig.REALITY_EFFECTS.get()) return 0;
            int end = effect.duration();
            return .19 * smooth(age, end - 20, end - 3) * (1 - smooth(age, end - 2, end));
        }
        if (effect.kind() != Kind.AWAKENING || effect.energy() == null || age < 0 || age >= GuardianAwakening.DURATION || !com.bich.shenron.world.altar.CovenantClientConfig.REALITY_EFFECTS.get()) return 0;
        var timeline = GuardianAwakening.forEnergy(effect.energy());
        double range = timeline == GuardianAwakening.VOID ? 58 : 32;
        double distance = 1 - smooth(camera.distanceTo(effect.origin()), 3, range);
        double time = age - timeline.burst;
        return distance * distance * smooth(time, -2, 1) * (1 - smooth(time, 1, 11)) * .51;
    }

}

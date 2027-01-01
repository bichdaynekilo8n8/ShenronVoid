package com.bich.shenron.client.renderer;

import com.bich.shenron.world.fracture.FracturePacket.Effect;
import com.bich.shenron.world.fracture.FracturePacket.Kind;
import com.bich.shenron.world.fracture.GuardianAwakening;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import static com.bich.shenron.world.fracture.FractureTimeline.smooth;

final class AwakenedGuardianRenderer {
    private AwakenedGuardianRenderer() {}

    static Vec3 destination(Player holder,float partial) {
        return RelicHand.destination(holder,null,partial);
    }

    static double shake(Effect effect, double age, Vec3 camera) {
        if (effect.kind() != Kind.AWAKENING || effect.energy() == null || age < 0 || age >= GuardianAwakening.DURATION || !com.bich.shenron.world.altar.CovenantClientConfig.REALITY_EFFECTS.get()) return 0;
        var timeline = GuardianAwakening.forEnergy(effect.energy());
        double range = timeline == GuardianAwakening.VOID ? 58 : 32;
        double distance = 1 - smooth(camera.distanceTo(effect.origin()), 3, range);
        double time = age - timeline.burst;
        Vec3 point=effect.source()==null || effect.destination()==null ? effect.origin() : effect.destination();
        double impact=(1-smooth(camera.distanceTo(point),2,range*.62))*(1-smooth(age,0,7))*.24;
        return impact + distance * distance * smooth(time, -2, 1) * (1 - smooth(time, 1, 11)) * .51;
    }

}

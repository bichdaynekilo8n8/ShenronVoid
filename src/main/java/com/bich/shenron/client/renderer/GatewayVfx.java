package com.bich.shenron.client.renderer;

import com.bich.shenron.world.altar.CovenantClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class GatewayVfx {
    private GatewayVfx() {}

    static Vec3 ground(Minecraft mc, Vec3 point, double search) {
        var hit = mc.level.clip(new ClipContext(point.add(0,search,0), point.add(0,-search,0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        return hit.getType() == HitResult.Type.BLOCK ? hit.getLocation().add(0,.038,0) : point.add(0,.04,0);
    }

    static CovenantClientConfig.GatewayQuality quality() { return CovenantClientConfig.GATEWAY_QUALITY.get(); }

    static boolean reduced() {
        return CinematicMaterials.reduced() || CovenantClientConfig.REALITY_REDUCED_FLASH.get()
                || CovenantClientConfig.GATEWAY_REDUCED_FLASH.get();
    }
}

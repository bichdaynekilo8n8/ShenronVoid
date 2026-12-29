package com.bich.shenron.mixin.client;

import com.bich.shenron.client.renderer.UnknownGatewayRenderer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;

@Pseudo
@Mixin(targets = "com.lowdragmc.photon.client.gameobject.FXObject", remap = false)
abstract class ImmersiveGatewayPhotonMixin {
    @Shadow public abstract Level getLevel();
    @Shadow public abstract String getName();

    // Photon stores its world separately from Particle.level. Immersive Portals reads
    // the inherited particle accessor on both tick and render, so expose the real owner.
    public ClientLevel portal_getWorld() {
        if (getName().startsWith("Shenron Gateway") && UnknownGatewayRenderer.portalPass()) return null;
        return getLevel() instanceof ClientLevel level ? level : null;
    }
}

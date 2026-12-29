package com.bich.shenron.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.IPGlobal;

/** Keep Minecraft's frame activation paths on both sides, including after an IP config reload. */
@Pseudo
@Mixin(targets = "qouteall.imm_ptl.core.platform_specific.IPConfig", remap = false)
abstract class ImmersiveVanillaPortalMixin {
    @Shadow public IPGlobal.NetherPortalMode netherPortalMode;
    @Shadow public IPGlobal.EndPortalMode endPortalMode;
    @Shadow public boolean lightVanillaNetherPortalWhenCrouching;

    @Inject(method = "<init>", at = @At("RETURN"), require = 1)
    private void shenron$frameDefaults(CallbackInfo ci) {
        shenron$vanillaFrames();
    }

    @Inject(method = "onConfigChanged", at = @At("HEAD"), require = 1)
    private void shenron$reloadFrames(CallbackInfo ci) {
        shenron$vanillaFrames();
    }

    @Unique
    private void shenron$vanillaFrames() {
        netherPortalMode = IPGlobal.NetherPortalMode.vanilla;
        endPortalMode = IPGlobal.EndPortalMode.vanilla;
        // IP's separate sneak + flint hook otherwise consumes the use before Minecraft handles it.
        lightVanillaNetherPortalWhenCrouching = false;
    }
}

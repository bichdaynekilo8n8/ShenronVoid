package com.bich.shenron.mixin;

import com.mojang.logging.LogUtils;
import net.neoforged.fml.loading.LoadingModList;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/** Vertical seam rendering uses the vanilla terrain buffers and shader passes. */
public final class VerticalSeamMixinPlugin implements IMixinConfigPlugin {
    private static final Set<String> VANILLA_TERRAIN_MIXINS = Set.of(
            "com.bich.shenron.mixin.client.VerticalSeamLevelRendererMixin",
            "com.bich.shenron.mixin.client.VerticalSeamViewAreaAccess",
            "com.bich.shenron.mixin.client.VerticalSeamShaderMixin");
    private static final Set<String> TERRAIN_RENDERERS = Set.of(
            "sodium", "embeddium", "rubidium", "iris", "oculus", "optifine",
            "immersive_portals", "immersive_portals_core", "imm_ptl", "immersiveportals");

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.endsWith(".PhotonFrameMixin") || mixinClassName.endsWith(".PhotonCompositeMixin")) {
            var photon = LoadingModList.get().getModFileById("photon");
            return photon != null && photon.getMods().stream().anyMatch(mod -> mod.getModId().equals("photon")
                    && mod.getVersion().toString().equals("2.2.9"));
        }
        if (mixinClassName.endsWith(".ImmersiveGatewayPhotonMixin")
                && LoadingModList.get().getModFileById("photon") == null) return false;
        if (mixinClassName.endsWith(".ImmersiveGatewayPhotonMixin")
                || mixinClassName.endsWith(".ImmersiveGatewayPortalMixin")
                || mixinClassName.endsWith(".ImmersiveVanillaPortalMixin")) {
            var file = LoadingModList.get().getModFileById("immersive_portals_core");
            return file != null && file.getMods().stream().anyMatch(mod -> mod.getModId().equals("immersive_portals_core")
                    && mod.getVersion().toString().equals("6.0.7"));
        }
        if (!VANILLA_TERRAIN_MIXINS.contains(mixinClassName)) return true;
        // Mixin applies before the runtime ModList is available.
        var mods = LoadingModList.get();
        boolean compatible = TERRAIN_RENDERERS.stream().noneMatch(id -> mods.getModFileById(id) != null);
        if (!compatible && mixinClassName.endsWith(".VerticalSeamLevelRendererMixin")) {
            LogUtils.getLogger().info("Shenron Void vertical seam: renderer fallback enabled; opposite-boundary meshes unavailable");
        }
        return compatible;
    }

    @Override public void onLoad(String mixinPackage) { }
    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) { }
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) { }
    @Override public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) { }
}

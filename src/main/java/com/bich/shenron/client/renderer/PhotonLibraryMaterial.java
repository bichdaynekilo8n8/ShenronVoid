package com.bich.shenron.client.renderer;

import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.IMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaDistortion;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaLayer;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTexture;

import static com.bich.shenron.client.renderer.VfxLibrary.Feature.*;

/** Builds a Photon 2.2.9 material when an emitter enters the pool. */
final class PhotonLibraryMaterial {
    private PhotonLibraryMaterial() {}

    static IMaterial create(VfxLibrary.Material recipe, boolean sceneDepth, boolean sceneColor) {
        var texture = new TextureMaterial(recipe.map());
        texture.setDiscardThreshold(.006f);
        if (recipe.features().stream().allMatch(feature -> feature == FLIPBOOK || feature == SOFT)) {
            if (recipe.has(SOFT) && sceneDepth) {
                texture.getSoftParticles().setEnable(true);
                texture.getSoftParticles().distance = .65f;
            }
            return texture;
        }

        var material = new KilaMaterial();
        material.slotRenderState = true;
        material.worldLight = !recipe.has(EMISSIVE);
        material.alphaClip = .006f;
        material.main.setEnable(true);
        material.main.texture.texture = recipe.map();
        material.main.texture.wrap(KilaTexture.Wrap.CLAMP, KilaTexture.Wrap.CLAMP);
        if (recipe.has(SCROLL)) {
            material.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.CLAMP);
            material.main.texture.scroll(.24f, 0);
        }
        if (recipe.has(GLOWMASK)) {
            material.layer.setEnable(true);
            material.layer.texture.texture = recipe.mask();
            material.layer.blend = KilaLayer.Blend.ADD;
            material.layer.affectsAlpha = false;
            material.layer.strength.value = .55f;
        }
        if (recipe.has(FRESNEL)) {
            material.fresnel.setEnable(true);
            material.fresnel.color = new HDRColor(.74f, .86f, 1, 1, .9f);
            material.fresnel.strength.value = .55f;
            material.fresnel.power = 2.6f;
        }
        if (recipe.has(DISSOLVE)) {
            material.dissolve.setEnable(true);
            material.dissolve.texture.texture = recipe.noise();
            material.dissolve.progress.value = 0;
            material.dissolve.edgeWidth.value = .12f;
            material.dissolve.edgeTint = true;
            material.dissolve.edgeColor = new HDRColor(.85f, .81f, 1, 1, 1.3f);
        }
        if (recipe.has(FLOW)) {
            material.distortion.setEnable(true);
            material.distortion.texture.texture = recipe.noise();
            material.distortion.mode = KilaDistortion.Mode.FLOW_MAP;
            material.distortion.strength.value = .1f;
            material.distortion.flowSpeed = .6f;
        }
        if (recipe.has(SOFT) && sceneDepth) {
            material.depth.setEnable(true);
            material.depth.distance = .65f;
        }
        if (recipe.has(DISTORTION) && sceneColor) {
            material.screenDistortion.setEnable(true);
            material.screenDistortion.texture.texture = recipe.noise();
            material.screenDistortion.strength.value = .018f;
            material.screenDistortion.keepForeground = true;
        }
        return material;
    }

    static boolean canSampleScene() {
        return CinematicMaterials.enhancements() && !ShaderPackState.active();
    }
}

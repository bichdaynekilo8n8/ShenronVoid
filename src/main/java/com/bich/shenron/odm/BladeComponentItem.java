package com.bich.shenron.odm;

import software.bernie.geckolib.animatable.GeoItem;
import software.bernie.geckolib.animatable.client.GeoRenderProvider;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;
import net.minecraft.world.item.Item;

import java.util.function.Consumer;

public class BladeComponentItem extends Item implements GeoItem {
    static Consumer<Consumer<GeoRenderProvider>> renderer;
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    public BladeComponentItem(Properties properties) { super(properties); }

    @Override public void createGeoRenderer(Consumer<GeoRenderProvider> consumer) { if (renderer != null) renderer.accept(consumer); }
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {}
    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
}

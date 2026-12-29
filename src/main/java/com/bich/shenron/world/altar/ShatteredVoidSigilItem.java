package com.bich.shenron.world.altar;

import com.bich.shenron.client.renderer.ShatteredVoidSigilRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import software.bernie.geckolib.animatable.GeoItem;
import software.bernie.geckolib.animatable.client.GeoRenderProvider;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.constant.dataticket.DataTicket;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.List;
import java.util.function.Consumer;

public final class ShatteredVoidSigilItem extends Item implements GeoItem {
    public enum Appearance {
        DORMANT("dormant"), RESONATING("resonating"), ACTIVATED("activated");

        private final String variant;
        private final RawAnimation animation;

        Appearance(String variant) {
            this.variant = variant;
            animation = RawAnimation.begin().thenLoop("animation.shattered_void_sigil." + variant);
        }

        public String variant() { return variant; }
    }

    public static final DataTicket<Appearance> APPEARANCE = new DataTicket<>("shattered_sigil_appearance", Appearance.class);
    private final AnimatableInstanceCache animations = GeckoLibUtil.createInstanceCache(this);

    public ShatteredVoidSigilItem(Properties properties) { super(properties); }

    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return animations; }

    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "sigil", 5, state -> {
            Appearance appearance = state.getData(APPEARANCE);
            return state.setAndContinue((appearance == null ? Appearance.DORMANT : appearance).animation);
        }));
    }

    @Override public void createGeoRenderer(Consumer<GeoRenderProvider> consumer) {
        consumer.accept(new GeoRenderProvider() {
            private ShatteredVoidSigilRenderer renderer;

            @Override public ShatteredVoidSigilRenderer getGeoItemRenderer() {
                if (renderer == null) renderer = new ShatteredVoidSigilRenderer();
                return renderer;
            }
        });
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("message.shenronvoid.covenant.hint"));
    }
}

package com.bich.shenron.odm;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import software.bernie.geckolib.animatable.GeoItem;
import software.bernie.geckolib.animatable.client.GeoRenderProvider;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.util.GeckoLibUtil;
import net.minecraft.world.entity.HumanoidArm;

import java.util.List;
import java.util.function.Consumer;

public class BladeItem extends SwordItem implements GeoItem {
    static final int MAX_EDGE = 40;
    private static final int LEGACY_MAX_EDGE = 100;
    static Consumer<Consumer<GeoRenderProvider>> renderer;
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private static final RawAnimation EJECT_LEFT = RawAnimation.begin().thenPlay("animation.blade.ejectleft");
    private static final RawAnimation EJECT_RIGHT = RawAnimation.begin().thenPlay("animation.blade.ejectright");

    public enum BladeState { EMPTY, FRESH, CHIPPED_1, CHIPPED_2, CHIPPED_3 }

    public BladeItem(Properties properties) {
        super(Tiers.IRON, properties.durability(Tiers.IRON.getUses())
                .attributes(SwordItem.createAttributes(Tiers.IRON, 3, -2.1F)));
    }

    private static CompoundTag data(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
    }

    public static int edge(ItemStack stack) {
        if (!(stack.getItem() instanceof BladeItem)) return 0;
        var tags = data(stack);
        if (tags.contains("BladeDamage", Tag.TAG_ANY_NUMERIC)) {
            return MAX_EDGE - Math.clamp(tags.getInt("BladeDamage"), 0, MAX_EDGE);
        }
        return migrateEdge(tags.getInt("BladeEdge"));
    }

    private static int migrateEdge(int edge) {
        int old = Math.clamp(edge, 0, LEGACY_MAX_EDGE);
        if (old == 0) return 0;
        if (old == LEGACY_MAX_EDGE) return MAX_EDGE;
        return Math.clamp(Math.round(old * (float) MAX_EDGE / LEGACY_MAX_EDGE), 1, MAX_EDGE - 1);
    }

    public static boolean isLoaded(ItemStack stack) {
        return stack.getItem() instanceof BladeItem && edge(stack) > 0;
    }

    public static BladeState getBladeState(ItemStack stack) {
        return stateForEdge(edge(stack));
    }

    private static BladeState stateForEdge(int edge) {
        if (edge == 0) return BladeState.EMPTY;
        if (edge > 30) return BladeState.FRESH;
        if (edge > 20) return BladeState.CHIPPED_1;
        if (edge > 10) return BladeState.CHIPPED_2;
        return BladeState.CHIPPED_3;
    }

    public static BladeState getVisualBladeState(ItemStack stack) {
        if (!shouldEject(stack)) return getBladeState(stack);
        var tags = data(stack);
        int edge = tags.contains("BladeEdge", Tag.TAG_ANY_NUMERIC)
                ? migrateEdge(tags.getInt("EjectOldEdge")) : tags.getInt("EjectOldEdge");
        return stateForEdge(edge);
    }
    public static boolean shouldEject(ItemStack stack) {
        return stack.getItem() instanceof BladeItem && data(stack).getBoolean("EjectAnimation");
    }

    static void wear(ItemStack stack, int amount, LivingEntity holder) {
        if (amount <= 0) return;
        updateEdge(stack, Math.max(0, edge(stack) - amount), holder);
    }

    static void wearOnSlash(ItemStack main, ItemStack off, LivingEntity holder) {
        ItemStack primary = isLoaded(main) ? main : off;
        BladeState before = getBladeState(primary);
        if (!isLoaded(main) || !isLoaded(off)) {
            wear(main, 1, holder);
            wear(off, 1, holder);
        } else {
            // Each loaded hand applies one damage to the shared wear state.
            int remaining = Math.max(0, edge(main) - 2);
            updateEdge(main, remaining, holder);
            updateEdge(off, remaining, holder);
        }
        if (before != getBladeState(primary)) {
            holder.level().playSound(null, holder, SoundEvents.ITEM_BREAK, SoundSource.PLAYERS, 1,
                    1.5F + holder.getRandom().nextFloat() * 0.1F);
        }
    }

    private static void updateEdge(ItemStack stack, int left, LivingEntity holder) {
        int before = edge(stack);
        if (before == 0 || before == left || holder.level().isClientSide()) return;
        boolean leftHand = (holder.getMainArm() == HumanoidArm.LEFT) == (holder.getMainHandItem() == stack);
        if (left == 0 && holder.level() instanceof net.minecraft.server.level.ServerLevel serverLevel) {
            GeoItem.getOrAssignId(stack, serverLevel);
        }
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            writeEdge(tag, left);
            if (left == 0) {
                tag.putBoolean("EjectAnimation", true);
                tag.putInt("EjectTicks", 18);
                tag.putInt("EjectOldEdge", before);
                tag.putBoolean("EjectLeft", leftHand);
            }
        });
    }

    private static void writeEdge(CompoundTag tag, int edge) {
        tag.remove("BladeEdge");
        tag.putInt("BladeDamage", MAX_EDGE - edge);
    }

    static void load(ItemStack stack) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            writeEdge(tag, MAX_EDGE);
            clearEjection(tag);
        });
    }

    private static void clearEjection(CompoundTag tag) {
        tag.remove("EjectTicks");
        tag.remove("EjectAnimation");
        tag.remove("EjectOldEdge");
        tag.remove("EjectLeft");
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (!(level instanceof net.minecraft.server.level.ServerLevel serverLevel)) return;
        var tags = data(stack);
        boolean ejecting = tags.getBoolean("EjectAnimation");
        boolean legacy = tags.contains("BladeEdge", Tag.TAG_ANY_NUMERIC);
        if (!ejecting && !legacy) return;
        if (ejecting) GeoItem.getOrAssignId(stack, serverLevel);
        boolean left = entity instanceof LivingEntity holder && (holder.getMainArm() == HumanoidArm.LEFT)
                == (holder.getMainHandItem() == stack);
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            if (legacy) {
                writeEdge(tag, edge(stack));
                if (ejecting) tag.putInt("EjectOldEdge", migrateEdge(tag.getInt("EjectOldEdge")));
            }
            if (!ejecting) return;
            int ticks = tag.getInt("EjectTicks") - 1;
            if (ticks <= 0) {
                clearEjection(tag);
            } else {
                tag.putInt("EjectTicks", ticks);
                tag.putBoolean("EjectLeft", left);
            }
        });
    }

    @Override public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        if (!isLoaded(stack)) return false;
        wear(stack, 1, attacker);
        return true;
    }
    @Override public Component getName(ItemStack stack) {
        return isLoaded(stack) ? super.getName(stack) : Component.translatable("item.shenronvoid.odm_grip");
    }
    @Override public void postHurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {}
    @Override public boolean isBarVisible(ItemStack stack) { return true; }
    @Override public int getBarWidth(ItemStack stack) { return Math.round(13.0F * edge(stack) / MAX_EDGE); }
    @Override public int getBarColor(ItemStack stack) { return 0xA6D7E6; }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltips, TooltipFlag flag) {
        tooltips.add(Component.translatable("odm.shenronvoid.blade_status", edge(stack), MAX_EDGE));
        tooltips.add(Component.translatable("odm.shenronvoid.blade_reload"));
        tooltips.add(Component.translatable("odm.shenronvoid.dual_slash"));
    }

    @Override public void createGeoRenderer(Consumer<GeoRenderProvider> consumer) { if (renderer != null) renderer.accept(consumer); }
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "eject", 0, state -> {
            ItemStack stack = state.getData(DataTickets.ITEMSTACK);
            if (stack == null || !shouldEject(stack)) {
                state.getController().forceAnimationReset();
                return PlayState.STOP;
            }
            return state.setAndContinue(data(stack).getBoolean("EjectLeft") ? EJECT_LEFT : EJECT_RIGHT);
        }));
    }
    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
}

package com.bich.shenron.odm;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.registry.ModItems;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;
import java.util.UUID;

final class OdmGasTank extends BaseEntityBlock {
    static final int CAPACITY = 2500;
    static final int CLUSTER_GAS = 25;
    private static final String GAS = "Gas";
    private static final IntegerProperty SECTION = IntegerProperty.create("section", 0, 2);
    private static final VoxelShape BODY = Block.box(4, 0, 4, 12, 16, 12);
    private static final MapCodec<OdmGasTank> CODEC = simpleCodec(OdmGasTank::new);
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ShenronMod.MODID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ShenronMod.MODID);
    static final net.neoforged.neoforge.registries.DeferredBlock<OdmGasTank> BLOCK = BLOCKS.register("gas_tank",
            () -> new OdmGasTank(Properties.of().strength(2, 6).sound(SoundType.METAL).noOcclusion()
                    .pushReaction(PushReaction.BLOCK)));
    static final net.neoforged.neoforge.registries.DeferredItem<BlockItem> ITEM = ModItems.ITEMS.register("gas_tank",
            () -> new BlockItem(BLOCK.get(), new Item.Properties().stacksTo(1)) {
                @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
                    lines.add(Component.translatable("odm.shenronvoid.tank_gas", stored(stack), CAPACITY));
                }
            });
    private static final net.neoforged.neoforge.registries.DeferredHolder<BlockEntityType<?>, BlockEntityType<Tank>> ENTITY =
            ENTITIES.register("gas_tank", () -> BlockEntityType.Builder.of(Tank::new, BLOCK.get()).build(null));

    static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ENTITIES.register(bus);
    }

    private OdmGasTank(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(SECTION, 0));
    }

    @Override protected MapCodec<OdmGasTank> codec() { return CODEC; }
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) { return BODY; }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(SECTION);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var level = context.getLevel();
        var pos = context.getClickedPos();
        for (int section = 1; section <= 2; section++) {
            var upper = pos.above(section);
            if (level.isOutsideBuildHeight(upper) || !level.getWorldBorder().isWithinBounds(upper)
                    || !level.getBlockState(upper).canBeReplaced()
                    || context.getPlayer() != null && !level.mayInteract(context.getPlayer(), upper)) return null;
        }
        return defaultBlockState();
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(SECTION) == 0 ? new Tank(pos, state) : null;
    }

    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        if (level.isClientSide()) return;
        for (int section = 1; section <= 2; section++)
            level.setBlock(pos.above(section), state.setValue(SECTION, section), Block.UPDATE_CLIENTS);
        if (level.getBlockEntity(pos) instanceof Tank tank) tank.store(stored(stack));
    }

    @Override protected BlockState updateShape(BlockState state, Direction side, BlockState neighbor,
                                              LevelAccessor level, BlockPos pos, BlockPos other) {
        int section = state.getValue(SECTION);
        if (side == Direction.UP && section < 2 && (!neighbor.is(this) || neighbor.getValue(SECTION) != section + 1)
                || side == Direction.DOWN && section > 0 && (!neighbor.is(this) || neighbor.getValue(SECTION) != section - 1))
            return Blocks.AIR.defaultBlockState();
        return super.updateShape(state, side, neighbor, level, pos, other);
    }

    @Override public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        var base = pos.below(state.getValue(SECTION));
        if (player.isCreative() && level.getBlockEntity(base) instanceof Tank tank && tank.gas == 0)
            tank.skipDrop = true;
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (!next.is(this) && !level.isClientSide() && level.getBlockEntity(pos) instanceof Tank tank && !tank.skipDrop) {
            var stack = ITEM.toStack();
            stack.update(DataComponents.CUSTOM_DATA, CustomData.EMPTY,
                    data -> data.update(tag -> tag.putInt(GAS, tank.gas)));
            popResource(level, pos, stack);
        }
        super.onRemove(state, level, pos, next, moving);
    }

    @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                        Player player, InteractionHand hand, BlockHitResult hit) {
        var base = pos.below(state.getValue(SECTION));
        boolean cluster = stack.is(OdmItems.ICE_BURST_CLUSTER.get());
        boolean canister = stack.is(OdmItems.GAS.get());
        if (!cluster && hand != InteractionHand.MAIN_HAND) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        boolean gear = !cluster && !canister && OdmHarness.isGear(OdmHarness.getGear(player))
                && !player.getOffhandItem().is(OdmItems.ICE_BURST_CLUSTER.get());
        if (!cluster && !canister && !gear) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (level.isClientSide()) return ItemInteractionResult.SUCCESS;
        if (!(level.getBlockEntity(base) instanceof Tank tank)) return ItemInteractionResult.FAIL;
        long time = level.getGameTime();
        if (cluster) {
            if (tank.gas == CAPACITY) return feedback(player, "tank_full");
            tank.store(tank.gas + CLUSTER_GAS);
            if (!player.isCreative()) stack.shrink(1);
        } else {
            if (tank.gas <= 0) return feedback(player, "tank_empty");
            if (time < tank.reservedUntil && !player.getUUID().equals(tank.user)) return feedback(player, "tank_busy");
            var equipped = OdmHarness.getGear(player);
            int held = canister ? GasCanisterItem.getGas(stack) : OdmItems.getGasFromGear(equipped);
            int limit = canister ? GasCanisterItem.MAX_GAS : OdmItems.getMaxGasForGear(equipped);
            if (held >= limit) return feedback(player, canister ? "canister_full" : "tank_gear_full");
            int rate = canister ? 20 : time / 4 % 3 == 0 ? 14 : 13;
            int moved = Math.min(rate, Math.min(tank.gas, limit - held));
            if (canister) GasCanisterItem.setGas(stack, held + moved);
            else OdmHarness.updateGas(player, held + moved);
            tank.store(tank.gas - moved);
            tank.user = player.getUUID();
            tank.reservedUntil = tank.gas > 0 && held + moved < limit ? time + 7 : 0;
        }
        level.playSound(null, base, SoundEvents.BUCKET_FILL_LAVA, SoundSource.BLOCKS, .65f, cluster ? 1.7f : 1.15f);
        if (level instanceof ServerLevel server)
            server.sendParticles(net.minecraft.core.particles.ParticleTypes.WHITE_SMOKE, base.getX()+.5,
                    base.getY()+2.9, base.getZ()+.5, 3, .13, .045, .13, .01);
        return ItemInteractionResult.CONSUME;
    }

    private static ItemInteractionResult feedback(Player player, String id) {
        if (player instanceof net.minecraft.server.level.ServerPlayer server && server.connection != null)
            player.displayClientMessage(Component.translatable("odm.shenronvoid." + id), true);
        return ItemInteractionResult.CONSUME;
    }

    static int stored(ItemStack stack) {
        return Math.clamp(stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getInt(GAS), 0, CAPACITY);
    }

    static final class Tank extends BlockEntity {
        private int gas;
        private UUID user;
        private long reservedUntil;
        private boolean skipDrop;

        Tank(BlockPos pos, BlockState state) { super(ENTITY.get(), pos, state); }

        void store(int value) {
            gas = Math.clamp(value, 0, CAPACITY);
            setChanged();
        }

        @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.putInt(GAS, gas);
        }

        @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            gas = Math.clamp(tag.getInt(GAS), 0, CAPACITY);
        }
    }
}

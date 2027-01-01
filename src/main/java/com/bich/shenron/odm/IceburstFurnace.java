package com.bich.shenron.odm;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.registry.ModItems;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

final class IceburstFurnace extends BaseEntityBlock {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ShenronMod.MODID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ShenronMod.MODID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, ShenronMod.MODID);
    static final DeferredBlock<IceburstFurnace> BLOCK = BLOCKS.register("iceburst_furnace",
            () -> new IceburstFurnace(Properties.of().strength(3.5F).sound(SoundType.STONE)
                    .lightLevel(state -> state.getValue(BlockStateProperties.LIT) ? 13 : 0)));
    static final DeferredBlock<Block> ICEBURST = BLOCKS.registerSimpleBlock("block_of_iceburst",
            Properties.of().strength(1.5F, 6).sound(SoundType.GLASS).lightLevel(state -> 15));
    static final DeferredItem<BlockItem> ITEM = ModItems.ITEMS.registerSimpleBlockItem("iceburst_furnace", BLOCK, new Item.Properties());
    static final DeferredItem<BlockItem> ICEBURST_ITEM = ModItems.ITEMS.registerSimpleBlockItem("block_of_iceburst", ICEBURST, new Item.Properties());
    static final DeferredHolder<BlockEntityType<?>, BlockEntityType<IceburstFurnaceEntity>> ENTITY = ENTITIES.register("iceburst_furnace",
            () -> BlockEntityType.Builder.of(IceburstFurnaceEntity::new, BLOCK.get()).build(null));
    static final DeferredHolder<MenuType<?>, MenuType<IceburstFurnaceMenu>> MENU = MENUS.register("iceburst_furnace",
            () -> new MenuType<>(IceburstFurnaceMenu::new, FeatureFlags.DEFAULT_FLAGS));
    private static final MapCodec<IceburstFurnace> CODEC = simpleCodec(IceburstFurnace::new);

    static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ENTITIES.register(bus);
        MENUS.register(bus);
    }

    private IceburstFurnace(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH)
                .setValue(BlockStateProperties.LIT, false));
    }

    @Override protected MapCodec<IceburstFurnace> codec() { return CODEC; }
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.HORIZONTAL_FACING, BlockStateProperties.LIT);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(BlockStateProperties.HORIZONTAL_FACING,
                rotation.rotate(state.getValue(BlockStateProperties.HORIZONTAL_FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(BlockStateProperties.HORIZONTAL_FACING)));
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new IceburstFurnaceEntity(pos, state); }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() ? null : createTickerHelper(type, ENTITY.get(), IceburstFurnaceEntity::tick);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof IceburstFurnaceEntity furnace) player.openMenu(furnace);
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (state.is(next.getBlock())) return;
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof IceburstFurnaceEntity furnace) {
            Containers.dropContents(level, pos, furnace);
        }
        super.onRemove(state, level, pos, next, moving);
    }
}

/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SupportType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

final class Loom extends BaseEntityBlock implements WoodWater
{
    static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;
    static BlockEntityType<LoomData> type;
    static void register(Iterable<String> woods)
    {
        for (String item : List.of("wool", "wool_yarn", "jute_fiber", "burlap_cloth", "silk_cloth", "papyrus_strip", "soaked_papyrus_strip", "unrefined_paper"))
            LFC.item(item, Item::new);
        LFC.item("spindle", p -> new Item(p.durability(40)));
        List<Block> blocks = new ArrayList<>();
        for (String wood : woods)
        {
            Block loom = LFC.block("wood/loom/" + wood, Loom::new);
            blocks.add(loom);
            FlammableBlockRegistry.getDefaultInstance().add(loom, 5, 20);
        }
        type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("loom"),
            FabricBlockEntityTypeBuilder.create(LoomData::new, blocks.toArray(Block[]::new)).build());
        ItemStorage.SIDED.registerForBlockEntity(LoomData::storage, type);
        LoomRecipes.register();
        // Vanilla sheep stand in for the not-yet-ported TFC woolly livestock.
        // Keep their normal dyed-wool drops, and add the raw fiber used by the TFC spindle.
        net.fabricmc.fabric.api.loot.v3.LootTableEvents.MODIFY.register((id, table, source, registries) -> {
            if (source.isBuiltin() && id.equals(net.minecraft.world.level.storage.loot.BuiltInLootTables.SHEAR_SHEEP))
                table.withPool(net.minecraft.world.level.storage.loot.LootPool.lootPool().add(
                    net.minecraft.world.level.storage.loot.entries.LootItem.lootTableItem(LFC.item("wool"))));
        });
    }
    private Loom(Properties properties)
    {
        super(properties.strength(2.5f).sound(BlockSoundSets.WOOD).ignitedByLava().noOcclusion());
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(FLUID, Content.EMPTY));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING, FLUID); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context)
    {
        BlockPos below = context.getClickedPos().below();
        if (!context.getLevel().getBlockState(below).isFaceSturdy(context.getLevel(), below, Direction.UP, SupportType.CENTER)) return null;
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite()).setValue(FLUID, WoodWater.of(context.getLevel().getFluidState(context.getClickedPos())));
    }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
    {
        return switch (state.getValue(FACING)) {
            case EAST -> box(2, 0, 1, 8, 16, 15);
            case WEST -> box(8, 0, 1, 14, 16, 15);
            case SOUTH -> box(1, 0, 2, 15, 16, 8);
            default -> box(1, 0, 8, 15, 16, 14);
        };
    }
    @Override protected FluidState getFluidState(BlockState state) { return WoodWater.fluid(state); }
    @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
    {
        BlockPos below = pos.below();
        return level.getBlockState(below).isFaceSturdy(level, below, Direction.UP, SupportType.CENTER);
    }
    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random)
    {
        if (direction == Direction.DOWN && !state.canSurvive(level, pos)) return state.getFluidState().createLegacyBlock();
        FluidState fluid = state.getFluidState();
        if (!fluid.isEmpty()) ticks.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level));
        return super.updateShape(state, level, ticks, pos, direction, neighborPos, neighbor, random);
    }
    @Override protected List<ItemStack> getDrops(BlockState state, LootParams.Builder loot)
    {
        if (loot.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof LoomData loom && loom.unresolved()) return List.of();
        return super.getDrops(state, loot);
    }
    @Override protected BlockState rotate(BlockState state, Rotation rotation) { return state.setValue(FACING, rotation.rotate(state.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState state, Mirror mirror) { return state.setValue(FACING, mirror.mirror(state.getValue(FACING))); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new LoomData(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> actual)
    { return level.isClientSide() ? null : createTickerHelper(actual, type, LoomData::tick); }
    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
    {
        if (!level.getFluidState(pos).isEmpty()) return InteractionResult.PASS;
        if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof LoomData loom) return loom.use(server, player, hand);
        return InteractionResult.SUCCESS;
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit)
    {
        if (!level.getFluidState(pos).isEmpty()) return InteractionResult.PASS;
        if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof LoomData loom) return loom.use(server, player, InteractionHand.MAIN_HAND);
        return InteractionResult.SUCCESS;
    }
}

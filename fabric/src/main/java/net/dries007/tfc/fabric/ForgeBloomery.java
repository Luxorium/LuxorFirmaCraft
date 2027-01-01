/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

final class ForgeBloomery extends BaseEntityBlock
{
    static final TagKey<Block> INSULATION = TagKey.create(Registries.BLOCK, LFC.id("bloomery_insulation"));
    static BlockEntityType<ForgeBloomeryData> TYPE;
    static void register()
    {
        ForgeBloom.register(); ForgeBloomRecipe.register();
        final Block block = LFC.block("bloomery", ForgeBloomery::new);
        TYPE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("bloomery"), FabricBlockEntityTypeBuilder.create(ForgeBloomeryData::new, block).build());
    }
    ForgeBloomery(Properties p) { super(p.strength(3f).noOcclusion().lightLevel(s -> s.getValue(LIT) ? 15 : 0)); registerDefaultState(defaultBlockState().setValue(HORIZONTAL_FACING, Direction.NORTH).setValue(LIT, false).setValue(OPEN, false)); }
    @Override protected BlockState rotate(BlockState state, net.minecraft.world.level.block.Rotation rotation)
    { return state.setValue(HORIZONTAL_FACING, rotation.rotate(state.getValue(HORIZONTAL_FACING))); }
    @Override protected BlockState mirror(BlockState state, net.minecraft.world.level.block.Mirror mirror)
    { return state.setValue(HORIZONTAL_FACING, mirror.mirror(state.getValue(HORIZONTAL_FACING))); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(HORIZONTAL_FACING, LIT, OPEN); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new ForgeBloomeryData(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type)
    { return level.isClientSide() ? null : createTickerHelper(type, TYPE, ForgeBloomeryData::tick); }
    static boolean gateValid(LevelReader level, BlockPos pos, Direction.Axis axis)
    {
        if (!level.getBlockState(pos.above()).is(INSULATION) || !level.getBlockState(pos.below()).is(INSULATION)) return false;
        final Direction a = axis == Direction.Axis.X ? Direction.NORTH : Direction.WEST;
        return level.getBlockState(pos.relative(a)).is(INSULATION) && level.getBlockState(pos.relative(a.getOpposite())).is(INSULATION);
    }
    static int maximumHeight(LevelReader level, BlockPos center)
    {
        return Math.min(level.getMaxY() - center.getY(), TFCConfig.SERVER.bloomeryMaxChimneyHeight.get());
    }
    static int chimney(LevelReader level, BlockPos center)
    {
        int height = 0;
        for (int i = 1, max = maximumHeight(level, center); i <= max; i++)
        {
            final BlockPos pos = center.above(i); final BlockState inside = level.getBlockState(pos);
            if (!inside.isAir() && !(inside.getBlock() instanceof ForgeMolten)) break;
            boolean enclosed = true;
            for (Direction dir : Direction.Plane.HORIZONTAL) enclosed &= level.getBlockState(pos.relative(dir)).is(INSULATION);
            if (!enclosed) break;
            height++;
        }
        return height;
    }
    static int capacity(LevelReader level, BlockPos gate, Direction facing)
    {
        final BlockPos center = gate.relative(facing.getOpposite());
        final BlockState inside = level.getBlockState(center);
        if ((!inside.isAir() && !(inside.getBlock() instanceof ForgeMolten) && !(inside.getBlock() instanceof ForgeBloom)) || !level.getBlockState(center.below()).is(INSULATION) || !gateValid(level, gate, facing.getAxis())) return 0;
        for (Direction dir : Direction.Plane.HORIZONTAL)
            if (dir != facing && !level.getBlockState(center.relative(dir)).is(INSULATION)) return 0;
        return Math.clamp((long) chimney(level, center) * TFCConfig.SERVER.bloomeryCapacity.get(), 0, Integer.MAX_VALUE);
    }
    static boolean ignite(ServerLevel level, BlockPos pos)
    {
        return level.getBlockState(pos).getBlock() instanceof ForgeBloomery && level.getBlockEntity(pos) instanceof ForgeBloomeryData data && data.light(level);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx)
    {
        for (Direction dir : ctx.getNearestLookingDirections())
            if (dir.getAxis().isHorizontal() && gateValid(ctx.getLevel(), ctx.getClickedPos(), dir.getAxis())) return defaultBlockState().setValue(HORIZONTAL_FACING, dir.getOpposite());
        return null;
    }
    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
        Direction direction, BlockPos neighbor, BlockState neighborState, RandomSource random)
    { return gateValid(level, pos, state.getValue(HORIZONTAL_FACING).getAxis()) ? state : Blocks.AIR.defaultBlockState(); }
    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
    {
        if (stack.is(LFC.item("firestarter")) || stack.is(LFC.item("flint_and_pyrite")) || stack.is(net.minecraft.world.item.Items.FLINT_AND_STEEL) || stack.is(net.minecraft.world.item.Items.FIRE_CHARGE)) return InteractionResult.PASS;
        return toggle(state, level, pos);
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) { return toggle(state, level, pos); }
    private static InteractionResult toggle(BlockState state, Level level, BlockPos pos)
    {
        if (state.getValue(LIT)) return InteractionResult.PASS;
        if (!level.isClientSide()) level.setBlock(pos, state.cycle(OPEN), Block.UPDATE_ALL);
        return InteractionResult.SUCCESS;
    }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx)
    {
        if (state.getValue(OPEN)) return switch (state.getValue(HORIZONTAL_FACING)) {
            case NORTH -> Shapes.or(box(0,15,0,16,16,2), box(0,0,0,16,1,2), box(0,1,0,2,15,8), box(14,1,0,16,15,8));
            case SOUTH -> Shapes.or(box(0,15,14,16,16,16), box(0,0,14,16,1,16), box(0,1,8,2,15,16), box(14,1,8,16,15,16));
            case WEST -> Shapes.or(box(0,15,0,2,16,16), box(0,0,0,2,1,16), box(0,1,0,8,15,2), box(0,1,14,8,15,16));
            default -> Shapes.or(box(14,15,0,16,16,16), box(14,0,0,16,1,16), box(8,1,0,16,15,2), box(8,1,14,16,15,16)); };
        return switch (state.getValue(HORIZONTAL_FACING)) {
            case NORTH -> box(0, 0, 0, 16, 16, 2); case SOUTH -> box(0, 0, 14, 16, 16, 16);
            case WEST -> box(0, 0, 0, 2, 16, 16); default -> box(14, 0, 0, 16, 16, 16); };
    }
}

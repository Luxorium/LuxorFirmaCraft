/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.GrowingPlantHeadBlock;
import net.minecraft.world.level.block.GrowingPlantBodyBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

final class PlantExtras
{
    private static final TagKey<Block> DRY = TagKey.create(Registries.BLOCK, LFC.id("dry_plant_plantable_on"));
    private static final TagKey<Block> EPIPHYTE = TagKey.create(Registries.BLOCK, LFC.id("epiphyte_plantable_on"));
    private static boolean dry(LevelReader level, BlockPos pos)
    {
        final BlockState below = level.getBlockState(pos.below());
        return below.is(DRY);
    }
    private static void hurt(Level level, Entity entity)
    {
        if (level instanceof ServerLevel server) entity.hurtServer(server, entity.damageSources().cactus(), 1f);
    }

    static final class Shrub extends WildPlant
    {
        Shrub(Properties p) { super(p.replaceable(), null); }
        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return box(0, 0, 0, 16, 16, 16); }
    }
    static final class TallShrub extends WildPlant.TallGrass
    {
        TallShrub(Properties p) { super(p); }
        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return box(0, 0, 0, 16, 16, 16); }
    }
    static final class Perched extends WildPlant
    {
        Perched(Properties p) { super(p.replaceable(), null); }
        @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
        {
            final BlockState below = level.getBlockState(pos.below());
            return below.is(EPIPHYTE);
        }
    }
    static final class WallPlant extends WildPlant
    {
        static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
        WallPlant(Properties p) { super(p.replaceable(), null); registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH)); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING); }
        @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) { return level.getBlockState(pos.relative(state.getValue(FACING).getOpposite())).is(BlockTags.LOGS); }
        @Override public BlockState getStateForPlacement(BlockPlaceContext context)
        {
            final Direction face = context.getClickedFace();
            return face.getAxis().isHorizontal() ? defaultBlockState().setValue(FACING, face) : null;
        }
        @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random)
        {
            return direction == state.getValue(FACING).getOpposite() && !canSurvive(state, level, pos) ? Blocks.AIR.defaultBlockState() : state;
        }
        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
        {
            return switch (state.getValue(FACING)) {
                case NORTH -> box(0,0,4,16,16,16); case SOUTH -> box(0,0,0,16,16,12);
                case WEST -> box(4,0,0,16,16,16); default -> box(0,0,0,12,16,16);
            };
        }
        @Override protected BlockState rotate(BlockState state, Rotation rotation) { return state.setValue(FACING, rotation.rotate(state.getValue(FACING))); }
        @Override protected BlockState mirror(BlockState state, Mirror mirror) { return state.setValue(FACING, mirror.mirror(state.getValue(FACING))); }
    }
    static final class Cactus extends Block
    {
        static final EnumProperty<DoubleBlockHalf> PART = EnumProperty.create("part", DoubleBlockHalf.class);
        private final boolean solid;
        Cactus(Properties p, boolean solid)
        {
            super((solid ? p : p.noCollision().replaceable()).noOcclusion().strength(0.25f).sound(BlockSoundSets.WOOL).randomTicks().pushReaction(PushReaction.POPPED));
            this.solid = solid;
            registerDefaultState(defaultBlockState().setValue(PART, DoubleBlockHalf.LOWER));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(PART); }
        @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
        {
            if (solid) for (Direction side : Direction.Plane.HORIZONTAL)
            {
                final BlockPos adjacent = pos.relative(side);
                if (level.getBlockState(adjacent).isSolid() || level.getFluidState(adjacent).is(FluidTags.LAVA)) return false;
            }
            if (state.getValue(PART) == DoubleBlockHalf.LOWER) return dry(level, pos);
            final BlockState below = level.getBlockState(pos.below());
            return below.is(this) && below.getValue(PART) == DoubleBlockHalf.LOWER;
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext context)
        {
            final BlockPos p = context.getClickedPos();
            return context.getLevel().isInsideBuildHeight(p.getY()+1) && context.getLevel().getBlockState(p.above()).canBeReplaced(context) ? defaultBlockState() : null;
        }
        @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack)
        {
            level.setBlock(pos.above(), state.setValue(PART, DoubleBlockHalf.UPPER), UPDATE_ALL);
        }
        @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction side, BlockPos other, BlockState neighbor, RandomSource random)
        {
            final DoubleBlockHalf part = state.getValue(PART);
            if (side == (part == DoubleBlockHalf.LOWER ? Direction.UP : Direction.DOWN))
                return neighbor.is(this) && neighbor.getValue(PART) != part ? state : Blocks.AIR.defaultBlockState();
            return !canSurvive(state, level, pos) ? Blocks.AIR.defaultBlockState() : state;
        }
        /** Both cacti are tall grasses in TFC, so they slowly spread too. */
        @Override protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
        {
            if (!PlantRegrowth.canSpread(level, pos, random) || state.getValue(PART) != DoubleBlockHalf.LOWER) return;
            final BlockPos target = PlantRegrowth.spreadSelf(state, level, pos, random, 2, 2, 4);
            if (target == null || !PlantRegrowth.replaceable(level.getBlockState(target.above()))) return;
            level.setBlock(target, state, UPDATE_CLIENTS);
            level.setBlock(target.above(), state.setValue(PART, DoubleBlockHalf.UPPER), UPDATE_CLIENTS);
        }
        @Override public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, net.minecraft.world.entity.player.Player player)
        {
            WildPlant.TallGrass.harvest(this, PART, level, pos, state, player);
            return super.playerWillDestroy(level, pos, state, player);
        }
        @Override public void playerDestroy(ServerLevel level, net.minecraft.server.level.ServerPlayer player, BlockPos pos, BlockState state, net.minecraft.world.level.block.entity.BlockEntity entity, ItemStack stack)
        {
            super.playerDestroy(level, player, pos, Blocks.AIR.defaultBlockState(), entity, stack);
        }
        @Override protected boolean isPathfindable(BlockState state, net.minecraft.world.level.pathfinder.PathComputationType type) { return false; }
        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return solid ? box(1,0,1,15,16,15) : box(2,0,2,14,16,14); }
        @Override protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return solid ? box(1,0,1,15,15,15) : net.minecraft.world.phys.shapes.Shapes.empty(); }
        @Override protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effects, boolean moving) { hurt(level, entity); }
    }
    static final class CactusBed extends Block
    {
        CactusBed(Properties p) { super(p.noOcclusion().strength(0.25f).sound(BlockSoundSets.WOOL).randomTicks().pushReaction(PushReaction.POPPED)); registerDefaultState(defaultBlockState().setValue(BlockStateProperties.AGE_3, 0)); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(BlockStateProperties.AGE_3); }
        @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) { return dry(level, pos); }
        @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction side, BlockPos neighborPos, BlockState neighbor, RandomSource random) { return side == Direction.DOWN && !canSurvive(state, level, pos) ? Blocks.AIR.defaultBlockState() : state; }
        @Override protected boolean isPathfindable(BlockState state, net.minecraft.world.level.pathfinder.PathComputationType type) { return false; }
        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return box(4,0,4,12,8,12); }
        @Override protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effects, boolean moving) { hurt(level, entity); }
        @Override protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) { if (state.getValue(BlockStateProperties.AGE_3) < 3 && random.nextDouble() < TFCConfig.SERVER.plantGrowthChance.get()) level.setBlock(pos, state.cycle(BlockStateProperties.AGE_3), UPDATE_ALL); }
        @Override protected boolean canBeReplaced(BlockState state, BlockPlaceContext context) { return !context.isSecondaryUseActive() && context.getItemInHand().is(asItem()) && state.getValue(BlockStateProperties.AGE_3) < 3 || super.canBeReplaced(state, context); }
        @Override public BlockState getStateForPlacement(BlockPlaceContext context) { final BlockState current = context.getLevel().getBlockState(context.getClickedPos()); return current.is(this) ? current.setValue(BlockStateProperties.AGE_3, Math.min(3, current.getValue(BlockStateProperties.AGE_3)+1)) : defaultBlockState(); }
    }
    static final class VineHead extends GrowingPlantHeadBlock
    {
        private final String body;
        VineHead(Properties p, String name) { super(PlantColumns.properties(p,false), Direction.DOWN, box(4,9,4,12,16,12), false, 0.03); body = name + "_plant"; }
        @Override protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
        {
            if (state.getValue(AGE) < 25 && random.nextDouble() < TFCConfig.SERVER.plantLongGrowthChance.get()
                && canGrowInto(level.getBlockState(pos.below())))
                level.setBlockAndUpdate(pos.below(), state.cycle(AGE));
        }
        @Override protected Block getBodyBlock() { return LFC.block("plant/" + body); }
        @Override protected int getBlocksToGrowWhenBonemealed(RandomSource random) { return 0; }
        @Override protected boolean canGrowInto(BlockState state) { return state.isAir(); }
        @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) { final BlockPos above = pos.above(); final BlockState s = level.getBlockState(above); return s.is(this) || s.is(getBodyBlock()) || s.is(BlockTags.LEAVES) || s.isFaceSturdy(level, above, Direction.DOWN); }
        @Override public BlockState getStateForPlacement(BlockPlaceContext context)
        {
            final BlockState state = super.getStateForPlacement(context);
            if (state == null || !state.is(this)) return state;
            final BlockState above = context.getLevel().getBlockState(context.getClickedPos().above());
            final int age = above.is(this) ? Math.min(25, above.getValue(AGE) + 1) : context.getLevel().getRandom().nextInt(7);
            return state.setValue(AGE, age);
        }
    }
    static final class VineBody extends GrowingPlantBodyBlock
    {
        private final String head;
        VineBody(Properties p, String name) { super(PlantColumns.properties(p,false), Direction.DOWN, box(1,0,1,15,16,15), true); head = name; }
        @Override protected GrowingPlantHeadBlock getHeadBlock() { return (GrowingPlantHeadBlock) LFC.block("plant/" + head); }
        @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) { final BlockPos above = pos.above(); final BlockState s = level.getBlockState(above); return s.is(this) || s.is(getHeadBlock()) || s.is(BlockTags.LEAVES) || s.isFaceSturdy(level, above, Direction.DOWN); }
    }
}

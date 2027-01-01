/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import java.util.Optional;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.BucketPickup;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

class BerryBranch extends PipeBlock
{
    private static final IntegerProperty STAGE = IntegerProperty.create("stage", 0, 3);
    private static final IntegerProperty SAPLINGS = IntegerProperty.create("saplings", 1, 4);
    private static final BooleanProperty NATURAL = BooleanProperty.create("natural");
    final String name;
    final boolean growing;
    BerryBranch(Properties properties, String name, boolean growing)
    {
        // The newer PipeBlock takes a width in pixels; 1.21 took a radius in block units.
        super(8f, properties.strength(1f).sound(BlockSoundSets.SCAFFOLDING)
            .pushReaction(net.minecraft.world.level.material.PushReaction.POPPED).randomTicks());
        this.name = name; this.growing = growing;
        BlockState state = defaultBlockState().setValue(STAGE, 0);
        for (Direction direction : Direction.values()) state = state.setValue(PROPERTY_BY_DIRECTION.get(direction), false);
        if (growing) state = state.setValue(DOWN, true).setValue(SAPLINGS, 1).setValue(NATURAL, false);
        registerDefaultState(state);
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
    {
        builder.add(NORTH, EAST, SOUTH, WEST, UP, DOWN, STAGE);
        if (this instanceof GrowingMarker) builder.add(SAPLINGS, NATURAL);
    }
    interface GrowingMarker {}
    /** Whether another sapling can be added here, on the ground or on the elbow of a branch. */
    static boolean maySplice(LevelReader level, BlockPos pos, BlockState state)
    {
        final boolean onBranch = level.getBlockState(pos.below()).getBlock() instanceof BerryBranch;
        return state.hasProperty(SAPLINGS) ? state.getValue(SAPLINGS) < (onBranch ? 3 : 4) : onBranch && state.isAir();
    }
    static final class Growing extends BerryBranch implements GrowingMarker, EntityBlock
    {
        Growing(Properties p, String name) { super(p, name, true); }

        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state)
        {
            return new BerryData(BerryPlants.branchType, pos, state);
        }

        BlockState naturalState(int saplings)
        {
            return defaultBlockState().setValue(NATURAL, true).setValue(SAPLINGS, saplings);
        }
    }
    @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
    {
        if (BerryPlants.soil(level.getBlockState(pos.below())) || level.getBlockState(pos.below()).getBlock() instanceof BerryBranch) return true;
        for (Direction dir : Direction.Plane.HORIZONTAL)
        {
            BlockPos side = pos.relative(dir);
            if (level.getBlockState(side).getBlock() instanceof BerryBranch &&
                (BerryPlants.soil(level.getBlockState(side.below())) || level.getBlockState(side.below()).getBlock() instanceof BerryBranch || level.getBlockState(side.relative(dir)).getBlock() instanceof BerryBranch)) return true;
        }
        return false;
    }
    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction dir, BlockPos neighborPos, BlockState neighbor, RandomSource random)
    {
        if (!canSurvive(state, level, pos))
        {
            ticks.scheduleTick(pos, this, 1);
            return state;
        }
        boolean connected = neighbor.getBlock() instanceof BerryBranch || dir == Direction.DOWN && BerryPlants.soil(neighbor) || dir == Direction.UP && neighbor.getBlock() instanceof Sapling;
        return state.setValue(PROPERTY_BY_DIRECTION.get(dir), connected);
    }
    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
    {
        if (!canSurvive(state, level, pos)) level.destroyBlock(pos, true);
        else grow(state, level, pos, random);
    }
    @Override protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
    {
        if (!growing || !(level.getBlockEntity(pos) instanceof BerryData data)) return;
        if (!state.getValue(NATURAL) && !BerryClimate.suitable(level, name, true, pos, data.stem.below()))
        { data.tick = CalendarSystem.playerTicks(level); data.setChanged(); return; }
        grow(state, level, pos, random);
    }
    @Override protected boolean isRandomlyTicking(BlockState state) { return !growing || state.getValue(STAGE) < 3; }
    private void grow(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
    {
        if (!growing || !(level.getBlockEntity(pos) instanceof BerryData data)) return;
        long now = CalendarSystem.playerTicks(level), elapsed = now - data.tick;
        final long duration = Math.max(1, TFCConfig.SERVER.fruitBranchGrowthTicks.get());
        if (elapsed < duration) return;
        int cycles = (int) Math.min(Integer.MAX_VALUE, elapsed / duration) - 1;
        data.tick = now; data.setChanged();
        BlockPos above = pos.above();
        if (!canGrowInto(level, above) || above.getY() >= level.getMaxY()) return;
        BlockPos stem = data.stem;
        int stage = state.getValue(STAGE), saplings = state.getValue(SAPLINGS);
        boolean natural = state.getValue(NATURAL);
        if (stage >= 3) { placeBody(level, pos, stem, stage); return; }
        BlockState below = level.getBlockState(pos.below());
        boolean upward = BerryPlants.soil(below) || canGrowInto(level, pos.below());
        if (below.getBlock() == LFC.block("plant/" + name + "_branch"))
            upward = level.getBlockState(pos.below(2)).getBlock() != below.getBlock();
        if (upward && clearNeighbors(level, above, null) && canGrowInto(level, pos.above(2)))
        {
            placeBody(level, pos, stem, stage);
            placeGrowing(level, above, stem, stage, saplings, natural, cycles);
        }
        else if (stage < 2)
        {
            java.util.List<Direction> directions = new java.util.ArrayList<>(Direction.Plane.HORIZONTAL.stream().toList());
            int count = Math.max(0, saplings - stage);
            while (count > 0 && !directions.isEmpty())
            {
                Direction direction = Direction.Plane.HORIZONTAL.getRandomDirection(random);
                if (!directions.remove(direction)) continue;
                count--;
                BlockPos target = pos.relative(direction);
                if (!couldBranch(level, target, direction.getOpposite())) continue;
                // The upstream second check resets its cursor to the first target;
                // placing the body early affects leaves and subsequent branches.
                if (random.nextBoolean() && couldBranch(level, target, direction.getOpposite()))
                {
                    placeBody(level, pos, stem, stage);
                }
                placeGrowing(level, target, stem, stage + 1, saplings, natural, cycles);
            }
            placeBody(level, pos, stem, stage);
        }
    }
    private static boolean canGrowInto(LevelReader level, BlockPos pos)
    {
        BlockState state = level.getBlockState(pos);
        return state.isAir() || state.getBlock() instanceof Leaves;
    }
    private static boolean clearNeighbors(LevelReader level, BlockPos pos, Direction exclude)
    {
        for (Direction direction : Direction.Plane.HORIZONTAL)
            if (direction != exclude && !canGrowInto(level, pos.relative(direction))) return false;
        return true;
    }
    private static boolean couldBranch(LevelReader level, BlockPos pos, Direction exclude)
    {
        return canGrowInto(level, pos) && canGrowInto(level, pos.below()) && clearNeighbors(level, pos, exclude);
    }
    private BlockState connections(BlockState state, LevelReader level, BlockPos pos)
    {
        for (Direction direction : Direction.values())
        {
            BlockState other = level.getBlockState(pos.relative(direction));
            boolean connected = other.getBlock() instanceof BerryBranch || direction == Direction.DOWN && BerryPlants.soil(other)
                || direction == Direction.UP && other.getBlock() instanceof Sapling;
            state = state.setValue(PROPERTY_BY_DIRECTION.get(direction), connected);
        }
        return state;
    }
    private void placeBody(ServerLevel level, BlockPos pos, BlockPos stem, int stage)
    {
        BlockState body = LFC.block("plant/" + name + "_branch").defaultBlockState().setValue(STAGE, stage);
        level.setBlockAndUpdate(pos, connections(body, level, pos));
        addLeaves(level, pos, stem);
    }
    private void placeGrowing(ServerLevel level, BlockPos pos, BlockPos stem, int stage, int saplings, boolean natural, int cycles)
    {
        BlockState next = defaultBlockState().setValue(STAGE, stage).setValue(SAPLINGS, saplings).setValue(NATURAL, natural);
        level.setBlockAndUpdate(pos, connections(next, level, pos));
        if (level.getBlockEntity(pos) instanceof BerryData data)
        {
            data.stem = stem;
            data.tick = CalendarSystem.playerTicks(level) - (long) cycles * Math.max(1, TFCConfig.SERVER.fruitBranchGrowthTicks.get());
            data.setChanged();
            addLeaves(level, pos, stem);
            level.getBlockState(pos).randomTick(level, pos, level.getRandom());
        }
    }
    private void addLeaves(ServerLevel level, BlockPos pos, BlockPos stem)
    {
        BlockState below = level.getBlockState(pos.below(2));
        if (!below.isAir() && !(below.getBlock() instanceof Leaves) && !(below.getBlock() instanceof BerryBranch)) return;
        for (Direction direction : new Direction[]{Direction.WEST, Direction.EAST, Direction.SOUTH, Direction.NORTH, Direction.UP})
        {
            BlockPos target = pos.relative(direction);
            if (!level.isEmptyBlock(target)) continue;
            level.setBlockAndUpdate(target, LFC.block("plant/" + name + "_leaves").defaultBlockState());
            if (level.getBlockEntity(target) instanceof BerryData leaf)
            {
                leaf.stem = stem;
                leaf.picked = CalendarSystem.playerTicks(level);
                leaf.setChanged();
            }
        }
    }

    static final class Sapling extends Block implements EntityBlock
    {
        final String name;
        Sapling(Properties p, String name) { super(p.noCollision().noOcclusion().strength(0).sound(BlockSoundSets.GRASS).randomTicks()); this.name=name; registerDefaultState(defaultBlockState().setValue(SAPLINGS, 1)); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(SAPLINGS); }
        @Override public BlockEntity newBlockEntity(BlockPos p, BlockState s) { return new BerryData(BerryPlants.branchType, p, s); }
        @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity entity, ItemStack stack)
        {
            if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof BerryData data)
            {
                data.tick = data.picked = CalendarSystem.playerTicks(server); data.stem = pos;
                BlockPos branchPos = pos.below();
                BlockState below = level.getBlockState(branchPos);
                if (below.getBlock() instanceof BerryBranch)
                {
                    data.stem = branchPos;
                    for (Direction direction : Direction.Plane.HORIZONTAL)
                    {
                        if (!below.getValue(PROPERTY_BY_DIRECTION.get(direction))) continue;
                        BlockPos cursor = branchPos.relative(direction);
                        while (level.getBlockState(cursor).getBlock() instanceof BerryBranch) cursor = cursor.below();
                        data.stem = cursor.above(); break;
                    }
                }
                data.setChanged();
            }
        }
        @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction dir, BlockPos neighborPos, BlockState neighbor, RandomSource random)
        {
            if (!canSurvive(state, level, pos)) ticks.scheduleTick(pos, this, 1);
            return state;
        }
        @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
        {
            if (!canSurvive(state, level, pos)) level.destroyBlock(pos, true);
        }
        @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
        {
            BlockState below = level.getBlockState(pos.below());
            if (!(below.getBlock() instanceof BerryBranch)) return BerryPlants.soil(below);
            if (below.getValue(STAGE) > 1) return false;
            for (Direction direction : Direction.Plane.HORIZONTAL) if (below.getValue(PROPERTY_BY_DIRECTION.get(direction))) return true;
            return false;
        }
        @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
        {
            final var knife = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, net.minecraft.resources.Identifier.parse("c:tools/knife"));
            if (hand != InteractionHand.MAIN_HAND || !stack.is(asItem()) || !player.getOffhandItem().is(knife) || !maySplice(level, pos, state)) return InteractionResult.PASS;
            if (!level.isClientSide()) { stack.consume(1, player); level.setBlockAndUpdate(pos, state.setValue(SAPLINGS, state.getValue(SAPLINGS) + 1)); }
            return InteractionResult.SUCCESS;
        }
        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) { return box(2,0,2,14,16,14); }
        @Override protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
        {
            if (BerryPlants.season(name, level, pos) == BerryPlants.Life.DORMANT || !(level.getBlockEntity(pos) instanceof BerryData data) || CalendarSystem.playerTicks(level) - data.tick <= saplingTicks(name)) return;
            if (!BerryClimate.suitable(level, name, true, data.stem, data.stem.below()))
            {
                Block dead = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(LFC.id("plant/dead_bush")).orElse(net.minecraft.world.level.block.Blocks.DEAD_BUSH);
                level.setBlockAndUpdate(pos, dead.defaultBlockState()); return;
            }
            BlockPos stem = data.stem;
            long now = CalendarSystem.playerTicks(level), elapsed = now - data.tick;
            long required = saplingTicks(name);
            boolean onBranch = level.getBlockState(pos.below()).getBlock() instanceof BerryBranch;
            int count = onBranch ? 3 : state.getValue(SAPLINGS);
            if (count == 1 && random.nextBoolean()) count++;
            Block branchBlock = LFC.block("plant/" + name + "_growing_branch");
            level.setBlockAndUpdate(pos, branchBlock.defaultBlockState().setValue(SAPLINGS, count).setValue(STAGE, onBranch ? 1 : 0).setValue(DOWN, true));
            if (level.getBlockEntity(pos) instanceof BerryData branch)
            { branch.stem = stem; branch.tick = now - (elapsed - required); branch.setChanged(); }
            level.scheduleTick(pos, branchBlock, 20);
        }
    }

    static long saplingTicks(String name)
    {
        return TFCConfig.SERVER.fruitSaplingTicks(name);
    }

    static final class Leaves extends Block implements EntityBlock, LiquidBlockContainer, BucketPickup, FoliageBlock
    {
        private static final BooleanProperty PERSISTENT = BooleanProperty.create("persistent");
        private static final EnumProperty<BerryWater.Content> FLUID = BerryWater.ALL;
        final String name;
        Leaves(Properties p, String name)
        {
            super(p.noCollision().noOcclusion().strength(0.5f).sound(BlockSoundSets.GRASS).randomTicks()); this.name=name;
            registerDefaultState(defaultBlockState().setValue(BerryPlants.LIFE, BerryPlants.Life.HEALTHY).setValue(PERSISTENT, false).setValue(FLUID, BerryWater.Content.EMPTY));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(BerryPlants.LIFE, PERSISTENT, FLUID); }
        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return Shapes.block(); }
        @Override public BlockEntity newBlockEntity(BlockPos p, BlockState s) { return new BerryData(BerryPlants.berryType, p, s); }
        @Override protected FluidState getFluidState(BlockState state) { return BerryWater.state(state.getValue(FLUID)); }
        @Override public boolean canPlaceLiquid(LivingEntity entity, BlockGetter level, BlockPos pos, BlockState state, FluidState fluid)
        { return state.getValue(FLUID) == BerryWater.Content.EMPTY && BerryWater.content(fluid) != BerryWater.Content.EMPTY; }
        @Override public boolean placeLiquid(LevelAccessor level, BlockPos pos, BlockState state, FluidState fluid)
        { return BerryWater.place(level, pos, state, FLUID, fluid); }
        @Override public ItemStack pickupBlock(LivingEntity entity, LevelAccessor level, BlockPos pos, BlockState state)
        { return BerryWater.pickup(level, pos, state, FLUID); }
        @Override public Optional<SoundEvent> getPickupSound() { return Optional.empty(); }
        @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction dir, BlockPos neighborPos, BlockState neighbor, RandomSource random)
        {
            FluidState fluid = getFluidState(state);
            if (!state.getValue(PERSISTENT))
            {
                boolean supported = false;
                for (Direction direction : Direction.values())
                    if (level.getBlockState(pos.relative(direction)).getBlock() instanceof BerryBranch) { supported = true; break; }
                if (!supported)
                {
                    if (level instanceof ServerLevel server) Particles.leaves(server, pos, server.getRandom());
                    return fluid.createLegacyBlock();
                }
            }
            if (!fluid.isEmpty()) ticks.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level));
            return state;
        }
        @Override public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random)
        {
            if (state.getValue(BerryPlants.LIFE) == BerryPlants.Life.FLOWERING && random.nextInt(10) == 0) Particles.fallingLeaf(level, pos, state, random);
            Particles.dripRainwater(level, pos, random);
        }
        @Override protected void entityInside(BlockState state, Level level, BlockPos pos, net.minecraft.world.entity.Entity entity,
            net.minecraft.world.entity.InsideBlockEffectApplier effects, boolean inside)
        { MovementSlow.insideLeaves(level, entity); }
        @Override public BlockState getStateForPlacement(BlockPlaceContext context)
        {
            return defaultBlockState().setValue(PERSISTENT, context.getPlayer() != null)
                .setValue(FLUID, BerryWater.content(context.getLevel().getFluidState(context.getClickedPos())));
        }
        @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity entity, ItemStack stack)
        {
            if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof BerryData data)
            {
                data.tick = data.picked = CalendarSystem.playerTicks(server);
                data.setChanged();
            }
        }
        @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player player, BlockHitResult h) { return BerryPlants.pick(s,l,p,player,name); }
        @Override protected InteractionResult useItemOn(ItemStack stack, BlockState s, Level l, BlockPos p, Player player, InteractionHand hand, BlockHitResult h) { return BerryPlants.pick(s,l,p,player,name); }
        @Override protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
        {
            if (state.getValue(PERSISTENT) || !(level.getBlockEntity(pos) instanceof BerryData data)) return;
            BlockState next = BerryPlants.cycle(state, level, pos, name, data);
            if (state != next) level.setBlockAndUpdate(pos, next);
        }
    }
}

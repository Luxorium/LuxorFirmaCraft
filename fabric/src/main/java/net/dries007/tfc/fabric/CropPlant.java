/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

final class CropPlant extends BaseEntityBlock
{
    private static final TagKey<Block> FRUIT_GROWS_ON = TagKey.create(Registries.BLOCK, LFC.id("spreading_fruit_grows_on"));
    private static final TagKey<Block> FARMLAND = TagKey.create(Registries.BLOCK, LFC.id("farmlands"));
    private static final TagKey<net.minecraft.world.item.Item> STICKS = TagKey.create(Registries.ITEM, net.minecraft.resources.Identifier.fromNamespaceAndPath("c", "rods/wooden"));
    final Crops.Definition def;

    CropPlant(Properties p, Crops.Definition def)
    {
        super(Crops.properties(p)); this.def = def;
        BlockState state = defaultBlockState().setValue(CropState.AGES[def.maxAge()], 0);
        if (def.tall()) state = state.setValue(CropState.PART, WildCropSeason.Part.BOTTOM);
        if (def.stick()) state = state.setValue(CropState.STICK, false);
        if (def.flooded()) state = state.setValue(CropState.FLUID, CropState.Fluid.EMPTY);
        if (def.spreading()) for (Direction side : Direction.Plane.HORIZONTAL) state = state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side), false);
        registerDefaultState(state);
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b)
    {
        final var def = Crops.BUILD.get();
        b.add(CropState.AGES[def.maxAge()]);
        if (def.tall()) b.add(CropState.PART);
        if (def.stick()) b.add(CropState.STICK);
        if (def.flooded()) b.add(CropState.FLUID);
        if (def.spreading()) b.add(BlockStateProperties.NORTH, BlockStateProperties.EAST, BlockStateProperties.SOUTH, BlockStateProperties.WEST);
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new CropData(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> actual)
    { return level.isClientSide() ? null : createTickerHelper(actual, CropData.type, CropData::tick); }
    @Override protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
    { tick(state, level, pos, random); }
    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
    {
        if (!state.canSurvive(level, pos)) { level.destroyBlock(pos, true); return; }
        if ((!def.tall() || state.getValue(CropState.PART) == WildCropSeason.Part.BOTTOM)
            && level.getBlockEntity(pos) instanceof CropData data) CropData.grow(level, pos, state, data);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context)
    {
        BlockState state = defaultBlockState();
        if (def.flooded() && CropFreshWater.fresh(context.getLevel().getFluidState(context.getClickedPos()))) state = state.setValue(CropState.FLUID, CropState.Fluid.WATER);
        if (def.spreading())
            for (Direction side : Direction.Plane.HORIZONTAL)
                state = state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side), context.getLevel().getBlockState(context.getClickedPos().relative(side)).is(LFC.block(def.name())));
        return state;
    }
    @Override protected FluidState getFluidState(BlockState state)
    { return state.hasProperty(CropState.FLUID) && state.getValue(CropState.FLUID) == CropState.Fluid.WATER ? Fluids.WATER.getSource() : Fluids.EMPTY.defaultFluidState(); }
    @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
    {
        if (def.tall() && state.getValue(CropState.PART) == WildCropSeason.Part.TOP)
        {
            final BlockState below = level.getBlockState(pos.below());
            return below.is(this) && below.getValue(CropState.PART) == WildCropSeason.Part.BOTTOM;
        }
        return level.getBlockState(pos.below()).is(FARMLAND) && (!def.flooded() || !state.getFluidState().isEmpty());
    }
    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction, BlockPos next, BlockState neighbor, RandomSource random)
    {
        final FluidState fluid = state.getFluidState();
        if (!fluid.isEmpty()) ticks.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level));
        if (def.tall() && direction == (state.getValue(CropState.PART) == WildCropSeason.Part.BOTTOM ? Direction.UP : Direction.DOWN)
            && (!neighbor.is(this) || neighbor.getValue(CropState.PART) == state.getValue(CropState.PART))) return Blocks.AIR.defaultBlockState();
        if (!state.canSurvive(level, pos)) return Blocks.AIR.defaultBlockState();
        if (def.spreading() && direction.getAxis().isHorizontal()) return state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(direction), neighbor.is(LFC.block(def.name())));
        return state;
    }
    @Override public net.minecraft.world.item.ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData)
    { return new net.minecraft.world.item.ItemStack(LFC.item("seeds/" + def.name())); }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
    {
        if (def.tall() && state.getValue(CropState.PART) == WildCropSeason.Part.TOP) return box(2, 0, 2, 14, 8, 14);
        final float growth = (float) state.getValue(CropState.AGES[def.maxAge()]) / (def.tall() ? def.singleMax() : def.maxAge());
        return box(2, 0, 2, 14, growth <= .25f ? 4 : growth <= .5f ? 8 : 16, 14);
    }
    float growthLimit(ServerLevel level, BlockPos pos, BlockState state)
    {
        if (def.flooded() && state.getFluidState().isEmpty()) return 0;
        if (def.spreading())
        {
            int fruits = 0;
            for (Direction side : Direction.Plane.HORIZONTAL) if (level.getBlockState(pos.relative(side)).is(LFC.block(def.name()))) fruits++;
            if (fruits > 2) return 0.9f;
        }
        if (def.tall() && !def.stick())
        {
            final BlockState above = level.getBlockState(pos.above());
            if (!above.isAir() && !above.is(this)) return (float) def.singleMax() / def.maxAge();
        }
        if (level.getRawBrightness(pos, 0) < 12) return 0;
        if (def.stick())
        {
            final BlockState above = level.getBlockState(pos.above());
            if (!above.is(this) || !above.getValue(CropState.STICK) || above.getValue(CropState.PART) != WildCropSeason.Part.TOP)
                return (float) def.singleMax() / def.maxAge();
        }
        return 1f;
    }
    void updateGrowth(ServerLevel level, BlockPos pos, BlockState state, CropData data)
    {
        int age = Math.clamp((int) (data.growth() * def.maxAge()), 0, def.maxAge());
        if (def.tall() && def.pickable() && level.getBlockState(pos.above()).is(this) && age <= def.singleMax()) age = def.singleMax() + 1;
        BlockState next = state.setValue(CropState.AGES[def.maxAge()], age);
        if (def.tall()) level.setBlock(pos, next, UPDATE_CLIENTS);
        else level.setBlockAndUpdate(pos, next);
        if (def.tall())
        {
            final BlockPos topPos = pos.above();
            final BlockState top = level.getBlockState(topPos);
            final boolean needsTop = age > def.singleMax();
            if (needsTop && (top.isAir() || top.is(this))) level.setBlock(topPos, next.setValue(CropState.PART, WildCropSeason.Part.TOP), UPDATE_ALL);
        }
        if (def.spreading() && age == def.maxAge())
        {
            final Direction side = Direction.Plane.HORIZONTAL.getRandomDirection(level.getRandom());
            final BlockPos fruitPos = pos.relative(side);
            final Block fruit = LFC.block(def.name());
            if (level.getBlockState(fruitPos).canBeReplaced() && level.getBlockState(fruitPos.below()).is(FRUIT_GROWS_ON))
            {
                final BlockState fruitState = fruit.defaultBlockState();
                if (level.setBlockAndUpdate(fruitPos, fruitState))
                {
                    fruit.setPlacedBy(level, fruitPos, fruitState, null, new ItemStack(fruit));
                    data.setGrowth(net.minecraft.util.Mth.nextFloat(level.getRandom(), 0.6f, 0.72f));
                }
            }
        }
    }
    void die(ServerLevel level, BlockPos pos, BlockState state, boolean mature)
    {
        BlockState dead = LFC.block("dead_crop/" + def.name()).defaultBlockState().setValue(CropState.MATURE, mature);
        if (def.stick()) dead = dead.setValue(CropState.STICK, state.getValue(CropState.STICK));
        if (def.flooded()) dead = dead.setValue(CropState.FLUID, state.getValue(CropState.FLUID));
        if (def.tall())
        {
            final BlockPos above = pos.above();
            final BlockState aboveState = level.getBlockState(above);
            if (def.stick() ? aboveState.is(this) : mature && (aboveState.isAir() || aboveState.is(this)))
                level.setBlock(above, dead.setValue(CropState.PART, WildCropSeason.Part.TOP), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
            else if (aboveState.is(this)) level.setBlock(above, Blocks.AIR.defaultBlockState(), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE | UPDATE_SUPPRESS_DROPS);
            dead = dead.setValue(CropState.PART, WildCropSeason.Part.BOTTOM);
        }
        level.setBlockAndUpdate(pos, dead);
    }
    boolean canStake(BlockState state, Level level, BlockPos pos, ItemStack held)
    {
        return def.stick() && !state.getValue(CropState.STICK) && (held.is(Items.STICK) || held.is(STICKS))
            && level.isInsideBuildHeight(pos.above()) && level.isEmptyBlock(pos.above());
    }

    @Override protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
    {
        if (def.tall() && state.getValue(CropState.PART) == WildCropSeason.Part.TOP) { pos = pos.below(); state = level.getBlockState(pos); }
        final BlockState soil = level.getBlockState(pos.below());
        if (soil.getBlock() instanceof SoilFarmland farmland && net.dries007.tfc.fabric.util.data.Fertilizer.get(held) != null)
        {
            final InteractionResult fertilized = farmland.useItemOn(held, soil, level, pos.below(), player, hand, hit);
            if (fertilized.consumesAction()) return fertilized;
        }
        if (canStake(state, level, pos, held))
        {
            if (level instanceof ServerLevel)
            {
                final BlockState next = state.setValue(CropState.STICK, true);
                TFCSounds.CROP_STICK_ADD.play(level, pos);
                level.setBlock(pos, next, UPDATE_CLIENTS);
                level.setBlock(pos.above(), next.setValue(CropState.PART, WildCropSeason.Part.TOP), UPDATE_ALL);
                held.consume(1, player);
            }
            return InteractionResult.SUCCESS;
        }
        return pick(level, pos, state, player);
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit)
    {
        if (def.tall() && state.getValue(CropState.PART) == WildCropSeason.Part.TOP) { pos = pos.below(); state = level.getBlockState(pos); }
        return pick(level, pos, state, player);
    }
    @Override public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player)
    {
        if (def.tall() && state.getValue(CropState.PART) == WildCropSeason.Part.TOP) breakTop(level, pos, state, player);
        return super.playerWillDestroy(level, pos, state, player);
    }

    static void breakTop(Level level, BlockPos pos, BlockState state, Player player)
    {
        if (!(level instanceof ServerLevel server)) return;
        final BlockPos bottomPos = pos.below();
        final BlockState bottom = level.getBlockState(bottomPos);
        if (!bottom.is(state.getBlock()) || bottom.getValue(CropState.PART) != WildCropSeason.Part.BOTTOM) return;
        if (!player.isCreative()) Block.dropResources(bottom, server, bottomPos, server.getBlockEntity(bottomPos), player, player.getMainHandItem());
        level.setBlock(bottomPos, Blocks.AIR.defaultBlockState(), UPDATE_ALL | UPDATE_SUPPRESS_DROPS);
    }

    private InteractionResult pick(Level level, BlockPos pos, BlockState state, Player player)
    {
        final int age = state.getValue(CropState.AGES[def.maxAge()]);
        if (!def.pickable() || age < def.maxAge() - (def.name().contains("bell_pepper") ? 1 : 0)) return InteractionResult.PASS;
        if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof CropData crop)
        {
            final String fruit = age < def.maxAge() ? "green_bell_pepper" : def.name();
            final float yield = crop.yield();
            final RandomSource random = server.getRandom();
            crop.resetForHarvest(age < def.maxAge() ? net.minecraft.util.Mth.nextFloat(random, 0.4f, 0.5f)
                : net.minecraft.util.Mth.nextFloat(random, 0.5f, 0.6f));
            updateGrowth(server, pos, state, crop);
            final ItemStack drop = new ItemStack(LFC.item("food/" + fruit), net.minecraft.util.Mth.floor(1f + yield * 4f + random.nextInt(2)));
            player.getInventory().placeItemBackInInventory(drop, Prediction.SERVER_ONLY);
        }
        return InteractionResult.SUCCESS;
    }
}

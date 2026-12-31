/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BucketPickup;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

class BerryDead extends Block implements EntityBlock, LiquidBlockContainer, BucketPickup
{
    final boolean cane;
    BerryDead(Properties properties, boolean cane)
    {
        super(properties.noCollision().noOcclusion().strength(0.6f).sound(BlockSoundSets.GRASS).randomTicks());
        this.cane = cane;
        BlockState initial = defaultBlockState().setValue(BerryPlants.STAGE, 0);
        registerDefaultState(cane ? initial.setValue(BerryPlants.FACING, Direction.NORTH) : initial.setValue(BerryWater.FRESH, BerryWater.Content.EMPTY));
    }
    interface CaneMarker {}
    static final class Cane extends BerryDead implements CaneMarker { Cane(Properties p) { super(p, true); } }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
    {
        builder.add(BerryPlants.STAGE);
        if (this instanceof CaneMarker) builder.add(BerryPlants.FACING); else builder.add(BerryWater.FRESH);
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new BerryTickCounter(pos, state); }
    @Override protected FluidState getFluidState(BlockState state) { return cane ? super.getFluidState(state) : BerryWater.state(state.getValue(BerryWater.FRESH)); }
    @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
    {
        if (cane)
        {
            BlockState support = level.getBlockState(pos.relative(state.getValue(BerryPlants.FACING).getOpposite()));
            return support.is(BerryPlants.SPREADING_BUSHES) || support.getBlock() instanceof BerryPlants.Bush || support.getBlock() instanceof BerryDead;
        }
        return BerryPlants.soil(level.getBlockState(pos.below()));
    }
    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction dir, BlockPos otherPos, BlockState other, RandomSource random)
    {
        if (!canSurvive(state, level, pos)) return getFluidState(state).createLegacyBlock();
        FluidState fluid = getFluidState(state);
        if (!fluid.isEmpty()) ticks.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level));
        return state;
    }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
    {
        if (!cane) return state.getValue(BerryPlants.STAGE) == 2 ? Shapes.block() : box(2,0,2,14,16,14);
        return switch (state.getValue(BerryPlants.FACING)) { case NORTH -> box(0,3,8,16,12,16); case SOUTH -> box(0,3,0,16,12,8); case WEST -> box(8,3,0,16,12,16); default -> box(0,3,0,8,12,16); };
    }
    @Override protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
    {
        if (random.nextInt(15) != 0 || level.getBlockState(pos.above()).getBlock() instanceof BerryPlants.Bush || level.getBlockState(pos.above()).getBlock() instanceof BerryDead) return;
        if (level.getBlockEntity(pos) instanceof BerryTickCounter data && CalendarSystem.playerTicks(level) - data.lastTick() > 80L * 24_000L) level.destroyBlock(pos, true);
    }
    @Override public boolean canPlaceLiquid(LivingEntity entity, BlockGetter level, BlockPos pos, BlockState state, FluidState fluid)
    { return !cane && state.getValue(BerryWater.FRESH) == BerryWater.Content.EMPTY && BerryWater.content(fluid) == BerryWater.Content.WATER; }
    @Override public boolean placeLiquid(LevelAccessor level, BlockPos pos, BlockState state, FluidState fluid)
    { return !cane && BerryWater.place(level, pos, state, BerryWater.FRESH, fluid); }
    @Override public ItemStack pickupBlock(LivingEntity entity, LevelAccessor level, BlockPos pos, BlockState state)
    { return cane ? ItemStack.EMPTY : BerryWater.pickup(level, pos, state, BerryWater.FRESH); }
    @Override public Optional<SoundEvent> getPickupSound() { return Optional.empty(); }
}

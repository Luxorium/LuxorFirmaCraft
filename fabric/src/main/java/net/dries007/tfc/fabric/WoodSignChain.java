/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChainBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.FluidState;

final class WoodSignChain extends ChainBlock
{
    WoodSignChain(Properties p)
    {
        super(p);
        registerDefaultState(defaultBlockState().setValue(GroundFluidBlock.FLUID, GroundFluidBlock.Content.EMPTY));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b)
    { super.createBlockStateDefinition(b); b.add(GroundFluidBlock.FLUID); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c)
    {
        BlockState state = super.getStateForPlacement(c);
        return state == null ? null : GroundFluidBlock.withPlacementFluid(state, c.getLevel().getFluidState(c.getClickedPos()));
    }
    @Override protected FluidState getFluidState(BlockState s)
    {
        final GroundFluidBlock.Content c = s.getValue(GroundFluidBlock.FLUID);
        return c == GroundFluidBlock.Content.EMPTY ? super.getFluidState(s) : c.state();
    }
    @Override protected BlockState updateShape(BlockState s, LevelReader l, ScheduledTickAccess t, BlockPos p, Direction d, BlockPos n, BlockState next, RandomSource r)
    {
        if (!s.getFluidState().isEmpty()) t.scheduleTick(p,s.getFluidState().getType(),s.getFluidState().getType().getTickDelay(l));
        return super.updateShape(s,l,t,p,d,n,next,r);
    }
    @Override public boolean canPlaceLiquid(LivingEntity entity, BlockGetter level, BlockPos pos, BlockState state, FluidState fluid)
    { final var c = GroundFluidBlock.Content.of(fluid); return state.getFluidState().isEmpty() && c != null && c != GroundFluidBlock.Content.EMPTY; }
    @Override public boolean placeLiquid(LevelAccessor level, BlockPos pos, BlockState state, FluidState fluid)
    {
        if (!canPlaceLiquid(null,level,pos,state,fluid)) return false;
        if (!level.isClientSide()) { level.setBlock(pos,state.setValue(GroundFluidBlock.FLUID,GroundFluidBlock.Content.of(fluid)),UPDATE_ALL); level.scheduleTick(pos,fluid.getType(),fluid.getType().getTickDelay(level)); }
        return true;
    }
    @Override public ItemStack pickupBlock(LivingEntity entity, LevelAccessor level, BlockPos pos, BlockState state)
    {
        final var c = state.getValue(GroundFluidBlock.FLUID);
        if (c == GroundFluidBlock.Content.EMPTY) return super.pickupBlock(entity,level,pos,state);
        level.setBlock(pos,state.setValue(GroundFluidBlock.FLUID,GroundFluidBlock.Content.EMPTY).setValue(WATERLOGGED,false),UPDATE_ALL);
        return c.bucket();
    }
    @Override public Optional<SoundEvent> getPickupSound() { return Optional.empty(); }
}

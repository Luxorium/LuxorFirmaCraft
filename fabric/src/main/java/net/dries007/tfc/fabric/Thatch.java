/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.Map;
import java.util.Collections;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.material.MapColor;

/** Passable, waterloggable thatch shelters from light and rain and slows dry traversal. */
final class Thatch extends Block implements WoodWater
{
    Thatch(Properties p) {
        super(p.mapColor(MapColor.SAND).strength(.6f,.4f).sound(TFCSounds.THATCH).noCollision().noOcclusion().forceSolidOff().isViewBlocking((s,l,pos,box)->false));
        registerDefaultState(defaultBlockState().setValue(FLUID,Content.EMPTY));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) { builder.add(FLUID); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) { FluidState fluid=context.getLevel().getFluidState(context.getClickedPos());
        Content content=fluid.getType()==Fluids.WATER ? Content.WATER : fluid.getType()==RiverWater.SALT || fluid.getType()==RiverWater.FLOWING_SALT ? Content.SALT_WATER : Content.EMPTY;
        return defaultBlockState().setValue(FLUID,content); }
    @Override protected FluidState getFluidState(BlockState state) { return WoodWater.fluid(state); }
    @Override protected int getLightDampening(BlockState state) { return 15; }
    @Override protected BlockState updateShape(BlockState state,LevelReader level,ScheduledTickAccess ticks,BlockPos pos,Direction direction,BlockPos neighborPos,BlockState neighbor,RandomSource random) {
        FluidState fluid=state.getFluidState(); if(!fluid.isEmpty()) ticks.scheduleTick(pos,fluid.getType(),fluid.getType().getTickDelay(level));
        return super.updateShape(state,level,ticks,pos,direction,neighborPos,neighbor,random);
    }
}

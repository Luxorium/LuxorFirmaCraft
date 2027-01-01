/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BucketPickup;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FluidState;

/** Cranberries retain fresh water and become dormant when drained. */
final class CranberryBush extends BerryPlants.Bush implements LiquidBlockContainer, BucketPickup
{
    static final EnumProperty<GroundFluidBlock.Content> FLUID=EnumProperty.create("fluid",GroundFluidBlock.Content.class,
        c->c==GroundFluidBlock.Content.EMPTY || c.fresh());
    private static final TagKey<Block> SEA_GROUND=TagKey.create(Registries.BLOCK,LFC.id("sea_bush_plantable_on"));
    CranberryBush(Properties p) { super(p,"cranberry",false);registerDefaultState(defaultBlockState().setValue(FLUID,GroundFluidBlock.Content.EMPTY)); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { super.createBlockStateDefinition(b);b.add(FLUID); }
    private static GroundFluidBlock.Content content(FluidState state)
    { var c=GroundFluidBlock.Content.of(state);return c!=null && (c==GroundFluidBlock.Content.EMPTY || c.fresh())?c:null; }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context)
    { var c=content(context.getLevel().getFluidState(context.getClickedPos()));return c==null?null:defaultBlockState().setValue(FLUID,c).setValue(BerryPlants.LIFE,BerryPlants.Life.DORMANT); }
    @Override protected boolean canSurvive(BlockState state,LevelReader level,BlockPos pos)
    { BlockState below=level.getBlockState(pos.below());return BerryPlants.soil(below)||below.is(SEA_GROUND); }
    @Override protected FluidState getFluidState(BlockState state) { return state.getValue(FLUID).state(); }
    @Override protected BlockState updateShape(BlockState state,LevelReader level,ScheduledTickAccess ticks,BlockPos pos,Direction dir,BlockPos neighborPos,BlockState neighbor,RandomSource random)
    {
        FluidState fluid=state.getFluidState();if(!fluid.isEmpty())ticks.scheduleTick(pos,fluid.getType(),fluid.getType().getTickDelay(level));
        return state.canSurvive(level,pos)?super.updateShape(state,level,ticks,pos,dir,neighborPos,neighbor,random):fluid.createLegacyBlock();
    }
    @Override public boolean canPlaceLiquid(LivingEntity entity,BlockGetter level,BlockPos pos,BlockState state,FluidState fluid)
    { var c=content(fluid);return state.getValue(FLUID)==GroundFluidBlock.Content.EMPTY && c!=null && c!=GroundFluidBlock.Content.EMPTY; }
    @Override public boolean placeLiquid(LevelAccessor level,BlockPos pos,BlockState state,FluidState fluid)
    {
        if(!canPlaceLiquid(null,level,pos,state,fluid))return false;
        if(!level.isClientSide()){level.setBlock(pos,state.setValue(FLUID,content(fluid)),UPDATE_ALL);level.scheduleTick(pos,fluid.getType(),fluid.getType().getTickDelay(level));}return true;
    }
    @Override public ItemStack pickupBlock(LivingEntity entity,LevelAccessor level,BlockPos pos,BlockState state)
    {
        var c=state.getValue(FLUID);if(c==GroundFluidBlock.Content.EMPTY)return ItemStack.EMPTY;
        level.setBlock(pos,state.setValue(FLUID,GroundFluidBlock.Content.EMPTY),UPDATE_ALL);return c.bucket();
    }
    @Override public Optional<SoundEvent> getPickupSound(){return Optional.empty();}
}

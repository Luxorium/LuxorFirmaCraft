/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BucketPickup;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Six-facing salt-water anemones and starfish, with source open/closed behavior. */
final class AquaticAnemone extends Block implements LiquidBlockContainer,BucketPickup
{
    static final EnumProperty<GroundFluidBlock.Content> FLUID=EnumProperty.create("fluid",GroundFluidBlock.Content.class,
        c->c==GroundFluidBlock.Content.EMPTY || c==GroundFluidBlock.Content.SALT_WATER);
    static final TagKey<Block> SUPPORT=TagKey.create(Registries.BLOCK,LFC.id("anemone_plantable_on"));
    AquaticAnemone(Properties p)
    {
        super(p.noCollision().noOcclusion().replaceable().strength(0).sound(BlockSoundSets.SLIME_BLOCK).pushReaction(PushReaction.POPPED).randomTicks());
        registerDefaultState(defaultBlockState().setValue(FLUID,GroundFluidBlock.Content.EMPTY).setValue(BlockStateProperties.FACING,Direction.UP).setValue(BlockStateProperties.OPEN,false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){b.add(FLUID,BlockStateProperties.FACING,BlockStateProperties.OPEN);}
    @Override protected boolean canSurvive(BlockState state,LevelReader level,BlockPos pos){return level.getBlockState(pos.relative(state.getValue(BlockStateProperties.FACING).getOpposite())).is(SUPPORT);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext context)
    {
        var fluid=GroundFluidBlock.Content.of(context.getLevel().getFluidState(context.getClickedPos()));
        BlockState state=defaultBlockState().setValue(BlockStateProperties.FACING,context.getClickedFace());
        return fluid==GroundFluidBlock.Content.SALT_WATER?state.setValue(FLUID,fluid).setValue(BlockStateProperties.OPEN,true):state;
    }
    @Override protected BlockState updateShape(BlockState state,LevelReader level,ScheduledTickAccess ticks,BlockPos pos,Direction dir,BlockPos neighborPos,BlockState neighbor,RandomSource random)
    { return dir.getOpposite()==state.getValue(BlockStateProperties.FACING) && !neighbor.is(SUPPORT) ? state.getFluidState().createLegacyBlock() : state; }
    @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context)
    {
        return switch(state.getValue(BlockStateProperties.FACING)) {
            case NORTH -> box(4,4,10,12,12,16); case SOUTH -> box(4,4,0,12,12,6);
            case WEST -> box(10,4,4,16,12,12); case EAST -> box(0,4,4,6,12,12);
            case UP -> box(4,0,4,12,6,12); case DOWN -> box(4,10,4,12,16,12); };
    }
    @Override protected FluidState getFluidState(BlockState state){return state.getValue(FLUID).state();}
    @Override public boolean canPlaceLiquid(LivingEntity entity,BlockGetter level,BlockPos pos,BlockState state,FluidState fluid)
    {return state.getValue(FLUID)==GroundFluidBlock.Content.EMPTY && GroundFluidBlock.Content.of(fluid)==GroundFluidBlock.Content.SALT_WATER;}
    @Override public boolean placeLiquid(LevelAccessor level,BlockPos pos,BlockState state,FluidState fluid)
    {if(!canPlaceLiquid(null,level,pos,state,fluid))return false;if(!level.isClientSide()){level.setBlock(pos,state.setValue(FLUID,GroundFluidBlock.Content.SALT_WATER),UPDATE_ALL);level.scheduleTick(pos,fluid.getType(),fluid.getType().getTickDelay(level));}return true;}
    @Override public ItemStack pickupBlock(LivingEntity entity,LevelAccessor level,BlockPos pos,BlockState state)
    {if(state.getValue(FLUID)==GroundFluidBlock.Content.EMPTY)return ItemStack.EMPTY;level.setBlock(pos,state.setValue(FLUID,GroundFluidBlock.Content.EMPTY),UPDATE_ALL);return GroundFluidBlock.Content.SALT_WATER.bucket();}
    @Override public Optional<SoundEvent> getPickupSound(){return Optional.empty();}
    @Override protected void entityInside(BlockState state,Level level,BlockPos pos,Entity entity,InsideBlockEffectApplier effects,boolean flag)
    {if(!level.isClientSide() && state.getValue(BlockStateProperties.OPEN)){level.setBlock(pos,state.setValue(BlockStateProperties.OPEN,false),UPDATE_ALL);level.scheduleTick(pos,this,150);}}
    @Override protected void tick(BlockState state,ServerLevel level,BlockPos pos,RandomSource random)
    {if(state.getValue(FLUID)==GroundFluidBlock.Content.SALT_WATER){if(level.getEntitiesOfClass(LivingEntity.class,new AABB(pos)).isEmpty())level.setBlock(pos,state.setValue(BlockStateProperties.OPEN,true),UPDATE_ALL);else level.scheduleTick(pos,this,150);}}
    @Override protected BlockState rotate(BlockState state,Rotation rot){return state.setValue(BlockStateProperties.FACING,rot.rotate(state.getValue(BlockStateProperties.FACING)));}
    @Override protected BlockState mirror(BlockState state,Mirror mirror){return state.setValue(BlockStateProperties.FACING,mirror.mirror(state.getValue(BlockStateProperties.FACING)));}
}
